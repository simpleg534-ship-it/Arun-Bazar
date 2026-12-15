const { onCall, onRequest, HttpsError } = require("firebase-functions/v2/https");
const { onDocumentCreated, onDocumentUpdated } = require("firebase-functions/v2/firestore");
const { initializeApp } = require("firebase-admin/app");
const { getAuth } = require("firebase-admin/auth");
const { getFirestore, FieldValue } = require("firebase-admin/firestore");
const { getMessaging } = require("firebase-admin/messaging");
const crypto = require("node:crypto");
const paymentService = require("./paymentService");

let defineSecret = null;
try {
  ({ defineSecret } = require("firebase-functions/params"));
} catch (_) {
  defineSecret = null;
}

const RAZORPAY_KEY_ID_SECRET = defineSecret ? defineSecret("RAZORPAY_KEY_ID") : "RAZORPAY_KEY_ID";
const RAZORPAY_KEY_SECRET_SECRET = defineSecret ? defineSecret("RAZORPAY_KEY_SECRET") : "RAZORPAY_KEY_SECRET";

function readSecretSafely(secretParam, envKey) {
  const fromEnv = String(process.env[envKey] || "").trim();
  if (fromEnv) return fromEnv;
  if (secretParam && typeof secretParam.value === "function") {
    try {
      return String(secretParam.value() || "").trim();
    } catch (_) {
      return "";
    }
  }
  return "";
}

initializeApp();

const db = getFirestore();
const auth = getAuth();

const CLOUDINARY_CLOUD_NAMES = ["arun_bazaar", "nm8b52yz"];
const ALLOWED_IMAGE_PREFIXES = CLOUDINARY_CLOUD_NAMES.map(
  (name) => `https://res.cloudinary.com/${name}/image/upload/`
);

function normalizeShopId(raw) {
  return typeof raw === "string" ? raw.trim().toUpperCase() : "";
}

async function findShopByNormalizedId(normalizedShopId) {
  // 1. Fast indexed exact lookup in /shops (prefer VERIFIED + ACTIVE if duplicates exist)
  const exactSnap = await db.collection("shops").where("shopId", "==", normalizedShopId).limit(5).get();
  if (!exactSnap.empty) {
    const preferred = exactSnap.docs.find((d) => {
      const data = d.data() || {};
      return String(data.verificationStatus || "").trim().toUpperCase() === "VERIFIED" &&
        String(data.shopStatus || "").trim().toUpperCase() === "ACTIVE";
    });
    return preferred || exactSnap.docs[0];
  }

  // 2. Check /shopDirectory/{shopId} pointer -> /shops/{shopDocId}
  const dirSnap = await db.collection("shopDirectory").doc(normalizedShopId).get();
  if (dirSnap.exists) {
    const dirData = dirSnap.data() || {};
    const targetDocId = typeof dirData.shopDocId === "string" ? dirData.shopDocId.trim() : "";
    if (targetDocId) {
      const targetShopSnap = await db.collection("shops").doc(targetDocId).get();
      if (targetShopSnap.exists) {
        return targetShopSnap;
      }
    }
  }

  // 3. Fallback normalized scan for legacy /shops documents with lowercase or padded shopId
  const allShopsSnap = await db.collection("shops").get();
  const matching = allShopsSnap.docs.filter((d) => {
    const data = d.data() || {};
    return normalizeShopId(data.shopId) === normalizedShopId;
  });
  if (matching.length === 0) {
    return null;
  }
  return matching.find((d) => {
    const data = d.data() || {};
    return String(data.verificationStatus || "").trim().toUpperCase() === "VERIFIED" &&
      String(data.shopStatus || "").trim().toUpperCase() === "ACTIVE";
  }) || matching[0];
}

function requireAuth(request) {
  if (!request.auth || !request.auth.uid) {
    throw new HttpsError("unauthenticated", "Authentication is required.");
  }
  return request.auth.uid;
}

async function requireActiveUser(uid) {
  const userSnap = await db.collection("users").doc(uid).get();
  if (!userSnap.exists) {
    throw new HttpsError("not-found", "User profile does not exist.");
  }
  const user = userSnap.data();
  if (user.accountStatus !== "ACTIVE") {
    throw new HttpsError("permission-denied", "Account is suspended.");
  }
  return user;
}

async function assertRegistrationAllowed(uid, targetRole) {
  const userSnap = await db.collection("users").doc(uid).get();
  if (!userSnap.exists) {
    return;
  }
  const existing = userSnap.data() || {};
  if (existing.accountStatus === "SUSPENDED") {
    throw new HttpsError("permission-denied", "Suspended accounts cannot register.");
  }
  if (existing.role && existing.role !== targetRole) {
    throw new HttpsError(
      "already-exists",
      `This account is already registered as ${existing.role}. Please use a different account.`
    );
  }
}

async function requireAdmin(request) {
  const uid = requireAuth(request);
  const claimsRole = request.auth.token?.role;
  if (claimsRole === "ADMIN") {
    return uid;
  }
  const adminDoc = await db.collection("admins").doc(uid).get();
  if (!adminDoc.exists) {
    throw new HttpsError("permission-denied", "Administrator privileges required.");
  }
  return uid;
}

const ORDER_NOTIFICATION_CHANNEL_ID = "arun_bazaar_order_alerts_v1";
const ORDER_NOTIFICATION_SOUND = "arun_bazaar_chime";
const INVALID_TOKEN_CODES = new Set([
  "messaging/registration-token-not-registered",
  "messaging/invalid-registration-token",
]);
const TRANSIENT_FCM_CODES = new Set([
  "messaging/internal-error",
  "messaging/server-unavailable",
]);

function sanitizeNotificationDocId(raw) {
  const cleaned = String(raw || "")
    .trim()
    .replace(/[^a-zA-Z0-9_-]/g, "_")
    .slice(0, 128);
  return cleaned || `notif_${crypto.randomUUID().replace(/-/g, "")}`;
}

function extractUserFcmTokens(userData) {
  const seen = new Set();
  const candidates = [];
  if (typeof userData?.fcmToken === "string") {
    candidates.push(userData.fcmToken);
  }
  if (Array.isArray(userData?.fcmTokens)) {
    candidates.push(...userData.fcmTokens);
  }
  for (const raw of candidates) {
    if (typeof raw !== "string") continue;
    const trimmed = raw.trim();
    if (trimmed.length > 0 && !seen.has(trimmed)) {
      seen.add(trimmed);
    }
  }
  return Array.from(seen);
}

async function sendNotification(userId, title, message, type = "SYSTEM", meta = {}) {
  const cleanUserId = typeof userId === "string" ? userId.trim() : "";
  if (!cleanUserId) return { sent: false, skipped: "missing_user" };

  const userRef = db.collection("users").doc(cleanUserId);
  const userDoc = await userRef.get();
  if (!userDoc.exists) {
    return { sent: false, skipped: "user_not_found" };
  }
  const userData = userDoc.data() || {};
  if (String(userData.accountStatus || "").trim().toUpperCase() !== "ACTIVE") {
    return { sent: false, skipped: "inactive_user" };
  }

  const cleanOrderId = typeof meta?.orderId === "string" ? meta.orderId.trim() : "";
  const cleanShopId = typeof meta?.shopId === "string" ? meta.shopId.trim() : "";
  const rawDedupeKey = typeof meta?.dedupeKey === "string" ? meta.dedupeKey.trim() : "";

  const notifRef = rawDedupeKey
    ? db.collection("notifications").doc(sanitizeNotificationDocId(rawDedupeKey))
    : db.collection("notifications").doc();

  const notifPayload = {
    notificationId: notifRef.id,
    userId: cleanUserId,
    title: String(title || "").slice(0, 120),
    message: String(message || "").slice(0, 500),
    read: false,
    type: String(type || "SYSTEM").slice(0, 40),
    ...(cleanOrderId ? { orderId: cleanOrderId.slice(0, 128) } : {}),
    ...(cleanShopId ? { shopId: cleanShopId.slice(0, 40) } : {}),
    createdAt: FieldValue.serverTimestamp(),
  };

  if (rawDedupeKey) {
    const created = await db.runTransaction(async (tx) => {
      const existingSnap = await tx.get(notifRef);
      if (existingSnap.exists) {
        return false;
      }
      tx.set(notifRef, notifPayload);
      return true;
    });
    if (!created) {
      return { sent: false, notificationId: notifRef.id, skipped: "duplicate" };
    }
  } else {
    await notifRef.set(notifPayload);
  }

  const tokens = extractUserFcmTokens(userData);
  if (tokens.length === 0) {
    return { sent: false, notificationId: notifRef.id, reason: "no_tokens" };
  }

  const dataPayload = {
    type: String(type || "SYSTEM"),
    notificationId: notifRef.id,
    title: String(title || ""),
    message: String(message || ""),
    ...(cleanOrderId ? { orderId: cleanOrderId } : {}),
    ...(cleanShopId ? { shopId: cleanShopId } : {}),
  };
  const androidConfig = {
    priority: "high",
    notification: {
      channelId: ORDER_NOTIFICATION_CHANNEL_ID,
      sound: ORDER_NOTIFICATION_SOUND,
      defaultSound: false,
      notificationPriority: "PRIORITY_HIGH",
      tag: notifRef.id,
    },
  };

  const messaging = getMessaging();
  const invalidTokens = new Set();
  let successCount = 0;

  if (typeof messaging.sendEachForMulticast === "function") {
    const attemptMulticast = async (targetTokens) => {
      return messaging.sendEachForMulticast({
        tokens: targetTokens,
        notification: { title: String(title || ""), body: String(message || "") },
        data: dataPayload,
        android: androidConfig,
      });
    };

    try {
      const resp = await attemptMulticast(tokens);
      const retryTokens = [];
      (resp?.responses || []).forEach((res, idx) => {
        const tok = tokens[idx];
        if (res?.success) {
          successCount += 1;
        } else {
          const code = res?.error?.code || "";
          if (INVALID_TOKEN_CODES.has(code)) {
            invalidTokens.add(tok);
          } else if (TRANSIENT_FCM_CODES.has(code)) {
            retryTokens.push(tok);
          }
        }
      });

      if (retryTokens.length > 0) {
        try {
          const retryResp = await attemptMulticast(retryTokens);
          (retryResp?.responses || []).forEach((res, idx) => {
            const tok = retryTokens[idx];
            if (res?.success) {
              successCount += 1;
            } else if (INVALID_TOKEN_CODES.has(res?.error?.code || "")) {
              invalidTokens.add(tok);
            }
          });
        } catch (retryErr) {
          console.warn(`FCM retry failed for ${cleanUserId}:`, retryErr.message);
        }
      }
    } catch (err) {
      console.warn(`FCM multicast send failed for ${cleanUserId}:`, err.message);
    }
  } else {
    for (const token of tokens) {
      try {
        await messaging.send({
          token,
          notification: { title: String(title || ""), body: String(message || "") },
          data: dataPayload,
          android: androidConfig,
        });
        successCount += 1;
      } catch (err) {
        if (INVALID_TOKEN_CODES.has(err?.code || "")) {
          invalidTokens.add(token);
        } else {
          console.warn(`FCM send skipped/failed for ${cleanUserId}:`, err.message);
        }
      }
    }
  }

  if (invalidTokens.size > 0) {
    const badList = Array.from(invalidTokens);
    const tokenUpdates = {
      fcmTokens: FieldValue.arrayRemove(...badList),
      updatedAt: FieldValue.serverTimestamp(),
    };
    if (typeof userData.fcmToken === "string" && invalidTokens.has(userData.fcmToken.trim())) {
      tokenUpdates.fcmToken = "";
    }
    try {
      await userRef.update(tokenUpdates);
    } catch (cleanupErr) {
      console.warn(`Failed to prune invalid FCM tokens for ${cleanUserId}:`, cleanupErr.message);
    }
  }

  return {
    sent: successCount > 0,
    successCount,
    notificationId: notifRef.id,
  };
}

function timingSafeEqualString(a, b) {
  const bufA = Buffer.from(String(a), "utf8");
  const bufB = Buffer.from(String(b), "utf8");
  if (bufA.length !== bufB.length) {
    // Compare against dummy buffer to keep timing uniform
    crypto.timingSafeEqual(bufA, bufA);
    return false;
  }
  return crypto.timingSafeEqual(bufA, bufB);
}

// 1. Admin Registration with Firestore settings/security Verification & Rate Limiting
exports.registerAdmin = onCall(
  { region: "asia-south1" },
  async (request) => {
    const uid = requireAuth(request);
    await assertRegistrationAllowed(uid, "ADMIN");

    const adminSettingsSnap = await db.collection("appConfig").doc("adminSettings").get();
    const adminRegistrationEnabled =
      adminSettingsSnap.exists && adminSettingsSnap.data()?.adminRegistrationEnabled === true;
    if (!adminRegistrationEnabled) {
      throw new HttpsError(
        "permission-denied",
        "Admin registration is currently disabled."
      );
    }

    const { registrationCode, fullName, phone, email } = request.data || {};

    if (!registrationCode || typeof registrationCode !== "string" || !registrationCode.trim()) {
      throw new HttpsError("invalid-argument", "Admin authorization code is required.");
    }
    if (!fullName || typeof fullName !== "string" || fullName.trim().length < 2) {
      throw new HttpsError("invalid-argument", "Valid full name is required.");
    }
    if (!phone || typeof phone !== "string" || phone.trim().length < 7) {
      throw new HttpsError("invalid-argument", "Valid phone number is required.");
    }

    const attemptRef = db.collection("adminRegistrationAttempts").doc(uid);
    const nowMs = Date.now();
    const WINDOW_MS = 15 * 60 * 1000;
    const MAX_ATTEMPTS = 5;

    await db.runTransaction(async (tx) => {
      const snap = await tx.get(attemptRef);
      if (snap.exists) {
        const data = snap.data();
        const lockedUntil = data.lockedUntilMs || 0;
        if (lockedUntil > nowMs) {
          throw new HttpsError(
            "resource-exhausted",
            "Too many failed admin registration attempts. Please try again later."
          );
        }
      }
    });

    const settingsSnap = await db.collection("settings").doc("security").get();
    const rawSettingsCode = settingsSnap.exists ? settingsSnap.data()?.verificationCode : "";
    const expectedCode = typeof rawSettingsCode === "string" ? rawSettingsCode.trim() : "";

    if (!expectedCode) {
      throw new HttpsError(
        "failed-precondition",
        "Admin authorization code is not configured on the server. Set settings/security.verificationCode in Firestore Database."
      );
    }

    if (!timingSafeEqualString(registrationCode.trim(), expectedCode)) {
      await db.runTransaction(async (tx) => {
        const snap = await tx.get(attemptRef);
        const prev = snap.exists ? snap.data() : { count: 0, windowStartMs: nowMs };
        const withinWindow = nowMs - (prev.windowStartMs || 0) < WINDOW_MS;
        const newCount = withinWindow ? (prev.count || 0) + 1 : 1;
        tx.set(attemptRef, {
          count: newCount,
          windowStartMs: withinWindow ? prev.windowStartMs : nowMs,
          lockedUntilMs: newCount >= MAX_ATTEMPTS ? nowMs + WINDOW_MS : 0,
          updatedAt: FieldValue.serverTimestamp(),
        });
      });
      throw new HttpsError("permission-denied", "Invalid admin authorization code.");
    }

    await auth.setCustomUserClaims(uid, { role: "ADMIN" });

    const batch = db.batch();
    batch.delete(attemptRef);
    batch.set(db.collection("admins").doc(uid), {
      uid,
      email: (email || request.auth.token?.email || "").trim(),
      createdAt: FieldValue.serverTimestamp(),
    });
    batch.set(db.collection("users").doc(uid), {
      uid,
      fullName: fullName.trim(),
      email: (email || request.auth.token?.email || "").trim(),
      phone: phone.trim(),
      role: "ADMIN",
      accountStatus: "ACTIVE",
      createdAt: FieldValue.serverTimestamp(),
      updatedAt: FieldValue.serverTimestamp(),
    });
    await batch.commit();

    return { success: true, role: "ADMIN" };
  }
);

// 2. Shop Owner Registration (sets PENDING_APPROVAL and role SHOP_OWNER)
exports.registerShopOwner = onCall({ region: "asia-south1" }, async (request) => {
  const uid = requireAuth(request);
  await assertRegistrationAllowed(uid, "SHOP_OWNER");
  const {
    ownerFullName,
    shopName,
    phone,
    email,
    shopAddress,
    pinCode,
    category,
    description,
    openingTime,
    closingTime,
    workingDays,
    weeklyHoliday,
  } = request.data || {};

  if (!ownerFullName || ownerFullName.trim().length < 2) {
    throw new HttpsError("invalid-argument", "Owner full name is required.");
  }
  if (!shopName || shopName.trim().length < 2) {
    throw new HttpsError("invalid-argument", "Shop name is required.");
  }
  if (!shopAddress || shopAddress.trim().length < 5) {
    throw new HttpsError("invalid-argument", "Shop address is required.");
  }
  if (!phone || phone.trim().length < 7) {
    throw new HttpsError("invalid-argument", "Phone number is required.");
  }
  const normalizedCategory =
    typeof category === "string" && category.trim().length >= 2
      ? category.trim()
      : "General";

  const existingShop = await db.collection("shops").where("ownerId", "==", uid).limit(1).get();
  if (!existingShop.empty) {
    throw new HttpsError("already-exists", "A shop registration already exists for this account.");
  }

  await auth.setCustomUserClaims(uid, { role: "SHOP_OWNER" });

  const shopRef = db.collection("shops").doc(uid);
  const batch = db.batch();
  batch.set(db.collection("users").doc(uid), {
    uid,
    fullName: ownerFullName.trim(),
    email: (email || request.auth.token?.email || "").trim(),
    phone: phone.trim(),
    role: "SHOP_OWNER",
    accountStatus: "ACTIVE",
    address: shopAddress.trim(),
    pinCode: (pinCode || "").trim(),
    createdAt: FieldValue.serverTimestamp(),
    updatedAt: FieldValue.serverTimestamp(),
  });
  batch.set(shopRef, {
    shopId: "",
    ownerId: uid,
    shopName: shopName.trim(),
    shopAddress: shopAddress.trim(),
    pinCode: (pinCode || "").trim(),
    phone: phone.trim(),
    category: normalizedCategory,
    description: (description || "").trim(),
    verificationStatus: "PENDING_APPROVAL",
    shopStatus: "ACTIVE",
    manuallyClosed: false,
    openingTime: openingTime || "09:00 AM",
    closingTime: closingTime || "09:00 PM",
    workingDays: Array.isArray(workingDays) && workingDays.length > 0
      ? workingDays.slice(0, 7)
      : ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat"],
    weeklyHoliday: weeklyHoliday || "Sunday",
    logoUrl: "",
    createdAt: FieldValue.serverTimestamp(),
    updatedAt: FieldValue.serverTimestamp(),
  });
  await batch.commit();

  await sendNotification(
    uid,
    "Registration Submitted",
    "Your shop registration is pending admin approval.",
    "SHOP_PENDING"
  );

  return { success: true, shopDocId: shopRef.id, verificationStatus: "PENDING_APPROVAL" };
});

// 3. Admin Shop Approval + Atomic Unique Shop ID Generation (ABZ-SHOP-10001)
exports.approveShop = onCall({ region: "asia-south1" }, async (request) => {
  await requireAdmin(request);
  const { shopDocId } = request.data || {};
  if (!shopDocId || typeof shopDocId !== "string") {
    throw new HttpsError("invalid-argument", "shopDocId is required.");
  }

  const shopRef = db.collection("shops").doc(shopDocId);
  const counterRef = db.collection("counters").doc("shopCounter");
  const allShopsSnap = await db.collection("shops").get();
  let maxExistingNum = 10000;
  allShopsSnap.docs.forEach((doc) => {
    const match = /^ABZ-SHOP-(\d+)$/.exec(normalizeShopId(doc.data()?.shopId));
    if (match) {
      const num = parseInt(match[1], 10);
      if (Number.isFinite(num) && num > maxExistingNum) {
        maxExistingNum = num;
      }
    }
  });

  const result = await db.runTransaction(async (tx) => {
    const shopSnap = await tx.get(shopRef);
    if (!shopSnap.exists) {
      throw new HttpsError("not-found", "Shop registration not found.");
    }
    const shopData = shopSnap.data();
    const ownerId = typeof shopData.ownerId === "string" && shopData.ownerId.trim()
      ? shopData.ownerId.trim()
      : shopDocId;
    const ownerSnap = await tx.get(db.collection("users").doc(ownerId));
    const ownerPhotoUrl = ownerSnap.exists && typeof ownerSnap.data()?.photoUrl === "string"
      ? ownerSnap.data().photoUrl.trim()
      : "";
    const existingLogoUrl = typeof shopData.logoUrl === "string"
      ? shopData.logoUrl.trim()
      : (typeof shopData.photoUrl === "string" ? shopData.photoUrl.trim() : "");

    const existingNormalizedId = normalizeShopId(shopData.shopId);
    let generatedShopId = existingNormalizedId;
    if (!generatedShopId) {
      const counterSnap = await tx.get(counterRef);
      const counterNext = counterSnap.exists ? (counterSnap.data().nextNumber || 10001) : 10001;
      const nextNum = Math.max(10001, counterNext, maxExistingNum + 1);
      generatedShopId = `ABZ-SHOP-${nextNum}`;
      tx.set(counterRef, { nextNumber: nextNum + 1 }, { merge: true });
    }

    const shopName = typeof shopData.shopName === "string" && shopData.shopName.trim().length >= 2
      ? shopData.shopName.trim().slice(0, 100)
      : "Shop";
    const category = typeof shopData.category === "string" && shopData.category.trim().length >= 2
      ? shopData.category.trim().slice(0, 60)
      : "General";

    const shopUpdate = {
      shopId: generatedShopId,
      verificationStatus: "VERIFIED",
      shopStatus: "ACTIVE",
      rejectionReason: FieldValue.delete(),
      approvedAt: FieldValue.serverTimestamp(),
      updatedAt: FieldValue.serverTimestamp(),
    };
    if (!shopData.ownerId) {
      shopUpdate.ownerId = ownerId;
    }
    if (existingLogoUrl) {
      shopUpdate.logoUrl = existingLogoUrl;
    } else if (ownerPhotoUrl) {
      shopUpdate.logoUrl = ownerPhotoUrl;
    } else if (shopData.logoUrl === undefined) {
      shopUpdate.logoUrl = "";
    }

    tx.update(shopRef, shopUpdate);

    if (/^ABZ-SHOP-[0-9]+$/.test(generatedShopId)) {
      tx.set(db.collection("shopDirectory").doc(generatedShopId), {
        shopId: generatedShopId,
        shopDocId,
        shopName,
        category,
        verificationStatus: "VERIFIED",
        shopStatus: "ACTIVE",
        updatedAt: FieldValue.serverTimestamp(),
      });
    }

    return { shopId: generatedShopId, ownerId, shopName };
  });

  // Update denormalized flags on existing products if re-verifying
  const productsSnap = await db.collection("products").where("shopDocId", "==", shopDocId).get();
  if (!productsSnap.empty) {
    const batch = db.batch();
    productsSnap.docs.forEach((doc) => {
      batch.update(doc.ref, {
        shopId: result.shopId,
        shopVerified: true,
        shopActive: true,
        updatedAt: FieldValue.serverTimestamp(),
      });
    });
    await batch.commit();
  }

  await sendNotification(
    result.ownerId,
    "Shop Verified!",
    `Congratulations! ${result.shopName} is now verified. Your Shop ID is ${result.shopId}.`,
    "SHOP_VERIFIED"
  );

  return { success: true, shopId: result.shopId, verificationStatus: "VERIFIED" };
});

// 4. Admin Shop Rejection
exports.rejectShop = onCall({ region: "asia-south1" }, async (request) => {
  await requireAdmin(request);
  const { shopDocId, reason } = request.data || {};
  if (!shopDocId || !reason || reason.trim().length < 3) {
    throw new HttpsError("invalid-argument", "shopDocId and rejection reason are required.");
  }

  const shopRef = db.collection("shops").doc(shopDocId);
  const shopSnap = await shopRef.get();
  if (!shopSnap.exists) {
    throw new HttpsError("not-found", "Shop not found.");
  }

  const shopData = shopSnap.data() || {};
  const batch = db.batch();
  batch.update(shopRef, {
    verificationStatus: "REJECTED",
    rejectionReason: reason.trim().slice(0, 300),
    updatedAt: FieldValue.serverTimestamp(),
  });
  const normalizedShopId = normalizeShopId(shopData.shopId);
  if (/^ABZ-SHOP-[0-9]+$/.test(normalizedShopId)) {
    const safeName = typeof shopData.shopName === "string" && shopData.shopName.trim().length >= 2
      ? shopData.shopName.trim().slice(0, 100)
      : "Shop";
    const safeCategory = typeof shopData.category === "string" && shopData.category.trim().length >= 2
      ? shopData.category.trim().slice(0, 60)
      : "General";
    batch.set(
      db.collection("shopDirectory").doc(normalizedShopId),
      {
        shopId: normalizedShopId,
        shopDocId,
        shopName: safeName,
        category: safeCategory,
        verificationStatus: "REJECTED",
        shopStatus: shopData.shopStatus || "ACTIVE",
        updatedAt: FieldValue.serverTimestamp(),
      },
      { merge: true }
    );
  }
  await batch.commit();

  await sendNotification(
    shopData.ownerId,
    "Shop Registration Rejected",
    `Reason: ${reason.trim()}`,
    "SHOP_REJECTED"
  );

  return { success: true, verificationStatus: "REJECTED" };
});

// 5. Admin Suspend / Reactivate Shop (cascades shopActive flag to all shop products)
exports.setShopStatus = onCall({ region: "asia-south1" }, async (request) => {
  await requireAdmin(request);
  const { shopDocId, shopStatus } = request.data || {};
  if (!shopDocId || !["ACTIVE", "SUSPENDED"].includes(shopStatus)) {
    throw new HttpsError("invalid-argument", "Valid shopDocId and shopStatus (ACTIVE|SUSPENDED) required.");
  }

  const shopRef = db.collection("shops").doc(shopDocId);
  const shopSnap = await shopRef.get();
  if (!shopSnap.exists) {
    throw new HttpsError("not-found", "Shop not found.");
  }

  const shopData = shopSnap.data() || {};
  const isActive = shopStatus === "ACTIVE";
  const batch = db.batch();
  batch.update(shopRef, {
    shopStatus,
    updatedAt: FieldValue.serverTimestamp(),
  });

  const normalizedShopId = normalizeShopId(shopData.shopId);
  if (/^ABZ-SHOP-[0-9]+$/.test(normalizedShopId)) {
    const safeName = typeof shopData.shopName === "string" && shopData.shopName.trim().length >= 2
      ? shopData.shopName.trim().slice(0, 100)
      : "Shop";
    const safeCategory = typeof shopData.category === "string" && shopData.category.trim().length >= 2
      ? shopData.category.trim().slice(0, 60)
      : "General";
    batch.set(
      db.collection("shopDirectory").doc(normalizedShopId),
      {
        shopId: normalizedShopId,
        shopDocId,
        shopName: safeName,
        category: safeCategory,
        verificationStatus: shopData.verificationStatus || "PENDING_APPROVAL",
        shopStatus,
        updatedAt: FieldValue.serverTimestamp(),
      },
      { merge: true }
    );
  }

  const productsSnap = await db.collection("products").where("shopDocId", "==", shopDocId).get();
  productsSnap.docs.forEach((doc) => {
    batch.update(doc.ref, {
      shopActive: isActive,
      updatedAt: FieldValue.serverTimestamp(),
    });
  });
  await batch.commit();

  await sendNotification(
    shopData.ownerId,
    isActive ? "Shop Reactivated" : "Shop Suspended",
    isActive
      ? "Your shop has been reactivated by Admin."
      : "Your shop has been suspended. Your products are currently unavailable to customers.",
    "SHOP_STATUS"
  );

  return { success: true, shopStatus };
});

// 6. Delivery Partner Registration (mandatory Shop ID format without live shop verification; starts as PENDING_APPROVAL until Admin approves)
exports.registerDeliveryPartner = onCall({ region: "asia-south1" }, async (request) => {
  const uid = requireAuth(request);
  await assertRegistrationAllowed(uid, "DELIVERY_PARTNER");
  const { fullName, phone, email, address, vehicleType, vehicleNumber, shopId } = request.data || {};

  if (!fullName || fullName.trim().length < 2) {
    throw new HttpsError("invalid-argument", "Full name is required.");
  }
  if (!phone || phone.trim().length < 7) {
    throw new HttpsError("invalid-argument", "Phone number is required.");
  }
  if (!address || address.trim().length < 5) {
    throw new HttpsError("invalid-argument", "Complete address is required.");
  }
  if (!vehicleType || vehicleType.trim().length < 2) {
    throw new HttpsError("invalid-argument", "Vehicle type is required.");
  }

  if (!shopId || typeof shopId !== "string" || !shopId.trim()) {
    throw new HttpsError("invalid-argument", "Shop Owner Unique ID is required.");
  }
  const normalizedShopId = normalizeShopId(shopId);
  if (!/^ABZ-SHOP-[0-9]+$/.test(normalizedShopId)) {
    throw new HttpsError("invalid-argument", "Enter a valid Shop ID format (e.g., ABZ-SHOP-10001).");
  }

  await auth.setCustomUserClaims(uid, { role: "DELIVERY_PARTNER" });

  const batch = db.batch();
  batch.set(db.collection("users").doc(uid), {
    uid,
    fullName: fullName.trim(),
    email: (email || request.auth.token?.email || "").trim(),
    phone: phone.trim(),
    role: "DELIVERY_PARTNER",
    accountStatus: "ACTIVE",
    address: address.trim(),
    createdAt: FieldValue.serverTimestamp(),
    updatedAt: FieldValue.serverTimestamp(),
  });
  batch.set(db.collection("deliveryPartners").doc(uid), {
    partnerId: uid,
    fullName: fullName.trim(),
    phone: phone.trim(),
    email: (email || request.auth.token?.email || "").trim(),
    address: address.trim(),
    linkedShopId: normalizedShopId,
    linkedShopDocId: "",
    linkedShopName: "",
    shopOwnerId: "",
    vehicleType: vehicleType.trim(),
    vehicleNumber: typeof vehicleNumber === "string" ? vehicleNumber.trim().toUpperCase() : "",
    verificationStatus: "PENDING_APPROVAL",
    accountStatus: "ACTIVE",
    createdAt: FieldValue.serverTimestamp(),
    updatedAt: FieldValue.serverTimestamp(),
  });
  await batch.commit();

  await sendNotification(
    uid,
    "Registration Submitted",
    `Your delivery partner registration for Shop ID ${normalizedShopId} is pending admin approval.`,
    "DELIVERY_PENDING"
  );

  return {
    success: true,
    verificationStatus: "PENDING_APPROVAL",
    linkedShopId: normalizedShopId,
    linkedShopDocId: "",
    linkedShopName: "",
  };
});

async function resolveVerifiedActiveShopMetadata(normalizedShopId) {
  if (!/^ABZ-SHOP-[0-9]+$/.test(normalizedShopId)) {
    return { linkedShopDocId: "", linkedShopName: "", shopOwnerId: "" };
  }
  const shopDoc = await findShopByNormalizedId(normalizedShopId);
  if (!shopDoc) {
    return { linkedShopDocId: "", linkedShopName: "", shopOwnerId: "" };
  }
  const shop = shopDoc.data() || {};
  const verificationStatus = String(shop.verificationStatus || "").trim().toUpperCase();
  const shopStatus = String(shop.shopStatus || "").trim().toUpperCase();
  if (verificationStatus !== "VERIFIED" || shopStatus !== "ACTIVE") {
    return { linkedShopDocId: "", linkedShopName: "", shopOwnerId: "" };
  }
  return {
    linkedShopDocId: shopDoc.id,
    linkedShopName: typeof shop.shopName === "string" ? shop.shopName.trim().slice(0, 100) : "",
    shopOwnerId: typeof shop.ownerId === "string" && shop.ownerId.trim() ? shop.ownerId.trim() : shopDoc.id,
  };
}

// 6b. Admin Approval of Delivery Partner (preserves existing linkedShopId and syncs verified shop metadata if matched)
exports.approveDeliveryPartner = onCall({ region: "asia-south1" }, async (request) => {
  await requireAdmin(request);
  const { partnerId } = request.data || {};
  if (!partnerId || typeof partnerId !== "string") {
    throw new HttpsError("invalid-argument", "partnerId is required.");
  }

  const partnerRef = db.collection("deliveryPartners").doc(partnerId);
  const partnerSnap = await partnerRef.get();
  if (!partnerSnap.exists) {
    throw new HttpsError("not-found", "Delivery partner registration not found.");
  }

  const partnerData = partnerSnap.data() || {};
  const normalizedShopId = normalizeShopId(partnerData.linkedShopId || "");
  const shopMeta = await resolveVerifiedActiveShopMetadata(normalizedShopId);

  const updates = {
    verificationStatus: "VERIFIED",
    accountStatus: "ACTIVE",
    rejectionReason: FieldValue.delete(),
    approvedAt: FieldValue.serverTimestamp(),
    updatedAt: FieldValue.serverTimestamp(),
  };
  if (normalizedShopId) {
    updates.linkedShopId = normalizedShopId;
  }
  if (shopMeta.linkedShopDocId) {
    updates.linkedShopDocId = shopMeta.linkedShopDocId;
    updates.linkedShopName = shopMeta.linkedShopName;
    updates.shopOwnerId = shopMeta.shopOwnerId;
  }

  await partnerRef.update(updates);

  await sendNotification(
    partnerId,
    "Delivery Account Approved",
    "Congratulations! Your delivery partner account has been approved by Admin. You can now receive deliveries.",
    "DELIVERY_VERIFIED"
  );

  return {
    success: true,
    verificationStatus: "VERIFIED",
    linkedShopId: normalizedShopId,
    linkedShopDocId: shopMeta.linkedShopDocId || partnerData.linkedShopDocId || "",
    linkedShopName: shopMeta.linkedShopName || partnerData.linkedShopName || "",
  };
});

// 6c. Admin Rejection of Delivery Partner
exports.rejectDeliveryPartner = onCall({ region: "asia-south1" }, async (request) => {
  await requireAdmin(request);
  const { partnerId, reason } = request.data || {};
  if (!partnerId || typeof partnerId !== "string" || !reason || reason.trim().length < 3) {
    throw new HttpsError("invalid-argument", "partnerId and rejection reason are required.");
  }

  const partnerRef = db.collection("deliveryPartners").doc(partnerId);
  const partnerSnap = await partnerRef.get();
  if (!partnerSnap.exists) {
    throw new HttpsError("not-found", "Delivery partner not found.");
  }

  await partnerRef.update({
    verificationStatus: "REJECTED",
    rejectionReason: reason.trim().slice(0, 300),
    updatedAt: FieldValue.serverTimestamp(),
  });

  await sendNotification(
    partnerId,
    "Delivery Registration Rejected",
    `Reason: ${reason.trim()}`,
    "DELIVERY_REJECTED"
  );

  return { success: true, verificationStatus: "REJECTED" };
});

// 6d. Admin Update of Delivery Partner's Assigned Shop ID
exports.updateDeliveryPartnerShopId = onCall({ region: "asia-south1" }, async (request) => {
  await requireAdmin(request);
  const { partnerId, shopId } = request.data || {};
  if (!partnerId || typeof partnerId !== "string" || !partnerId.trim()) {
    throw new HttpsError("invalid-argument", "partnerId is required.");
  }
  const normalizedShopId = normalizeShopId(shopId);
  if (!/^ABZ-SHOP-[0-9]+$/.test(normalizedShopId)) {
    throw new HttpsError("invalid-argument", "Enter a valid Shop ID format (e.g., ABZ-SHOP-10001).");
  }

  const partnerRef = db.collection("deliveryPartners").doc(partnerId.trim());
  const partnerSnap = await partnerRef.get();
  if (!partnerSnap.exists) {
    throw new HttpsError("not-found", "Delivery partner not found.");
  }

  const shopMeta = await resolveVerifiedActiveShopMetadata(normalizedShopId);

  await partnerRef.update({
    linkedShopId: normalizedShopId,
    linkedShopDocId: shopMeta.linkedShopDocId,
    linkedShopName: shopMeta.linkedShopName,
    shopOwnerId: shopMeta.shopOwnerId,
    updatedAt: FieldValue.serverTimestamp(),
  });

  await sendNotification(
    partnerId.trim(),
    "Assigned Shop ID Updated",
    `Admin updated your assigned Shop ID to ${normalizedShopId}.`,
    "DELIVERY_SHOP_UPDATED"
  );

  return {
    success: true,
    linkedShopId: normalizedShopId,
    linkedShopDocId: shopMeta.linkedShopDocId,
    linkedShopName: shopMeta.linkedShopName,
  };
});

// 7. Lookup Shop by Shop ID (for Delivery Partner registration preview)
exports.verifyShopId = onCall({ region: "asia-south1" }, async (request) => {
  const { shopId } = request.data || {};
  if (!shopId || typeof shopId !== "string" || !shopId.trim()) {
    throw new HttpsError("invalid-argument", "Shop ID is required.");
  }
  const normalized = normalizeShopId(shopId);
  if (!/^ABZ-SHOP-[0-9]+$/.test(normalized)) {
    throw new HttpsError("invalid-argument", "Enter a valid Shop ID format (e.g., ABZ-SHOP-10001).");
  }
  const shopDoc = await findShopByNormalizedId(normalized);
  if (!shopDoc) {
    return {
      valid: false,
      reason: "NOT_FOUND",
      message: `Shop ID "${normalized}" was not found. Please check with your shop owner.`,
    };
  }
  const shop = shopDoc.data() || {};
  const verificationStatus = String(shop.verificationStatus || "").trim().toUpperCase();
  const shopStatus = String(shop.shopStatus || "").trim().toUpperCase();
  if (verificationStatus !== "VERIFIED") {
    return {
      valid: false,
      reason: "UNAPPROVED",
      message: `Shop "${normalized}" is not approved and verified yet.`,
    };
  }
  if (shopStatus !== "ACTIVE") {
    return {
      valid: false,
      reason: "SUSPENDED",
      message: `Shop "${normalized}" is currently suspended or inactive.`,
    };
  }

  const resolvedShopId = normalizeShopId(shop.shopId) || normalized;
  const resolvedShopName = typeof shop.shopName === "string" && shop.shopName.trim()
    ? shop.shopName.trim().slice(0, 100)
    : "Shop";
  const resolvedCategory = typeof shop.category === "string" && shop.category.trim().length >= 2
    ? shop.category.trim().slice(0, 60)
    : "General";

  // Best-effort backfill of /shopDirectory/{shopId} so pre-auth client fallback also succeeds
  try {
    await db.collection("shopDirectory").doc(resolvedShopId).set({
      shopId: resolvedShopId,
      shopDocId: shopDoc.id,
      shopName: resolvedShopName,
      category: resolvedCategory,
      verificationStatus: "VERIFIED",
      shopStatus: "ACTIVE",
      updatedAt: FieldValue.serverTimestamp(),
    }, { merge: true });
  } catch (err) {
    console.warn(`shopDirectory sync skipped for ${resolvedShopId}:`, err.message);
  }

  return {
    valid: true,
    shopId: resolvedShopId,
    shopDocId: shopDoc.id,
    shopName: resolvedShopName,
    category: resolvedCategory,
  };
});

// 8. Product Publishing with Shop Verification, Cloudinary URL Enforcement & Moderation Hook
exports.publishProduct = onCall({ region: "asia-south1" }, async (request) => {
  const uid = requireAuth(request);
  await requireActiveUser(uid);

  const {
    productId,
    productName,
    description,
    category,
    categoryId,
    categoryName,
    price,
    discount,
    stock,
    imageUrls,
    moderationPassed,
  } = request.data || {};

  // Verify shop is VERIFIED and ACTIVE
  const shopSnap = await db.collection("shops").where("ownerId", "==", uid).limit(1).get();
  if (shopSnap.empty) {
    throw new HttpsError("not-found", "Shop record not found.");
  }
  const shopDoc = shopSnap.docs[0];
  const shop = shopDoc.data();

  if (shop.verificationStatus !== "VERIFIED") {
    throw new HttpsError("permission-denied", "Only verified shops can publish products.");
  }
  if (shop.shopStatus !== "ACTIVE") {
    throw new HttpsError("permission-denied", "Suspended shops cannot publish products.");
  }

  // Validate product fields
  if (!productName || productName.trim().length < 2) {
    throw new HttpsError("invalid-argument", "Valid product name is required.");
  }
  if (!description || description.trim().length < 2) {
    throw new HttpsError("invalid-argument", "Product description is required.");
  }
  const resolvedCategoryName =
    typeof categoryName === "string" && categoryName.trim().length >= 2
      ? categoryName.trim()
      : typeof category === "string"
        ? category.trim()
        : "";
  if (resolvedCategoryName.length < 2) {
    throw new HttpsError("invalid-argument", "Product category is required.");
  }
  const resolvedCategoryId = typeof categoryId === "string" ? categoryId.trim() : "";
  if (typeof price !== "number" || price <= 0) {
    throw new HttpsError("invalid-argument", "Price must be greater than 0.");
  }
  const safeDiscount = typeof discount === "number" ? discount : 0;
  if (safeDiscount < 0 || safeDiscount > 99) {
    throw new HttpsError("invalid-argument", "Discount must be between 0 and 99.");
  }
  if (!Number.isInteger(stock) || stock < 0) {
    throw new HttpsError("invalid-argument", "Stock must be a non-negative integer.");
  }

  // Validate imageUrls: 1..5 valid Cloudinary HTTPS URLs from the authorized account
  if (!Array.isArray(imageUrls) || imageUrls.length < 1 || imageUrls.length > 5) {
    throw new HttpsError("invalid-argument", "Between 1 and 5 product images are required.");
  }
  for (const url of imageUrls) {
    const isAllowed =
      typeof url === "string" &&
      ALLOWED_IMAGE_PREFIXES.some((prefix) => url.startsWith(prefix));
    if (!isAllowed) {
      throw new HttpsError(
        "invalid-argument",
        "All product images must be uploaded to the authorized Cloudinary account."
      );
    }
  }

  // Optional secure backend AI image moderation (if configured via IMAGE_MODERATION_ENDPOINT)
  const moderationEndpoint = process.env.IMAGE_MODERATION_ENDPOINT;
  const moderationRequired = process.env.IMAGE_MODERATION_REQUIRED === "true";
  if (moderationEndpoint && typeof moderationEndpoint === "string") {
    try {
      const modResp = await fetch(moderationEndpoint, {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          ...(process.env.IMAGE_MODERATION_TOKEN
            ? { Authorization: `Bearer ${process.env.IMAGE_MODERATION_TOKEN}` }
            : {}),
        },
        body: JSON.stringify({ imageUrls, shopId: shop.shopId, ownerId: uid }),
        signal: AbortSignal.timeout(10000),
      });
      if (!modResp.ok) {
        if (moderationRequired) {
          throw new HttpsError(
            "unavailable",
            "Image moderation service is temporarily unavailable. Please try again shortly."
          );
        }
      } else {
        const modData = await modResp.json();
        if (modData && modData.approved === false) {
          throw new HttpsError(
            "failed-precondition",
            modData.message || "Image rejected. Please upload an appropriate product photograph."
          );
        }
      }
    } catch (modErr) {
      if (modErr instanceof HttpsError) throw modErr;
      console.warn("Optional backend image moderation check unavailable:", modErr.message);
      if (moderationRequired) {
        throw new HttpsError(
          "unavailable",
          "Image moderation service is temporarily unavailable. Please try again shortly."
        );
      }
    }
  } else if (moderationPassed === false) {
    throw new HttpsError(
      "failed-precondition",
      "Image rejected. Please upload an appropriate product photograph."
    );
  }

  const prodRef = productId
    ? db.collection("products").doc(productId)
    : db.collection("products").doc();

  if (productId) {
    const existingSnap = await prodRef.get();
    if (!existingSnap.exists) {
      throw new HttpsError("not-found", "Product to update was not found.");
    }
    const existingData = existingSnap.data();
    if (existingData.ownerId !== uid) {
      throw new HttpsError("permission-denied", "You can only update your own products.");
    }
    if (existingData.productStatus === "DELETED") {
      throw new HttpsError("failed-precondition", "Deleted products cannot be updated.");
    }
  }

  const imagePublicIds = imageUrls.map((rawUrl) => {
    const marker = "/image/upload/";
    const afterUpload = String(rawUrl || "").split(marker)[1] || "";
    const segments = afterUpload.split("?")[0].split("/").filter(Boolean);
    while (
      segments.length > 0 &&
      (segments[0].includes(",") || /^(f|q|w|c)_/.test(segments[0]))
    ) {
      segments.shift();
    }
    if (segments.length > 0 && /^v\d+$/.test(segments[0])) {
      segments.shift();
    }
    const joined = segments.join("/");
    const dotIdx = joined.lastIndexOf(".");
    return dotIdx > 0 ? joined.slice(0, dotIdx) : joined;
  }).filter(Boolean);

  const payload = {
    productId: prodRef.id,
    shopDocId: shopDoc.id,
    shopId: shop.shopId,
    shopName: shop.shopName,
    shopVerified: true,
    shopActive: true,
    ownerId: uid,
    productName: productName.trim(),
    description: description.trim(),
    category: resolvedCategoryName,
    categoryId: resolvedCategoryId,
    categoryName: resolvedCategoryName,
    price,
    discount: safeDiscount,
    stock,
    imageUrls,
    imagePublicIds,
    moderationStatus: "APPROVED",
    productStatus: "ACTIVE",
    updatedAt: FieldValue.serverTimestamp(),
  };

  if (!productId) {
    payload.createdAt = FieldValue.serverTimestamp();
  }

  await prodRef.set(payload, { merge: true });

  return { success: true, productId: prodRef.id };
});

// 9. Product Deletion (Owner or Admin)
exports.deleteProduct = onCall({ region: "asia-south1" }, async (request) => {
  const uid = requireAuth(request);
  const { productId } = request.data || {};
  if (!productId || typeof productId !== "string") {
    throw new HttpsError("invalid-argument", "productId is required.");
  }

  const prodRef = db.collection("products").doc(productId);
  const prodSnap = await prodRef.get();
  if (!prodSnap.exists) {
    throw new HttpsError("not-found", "Product not found.");
  }

  const isCallerAdmin =
    request.auth.token?.role === "ADMIN" ||
    (await db.collection("admins").doc(uid).get()).exists;

  if (!isCallerAdmin && prodSnap.data().ownerId !== uid) {
    throw new HttpsError("permission-denied", "Not authorized to delete this product.");
  }

  await prodRef.update({
    productStatus: "DELETED",
    updatedAt: FieldValue.serverTimestamp(),
  });

  return { success: true, productStatus: "DELETED" };
});

// 10. Admin Account Status Control (Customer, Shop Owner, Delivery Partner)
exports.setAccountStatus = onCall({ region: "asia-south1" }, async (request) => {
  await requireAdmin(request);
  const { targetUid, accountStatus } = request.data || {};
  if (!targetUid || !["ACTIVE", "SUSPENDED"].includes(accountStatus)) {
    throw new HttpsError("invalid-argument", "Valid targetUid and accountStatus required.");
  }

  const userRef = db.collection("users").doc(targetUid);
  const userSnap = await userRef.get();
  if (!userSnap.exists) {
    throw new HttpsError("not-found", "User not found.");
  }

  const batch = db.batch();
  batch.update(userRef, { accountStatus, updatedAt: FieldValue.serverTimestamp() });

  const partnerRef = db.collection("deliveryPartners").doc(targetUid);
  const partnerSnap = await partnerRef.get();
  if (partnerSnap.exists) {
    batch.update(partnerRef, { accountStatus, updatedAt: FieldValue.serverTimestamp() });
  }
  await batch.commit();

  await auth.updateUser(targetUid, { disabled: accountStatus === "SUSPENDED" });

  await sendNotification(
    targetUid,
    accountStatus === "ACTIVE" ? "Account Reactivated" : "Account Suspended",
    accountStatus === "ACTIVE"
      ? "Your account has been reactivated by Admin."
      : "Your account has been suspended by Admin.",
    "ACCOUNT_STATUS"
  );

  return { success: true, accountStatus };
});

async function adjustOrderStock(items, deltaSign, idempotencyDocId = "") {
  if (!Array.isArray(items) || items.length === 0) return;

  const qtyByProduct = new Map();
  for (const item of items) {
    if (!item || typeof item.productId !== "string" || !item.productId.trim()) continue;
    const qty = Number(item.qty || 0);
    if (!Number.isFinite(qty) || qty <= 0) continue;
    const pid = item.productId.trim();
    qtyByProduct.set(pid, (qtyByProduct.get(pid) || 0) + Math.floor(qty));
  }
  if (qtyByProduct.size === 0) return;

  await db.runTransaction(async (tx) => {
    const markerRef = idempotencyDocId
      ? db.collection("counters").doc(sanitizeNotificationDocId(idempotencyDocId))
      : null;
    const refs = Array.from(qtyByProduct.keys()).map((pid) => db.collection("products").doc(pid));
    const [markerSnap, ...snaps] = await Promise.all([
      markerRef ? tx.get(markerRef) : Promise.resolve(null),
      ...refs.map((ref) => tx.get(ref)),
    ]);
    if (markerSnap && markerSnap.exists) {
      return;
    }

    snaps.forEach((snap, idx) => {
      if (!snap.exists) return;
      const data = snap.data() || {};
      const currentStock = Number.isFinite(Number(data.stock)) ? Number(data.stock) : 0;
      const pid = snap.id;
      const delta = deltaSign * (qtyByProduct.get(pid) || 0);
      const nextStock = Math.max(0, currentStock + delta);
      tx.update(refs[idx], {
        stock: nextStock,
        updatedAt: FieldValue.serverTimestamp(),
      });
    });

    if (markerRef) {
      tx.set(markerRef, {
        deltaSign,
        updatedAt: FieldValue.serverTimestamp(),
      });
    }
  });
}

// 11. Order Created Trigger: Decrement product stock and notify Admin & relevant Shop Owner
exports.onOrderCreated = onDocumentCreated(
  { document: "orders/{orderId}", region: "asia-south1" },
  async (event) => {
    const order = event.data?.data();
    const orderId = event.params.orderId;
    if (!order) return;

    const orderStatus = String(order.orderStatus || "").trim().toUpperCase();
    const hasItems = Array.isArray(order.items) && order.items.length > 0;
    const totalAmount = Number(order.totalAmount || 0);
    if (
      orderStatus === "CANCELLED" ||
      orderStatus === "FAILED" ||
      orderStatus === "PENDING_PAYMENT" ||
      !hasItems ||
      !Number.isFinite(totalAmount) ||
      totalAmount <= 0
    ) {
      console.info(`Skipping stock adjustment and notifications for incomplete/failed order ${orderId}`);
      return;
    }

    try {
      await adjustOrderStock(order.items, -1, `stock_dec_${orderId}`);
    } catch (err) {
      console.error(`Failed to decrement stock for order ${orderId}:`, err);
    }

    let resolvedShopOwnerId = typeof order.shopOwnerId === "string" ? order.shopOwnerId.trim() : "";
    let resolvedShopId = normalizeShopId(order.shopId);
    const shopDocId = typeof order.shopDocId === "string" ? order.shopDocId.trim() : "";

    if (shopDocId) {
      const shopSnap = await db.collection("shops").doc(shopDocId).get();
      if (shopSnap.exists) {
        const shopData = shopSnap.data() || {};
        const verification = String(shopData.verificationStatus || "").trim().toUpperCase();
        const shopState = String(shopData.shopStatus || "").trim().toUpperCase();
        if (verification === "VERIFIED" && shopState === "ACTIVE") {
          resolvedShopOwnerId =
            (typeof shopData.ownerId === "string" && shopData.ownerId.trim()) ||
            resolvedShopOwnerId ||
            shopDocId;
          resolvedShopId = normalizeShopId(shopData.shopId) || resolvedShopId;
        } else {
          resolvedShopOwnerId = "";
        }
      }
    }

    const recipients = new Set();
    if (resolvedShopOwnerId) {
      recipients.add(resolvedShopOwnerId);
    }

    const [adminsSnap, adminUsersSnap] = await Promise.all([
      db.collection("admins").get(),
      db.collection("users").where("role", "==", "ADMIN").get(),
    ]);
    adminsSnap.docs.forEach((doc) => {
      if (doc.id && doc.id.trim()) recipients.add(doc.id.trim());
    });
    adminUsersSnap.docs.forEach((doc) => {
      const data = doc.data() || {};
      if (String(data.accountStatus || "").trim().toUpperCase() === "ACTIVE" && doc.id?.trim()) {
        recipients.add(doc.id.trim());
      }
    });

    if (recipients.size === 0) return;

    await Promise.allSettled(
      Array.from(recipients).map((recipientUid) =>
        sendNotification(
          recipientUid,
          "New Order Received!",
          "A customer has placed a new order. Please check your orders.",
          "ORDER_CREATED",
          {
            orderId,
            shopId: resolvedShopId,
            dedupeKey: `order_created_${orderId}_${recipientUid}`,
          }
        )
      )
    );
  }
);

// 12. Order Updated Trigger: Restore stock on cancel and notify Customer, Shop Owner & Assigned Delivery Partner
exports.onOrderUpdated = onDocumentUpdated(
  { document: "orders/{orderId}", region: "asia-south1" },
  async (event) => {
    const before = event.data?.before?.data();
    const after = event.data?.after?.data();
    const orderId = event.params.orderId;
    if (!before || !after) return;

    const statusChanged = before.orderStatus !== after.orderStatus;
    const beforePartnerId = typeof before.deliveryPartnerId === "string" ? before.deliveryPartnerId.trim() : "";
    const afterPartnerId = typeof after.deliveryPartnerId === "string" ? after.deliveryPartnerId.trim() : "";
    const partnerNewlyAssigned = Boolean(afterPartnerId) && afterPartnerId !== beforePartnerId;
    const normalizedShopId = normalizeShopId(after.shopId);
    const eventSuffix = event.id ? `_${event.id}` : "";

    if (statusChanged && after.orderStatus === "CANCELLED") {
      try {
        await adjustOrderStock(after.items, 1, `stock_inc_${orderId}`);
      } catch (err) {
        console.error(`Failed to restore stock for cancelled order ${orderId}:`, err);
      }

      if (after.customerId) {
        await sendNotification(
          after.customerId,
          "Order Cancelled",
          `Order #${orderId.slice(0, 8)} at ${after.shopName || "the shop"} has been cancelled.`,
          "ORDER_CANCELLED",
          {
            orderId,
            shopId: normalizedShopId,
            ...(eventSuffix ? { dedupeKey: `order_cancelled_${orderId}_${after.customerId}${eventSuffix}` } : {}),
          }
        );
      }
      if (after.shopOwnerId) {
        await sendNotification(
          after.shopOwnerId,
          "Order Cancelled",
          `Order #${orderId.slice(0, 8)} was cancelled.`,
          "ORDER_CANCELLED",
          {
            orderId,
            shopId: normalizedShopId,
            ...(eventSuffix ? { dedupeKey: `order_cancelled_${orderId}_${after.shopOwnerId}${eventSuffix}` } : {}),
          }
        );
      }
    } else if (statusChanged) {
      const shortId = orderId.slice(0, 8);
      const shopLabel = after.shopName || "Shop";
      if (after.customerId) {
        const statusMeta = {
          CONFIRMED: ["Order Confirmed", `${shopLabel} confirmed your order #${shortId}.`, "ORDER_CONFIRMED"],
          PACKED: ["Order Packed", `Your order #${shortId} is packed and ready for dispatch.`, "ORDER_PACKED"],
          OUT_FOR_DELIVERY: ["Out for Delivery", `Your order #${shortId} is on the way!`, "ORDER_OUT_FOR_DELIVERY"],
          DELIVERED: [
            "Order Delivered",
            `Your order #${shortId} has been delivered. Thank you for shopping with Arun Bazaar!`,
            "ORDER_DELIVERED",
          ],
        }[after.orderStatus];

        if (statusMeta) {
          await sendNotification(after.customerId, statusMeta[0], statusMeta[1], statusMeta[2], {
            orderId,
            shopId: normalizedShopId,
            ...(eventSuffix ? { dedupeKey: `order_status_${orderId}_${after.orderStatus}_${after.customerId}${eventSuffix}` } : {}),
          });
        }
      }

      if (after.orderStatus === "DELIVERED") {
        const paymentMethod = String(after.paymentMethod || "COD").trim().toUpperCase();
        const paymentStatus = String(after.paymentStatus || "PENDING").trim().toUpperCase();
        if (paymentMethod === "COD" && paymentStatus !== "PAID") {
          try {
            await db.collection("orders").doc(orderId).update({
              paymentStatus: "PAID",
              paymentTimestamp: FieldValue.serverTimestamp(),
              updatedAt: FieldValue.serverTimestamp(),
            });
          } catch (codErr) {
            console.error(`Failed to mark COD payment PAID for delivered order ${orderId}:`, codErr);
          }
        }
      }

      if (after.orderStatus === "DELIVERED" && after.shopOwnerId) {
        await sendNotification(
          after.shopOwnerId,
          "Order Delivered",
          `Order #${shortId} was delivered to ${after.customerName || "the customer"}.`,
          "ORDER_DELIVERED",
          {
            orderId,
            shopId: normalizedShopId,
            ...(eventSuffix ? { dedupeKey: `order_delivered_${orderId}_${after.shopOwnerId}${eventSuffix}` } : {}),
          }
        );
      }
    }

    if (
      partnerNewlyAssigned &&
      after.orderStatus !== "CANCELLED" &&
      after.orderStatus !== "DELIVERED"
    ) {
      const partnerSnap = await db.collection("deliveryPartners").doc(afterPartnerId).get();
      const partnerData = partnerSnap.exists ? partnerSnap.data() || {} : null;
      const partnerVerified = String(partnerData?.verificationStatus || "").trim().toUpperCase() === "VERIFIED";
      const partnerActive = String(partnerData?.accountStatus || "").trim().toUpperCase() === "ACTIVE";
      const partnerShopId = normalizeShopId(partnerData?.linkedShopId);
      const shopMatches = !normalizedShopId || partnerShopId === normalizedShopId;

      if (partnerData && partnerVerified && partnerActive && shopMatches) {
        await sendNotification(
          afterPartnerId,
          "New Delivery Assigned!",
          "A new customer order has been assigned to you. Open Arun Bazaar to view delivery details.",
          "DELIVERY_ASSIGNED",
          {
            orderId,
            shopId: normalizedShopId,
            ...(eventSuffix ? { dedupeKey: `delivery_assigned_${orderId}_${afterPartnerId}${eventSuffix}` } : {}),
          }
        );
      } else {
        console.warn(
          `Skipped delivery assignment notification for order ${orderId}: partner ${afterPartnerId} failed verified/active/shop check.`
        );
      }
    }
  }
);

function extractPublicIdFromCloudinaryUrl(rawUrl) {
  const marker = "/image/upload/";
  const afterUpload = String(rawUrl || "").split(marker)[1] || "";
  const segments = afterUpload.split("?")[0].split("/").filter(Boolean);
  while (
    segments.length > 0 &&
    (segments[0].includes(",") || /^(f|q|w|c)_/.test(segments[0]))
  ) {
    segments.shift();
  }
  if (segments.length > 0 && /^v\d+$/.test(segments[0])) {
    segments.shift();
  }
  const joined = segments.join("/");
  const dotIdx = joined.lastIndexOf(".");
  return dotIdx > 0 ? joined.slice(0, dotIdx) : joined;
}

function toTimestampSeconds(ts) {
  if (!ts) return 0;
  if (typeof ts.seconds === "number") return ts.seconds;
  if (typeof ts._seconds === "number") return ts._seconds;
  return 0;
}

function toTimestampNanoseconds(ts) {
  if (!ts) return 0;
  if (typeof ts.nanoseconds === "number") return ts.nanoseconds;
  if (typeof ts._nanoseconds === "number") return ts._nanoseconds;
  return 0;
}

// 13. Public Read-Only Catalog API (guest browsing without exposing private/PII collections)
exports.getPublicCatalog = onRequest(
  { region: "asia-south1", cors: true, invoker: "public" },
  async (req, res) => {
    if (req.method !== "GET" && req.method !== "HEAD") {
      res.status(405).json({ error: "Method Not Allowed" });
      return;
    }

    try {
      const [shopsSnap, categoriesSnap, productsSnap] = await Promise.all([
        db.collection("shops")
          .where("verificationStatus", "==", "VERIFIED")
          .where("shopStatus", "==", "ACTIVE")
          .get(),
        db.collection("categories")
          .where("categoryStatus", "==", "ACTIVE")
          .get(),
        db.collection("products")
          .where("productStatus", "==", "ACTIVE")
          .where("moderationStatus", "==", "APPROVED")
          .where("shopVerified", "==", true)
          .where("shopActive", "==", true)
          .get(),
      ]);

      const verifiedShopByDocOrOwner = new Map();
      const verifiedShopByCode = new Map();
      const publicShops = [];

      for (const doc of shopsSnap.docs) {
        const s = doc.data() || {};
        const verification = String(s.verificationStatus || "").trim().toUpperCase();
        const status = String(s.shopStatus || "").trim().toUpperCase();
        if (verification !== "VERIFIED" || status !== "ACTIVE") continue;

        const shopDocId = doc.id;
        const ownerId = String(s.ownerId || doc.id).trim();
        const shopId = normalizeShopId(s.shopId);
        const logoUrl = String(
          s.logoUrl || s.photoUrl || s.shopLogoUrl || s.shopLogo || s.imageUrl || ""
        ).trim();

        const sanitizedShop = {
          shopDocId,
          shopId,
          ownerId,
          shopName: String(s.shopName || "").trim(),
          shopAddress: String(s.shopAddress || "").trim(),
          pinCode: String(s.pinCode || "").trim(),
          category: String(s.category || "").trim(),
          description: String(s.description || "").trim(),
          logoUrl,
          verificationStatus: "VERIFIED",
          shopStatus: "ACTIVE",
          manuallyClosed: Boolean(s.manuallyClosed),
          openingTime: String(s.openingTime || "09:00 AM"),
          closingTime: String(s.closingTime || "09:00 PM"),
          workingDays: Array.isArray(s.workingDays) ? s.workingDays : ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat"],
          weeklyHoliday: String(s.weeklyHoliday || "Sunday"),
          createdAtSeconds: toTimestampSeconds(s.createdAt),
        };

        publicShops.push(sanitizedShop);
        verifiedShopByDocOrOwner.set(shopDocId, sanitizedShop);
        if (ownerId) verifiedShopByDocOrOwner.set(ownerId, sanitizedShop);
        if (shopId) verifiedShopByCode.set(shopId, sanitizedShop);
      }

      publicShops.sort((a, b) => a.shopName.toLowerCase().localeCompare(b.shopName.toLowerCase()));

      const publicCategories = [];
      for (const doc of categoriesSnap.docs) {
        const c = doc.data() || {};
        const name = String(c.categoryName || "").trim();
        const status = String(c.categoryStatus || "ACTIVE").trim().toUpperCase();
        if (!name || status !== "ACTIVE") continue;
        publicCategories.push({
          categoryId: String(c.categoryId || doc.id).trim(),
          categoryName: name,
          categoryStatus: "ACTIVE",
        });
      }
      publicCategories.sort((a, b) =>
        a.categoryName.toLowerCase().localeCompare(b.categoryName.toLowerCase())
      );

      const publicProducts = [];
      for (const doc of productsSnap.docs) {
        const p = doc.data() || {};
        if (
          String(p.productStatus || "").trim().toUpperCase() !== "ACTIVE" ||
          String(p.moderationStatus || "").trim().toUpperCase() !== "APPROVED" ||
          p.shopVerified !== true ||
          p.shopActive !== true
        ) {
          continue;
        }

        const pShopDocId = String(p.shopDocId || "").trim();
        const pOwnerId = String(p.ownerId || "").trim();
        const pShopId = normalizeShopId(p.shopId);
        const matchedShop =
          verifiedShopByDocOrOwner.get(pShopDocId) ||
          verifiedShopByDocOrOwner.get(pOwnerId) ||
          (pShopId ? verifiedShopByCode.get(pShopId) : null);

        if (!matchedShop) continue;

        const rawImages = Array.isArray(p.imageUrls) ? p.imageUrls : [];
        const cleanUrls = rawImages
          .map((u) => String(u || "").trim().replace("http://res.cloudinary.com/", "https://res.cloudinary.com/"))
          .filter((u) => ALLOWED_IMAGE_PREFIXES.some((prefix) => u.startsWith(prefix)))
          .slice(0, 5);

        const storedPublicIds = Array.isArray(p.imagePublicIds)
          ? p.imagePublicIds.map((id) => String(id || "").trim()).filter(Boolean).slice(0, 5)
          : [];
        const imagePublicIds = storedPublicIds.length > 0
          ? storedPublicIds
          : cleanUrls.map(extractPublicIdFromCloudinaryUrl).filter(Boolean);

        publicProducts.push({
          productId: String(p.productId || doc.id).trim(),
          shopDocId: matchedShop.shopDocId,
          shopId: matchedShop.shopId || pShopId,
          shopName: String(p.shopName || matchedShop.shopName || "").trim(),
          shopVerified: true,
          shopActive: true,
          ownerId: matchedShop.ownerId || pOwnerId,
          productName: String(p.productName || "").trim(),
          description: String(p.description || "").trim(),
          category: String(p.category || "").trim(),
          categoryId: String(p.categoryId || "").trim(),
          categoryName: String(p.categoryName || p.category || "").trim(),
          price: Number(p.price) || 0,
          discount: Number(p.discount) || 0,
          stock: Math.max(0, Math.trunc(Number(p.stock) || 0)),
          imageUrls: cleanUrls,
          imagePublicIds,
          moderationStatus: "APPROVED",
          productStatus: "ACTIVE",
          createdAtSeconds: toTimestampSeconds(p.createdAt),
          createdAtNanoseconds: toTimestampNanoseconds(p.createdAt),
          updatedAtSeconds: toTimestampSeconds(p.updatedAt),
        });
      }

      publicProducts.sort((a, b) => {
        if (b.createdAtSeconds !== a.createdAtSeconds) {
          return b.createdAtSeconds - a.createdAtSeconds;
        }
        if (b.createdAtNanoseconds !== a.createdAtNanoseconds) {
          return b.createdAtNanoseconds - a.createdAtNanoseconds;
        }
        return a.productId.localeCompare(b.productId);
      });

      res.set("Cache-Control", "public, max-age=15, s-maxage=30");
      if (req.method === "HEAD") {
        res.status(200).end();
        return;
      }
      res.status(200).json({
        ok: true,
        shops: publicShops,
        categories: publicCategories,
        products: publicProducts,
      });
    } catch (err) {
      console.error("getPublicCatalog failed:", err);
      res.status(500).json({ error: "Unable to load public catalog right now." });
    }
  }
);

async function resolvePaymentConfig() {
  let docData = {};
  try {
    const snap = await db.collection("settings").doc("paymentConfig").get();
    if (snap.exists) {
      docData = snap.data() || {};
    }
  } catch (err) {
    console.warn("Unable to read settings/paymentConfig:", err.message);
  }

  const razorpayKeyId =
    readSecretSafely(RAZORPAY_KEY_ID_SECRET, "RAZORPAY_KEY_ID") ||
    String(docData.razorpayKeyId || "").trim();
  const razorpayKeySecret = readSecretSafely(RAZORPAY_KEY_SECRET_SECRET, "RAZORPAY_KEY_SECRET");

  return {
    razorpayKeyId,
    razorpayKeySecret,
  };
}

function validateCheckoutInputs(data) {
  const deliveryAddress = typeof data?.deliveryAddress === "string" ? data.deliveryAddress.trim() : "";
  if (deliveryAddress.length < 5 || deliveryAddress.length > 300) {
    throw new HttpsError("invalid-argument", "Delivery address must be between 5 and 300 characters.");
  }
  const rawKey = typeof data?.idempotencyKey === "string" ? data.idempotencyKey.trim() : "";
  const idempotencyKey = paymentService.sanitizeIdPart(rawKey);
  if (!idempotencyKey || idempotencyKey.length < 6) {
    throw new HttpsError("invalid-argument", "Valid idempotencyKey is required.");
  }
  const rawMethod = typeof data?.paymentMethod === "string" ? data.paymentMethod.trim().toUpperCase() : "RAZORPAY";
  if (rawMethod !== "RAZORPAY" && rawMethod !== "UPI") {
    throw new HttpsError("invalid-argument", "Unsupported online paymentMethod. Use RAZORPAY or UPI.");
  }
  return { deliveryAddress, idempotencyKey, paymentMethod: rawMethod, items: data?.items };
}

// 14. Create Razorpay Order securely on backend for Razorpay and Razorpay-powered UPI flows
exports.createRazorpayOrder = onCall(
  {
    region: "asia-south1",
    secrets: [RAZORPAY_KEY_ID_SECRET, RAZORPAY_KEY_SECRET_SECRET],
  },
  async (request) => {
    const uid = requireAuth(request);
    const user = await requireActiveUser(uid);
    const { deliveryAddress, idempotencyKey, paymentMethod, items } = validateCheckoutInputs(request.data || {});

    const { shopOrderBlueprints, orderAmount, amountPaise } =
      await paymentService.validateAndGroupCheckoutItems({
        db,
        cartItems: items,
        HttpsErrorCtor: HttpsError,
      });

    const methodPrefix = paymentMethod === "UPI" ? "upi" : "rzp";
    const sessionId = `${methodPrefix}_${paymentService.sanitizeIdPart(uid).slice(0, 20)}_${idempotencyKey}`;
    const sessionRef = db.collection("paymentSessions").doc(sessionId);
    const existingSnap = await sessionRef.get();
    if (existingSnap.exists) {
      const existing = existingSnap.data() || {};
      if (existing.customerId !== uid) {
        throw new HttpsError("permission-denied", "Payment session does not belong to current customer.");
      }
      const status = String(existing.paymentStatus || "").toUpperCase();
      if (status === "PAID" && Array.isArray(existing.createdOrderIds) && existing.createdOrderIds.length > 0) {
        return {
          alreadyPaid: true,
          sessionId,
          paymentMethod: existing.paymentMethod || paymentMethod,
          razorpayOrderId: existing.razorpayOrderId || "",
          orderIds: existing.createdOrderIds,
          orderAmount: Number(existing.orderAmount || orderAmount),
          amountPaise: Number(existing.amountPaise || amountPaise),
          currency: "INR",
        };
      }
      if (
        status === "PENDING" &&
        existing.razorpayOrderId &&
        existing.paymentMethod === paymentMethod &&
        Number(existing.amountPaise) === amountPaise &&
        existing.deliveryAddress === deliveryAddress
      ) {
        const cfg = await resolvePaymentConfig();
        return {
          alreadyPaid: false,
          sessionId,
          paymentMethod,
          razorpayOrderId: existing.razorpayOrderId,
          amountPaise,
          orderAmount,
          currency: "INR",
          keyId: cfg.razorpayKeyId,
          customerName: user.fullName || "Customer",
          customerEmail: user.email || request.auth.token?.email || "",
          customerPhone: user.phone || "",
        };
      }
    }

    const config = await resolvePaymentConfig();
    if (!config.razorpayKeyId || !config.razorpayKeySecret) {
      throw new HttpsError(
        "failed-precondition",
        "Razorpay API keys are not configured in Firebase Functions secrets (RAZORPAY_KEY_ID and RAZORPAY_KEY_SECRET)."
      );
    }

    let rzpOrder;
    try {
      rzpOrder = await paymentService.createRazorpayOrderViaApi({
        keyId: config.razorpayKeyId,
        keySecret: config.razorpayKeySecret,
        amountPaise,
        receipt: sessionId.slice(0, 40),
        notes: {
          customerId: uid,
          idempotencyKey,
          paymentMethod,
        },
      });
    } catch (err) {
      throw new HttpsError("unavailable", err.message || "Unable to create Razorpay payment order.");
    }

    await sessionRef.set({
      sessionId,
      customerId: uid,
      customerName: String(user.fullName || "Customer").trim().slice(0, 80),
      customerPhone: String(user.phone || "0000000000").trim().slice(0, 20),
      customerEmail: String(user.email || request.auth.token?.email || "").trim().slice(0, 150),
      deliveryAddress,
      idempotencyKey,
      paymentMethod,
      paymentStatus: "PENDING",
      razorpayOrderId: rzpOrder.id,
      paymentId: "",
      orderAmount,
      amountPaise,
      currency: "INR",
      gatewayVerified: false,
      shopOrderBlueprints,
      createdOrderIds: [],
      createdAt: FieldValue.serverTimestamp(),
      updatedAt: FieldValue.serverTimestamp(),
    });

    return {
      alreadyPaid: false,
      sessionId,
      paymentMethod,
      razorpayOrderId: rzpOrder.id,
      amountPaise,
      orderAmount,
      currency: "INR",
      keyId: config.razorpayKeyId,
      customerName: String(user.fullName || "Customer").trim(),
      customerEmail: String(user.email || request.auth.token?.email || "").trim(),
      customerPhone: String(user.phone || "").trim(),
    };
  }
);

// 15. Verify Razorpay HMAC-SHA256 signature & payment capture on backend before confirming Razorpay/UPI orders
exports.verifyRazorpayPayment = onCall(
  {
    region: "asia-south1",
    secrets: [RAZORPAY_KEY_ID_SECRET, RAZORPAY_KEY_SECRET_SECRET],
  },
  async (request) => {
    const uid = requireAuth(request);
    await requireActiveUser(uid);

    const { sessionId, razorpayOrderId, razorpayPaymentId, razorpaySignature } = request.data || {};
    if (
      !sessionId || typeof sessionId !== "string" ||
      !razorpayOrderId || typeof razorpayOrderId !== "string" ||
      !razorpayPaymentId || typeof razorpayPaymentId !== "string" ||
      !razorpaySignature || typeof razorpaySignature !== "string"
    ) {
      throw new HttpsError("invalid-argument", "Razorpay payment verification parameters are missing.");
    }

    const sessionRef = db.collection("paymentSessions").doc(sessionId.trim());
    const sessionSnap = await sessionRef.get();
    if (!sessionSnap.exists) {
      throw new HttpsError("not-found", "Payment session was not found.");
    }
    const session = sessionSnap.data() || {};
    if (session.customerId !== uid) {
      throw new HttpsError("permission-denied", "You are not authorized to verify this payment session.");
    }
    const sessionMethod = String(session.paymentMethod || "").trim().toUpperCase();
    if ((sessionMethod !== "RAZORPAY" && sessionMethod !== "UPI") || session.razorpayOrderId !== razorpayOrderId.trim()) {
      throw new HttpsError("invalid-argument", "Razorpay order mismatch.");
    }

    if (
      String(session.paymentStatus || "").toUpperCase() === "PAID" &&
      Array.isArray(session.createdOrderIds) &&
      session.createdOrderIds.length > 0
    ) {
      return {
        verified: true,
        alreadyConfirmed: true,
        paymentMethod: sessionMethod,
        paymentStatus: "PAID",
        paymentId: session.paymentId || razorpayPaymentId.trim(),
        orderIds: session.createdOrderIds,
        orderAmount: Number(session.orderAmount || 0),
        message: "Payment already verified and order confirmed.",
      };
    }

    const config = await resolvePaymentConfig();
    if (!config.razorpayKeyId || !config.razorpayKeySecret) {
      throw new HttpsError("failed-precondition", "Razorpay secret key is not configured in Firebase Functions secrets.");
    }

    const signatureValid = paymentService.verifyRazorpaySignature({
      orderId: razorpayOrderId.trim(),
      paymentId: razorpayPaymentId.trim(),
      signature: razorpaySignature.trim(),
      keySecret: config.razorpayKeySecret,
    });

    if (!signatureValid) {
      await sessionRef.update({
        paymentStatus: "FAILED",
        failureReason: "Invalid Razorpay payment signature.",
        updatedAt: FieldValue.serverTimestamp(),
      });
      throw new HttpsError("permission-denied", "Payment signature verification failed.");
    }

    const gatewayCheck = await paymentService.fetchAndVerifyRazorpayPayment({
      keyId: config.razorpayKeyId,
      keySecret: config.razorpayKeySecret,
      razorpayPaymentId: razorpayPaymentId.trim(),
      expectedOrderId: razorpayOrderId.trim(),
      expectedAmountPaise: session.amountPaise,
    });

    if (!gatewayCheck.verified) {
      await sessionRef.update({
        paymentStatus: "FAILED",
        failureReason: gatewayCheck.reason || "Payment capture verification failed.",
        updatedAt: FieldValue.serverTimestamp(),
      });
      throw new HttpsError(
        "failed-precondition",
        gatewayCheck.reason || "Razorpay payment could not be verified."
      );
    }

    const commitResult = await paymentService.commitVerifiedOrdersTransaction({
      db,
      FieldValue,
      sessionRef,
      paymentMethod: sessionMethod,
      paymentId: gatewayCheck.paymentId || razorpayPaymentId.trim(),
      razorpayOrderId: razorpayOrderId.trim(),
      expectedAmountPaise: session.amountPaise,
    });

    return {
      verified: true,
      alreadyConfirmed: commitResult.alreadyConfirmed,
      paymentMethod: sessionMethod,
      paymentStatus: "PAID",
      paymentId: commitResult.paymentId,
      orderIds: commitResult.orderIds,
      orderAmount: commitResult.orderAmount,
      message: sessionMethod === "UPI"
        ? "UPI payment verified and order confirmed."
        : "Payment verified and order confirmed.",
    };
  }
);

// 16. Update payment session status cleanly on client cancellation or failed checkout launch
exports.updatePaymentSessionStatus = onCall({ region: "asia-south1" }, async (request) => {
  const uid = requireAuth(request);
  await requireActiveUser(uid);

  const { sessionId, status, reason } = request.data || {};
  const cleanStatus = String(status || "").trim().toUpperCase();
  if (!sessionId || typeof sessionId !== "string" || !["CANCELLED", "FAILED"].includes(cleanStatus)) {
    throw new HttpsError("invalid-argument", "Valid sessionId and status (CANCELLED|FAILED) required.");
  }

  const sessionRef = db.collection("paymentSessions").doc(sessionId.trim());
  const sessionSnap = await sessionRef.get();
  if (!sessionSnap.exists) {
    return { success: true };
  }
  const session = sessionSnap.data() || {};
  if (session.customerId !== uid) {
    throw new HttpsError("permission-denied", "Unauthorized payment session update.");
  }
  if (String(session.paymentStatus || "").toUpperCase() === "PAID") {
    return { success: true, paymentStatus: "PAID" };
  }

  await sessionRef.update({
    paymentStatus: cleanStatus,
    failureReason: String(reason || "").trim().slice(0, 300),
    updatedAt: FieldValue.serverTimestamp(),
  });
  return { success: true, paymentStatus: cleanStatus };
});


