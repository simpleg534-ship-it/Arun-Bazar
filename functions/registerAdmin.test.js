const test = require("node:test");
const assert = require("node:assert/strict");
const Module = require("node:module");

class FakeHttpsError extends Error {
  constructor(code, message) {
    super(message);
    this.code = code;
    this.name = "HttpsError";
  }
}

const docs = new Map();
const customClaimsByUid = new Map();
const disabledByUid = new Map();

const sentSingleMessages = [];
const sentMulticastMessages = [];
const invalidTokensForTest = new Set();

function cloneValue(val) {
  if (val === undefined) return undefined;
  if (val === null || typeof val !== "object") return val;
  if (Array.isArray(val)) return val.map(cloneValue);
  const out = {};
  for (const [k, v] of Object.entries(val)) {
    out[k] = cloneValue(v);
  }
  return out;
}

function applyFieldOp(existingVal, incomingVal) {
  if (incomingVal && typeof incomingVal === "object" && incomingVal.__op === "arrayRemove") {
    const arr = Array.isArray(existingVal) ? existingVal : [];
    const removeSet = new Set(incomingVal.items || []);
    return arr.filter((item) => !removeSet.has(item));
  }
  return incomingVal;
}

function applyWrite(path, data, merge = false) {
  const incoming = cloneValue(data);
  if (!merge || !docs.has(path)) {
    const clean = {};
    for (const [k, v] of Object.entries(incoming)) {
      if (v !== "__DELETE__") {
        clean[k] = applyFieldOp([], v);
      }
    }
    docs.set(path, clean);
    return;
  }
  const existing = cloneValue(docs.get(path));
  for (const [k, v] of Object.entries(incoming)) {
    if (v === "__DELETE__") {
      delete existing[k];
    } else {
      existing[k] = applyFieldOp(existing[k], v);
    }
  }
  docs.set(path, existing);
}

let autoIdCounter = 0;
function makeDocRef(collectionName, docId) {
  const id = docId || `auto_${++autoIdCounter}`;
  const path = `${collectionName}/${id}`;
  return {
    id,
    path,
    async get() {
      const data = docs.get(path);
      return {
        id,
        exists: data !== undefined,
        data: () => (data !== undefined ? cloneValue(data) : undefined),
      };
    },
    async set(data, options = {}) {
      applyWrite(path, data, Boolean(options && options.merge));
    },
    async update(data) {
      if (!docs.has(path)) {
        throw new Error(`Document not found for update: ${path}`);
      }
      applyWrite(path, data, true);
    },
    async delete() {
      docs.delete(path);
    },
  };
}

const fakeDb = {
  collection(collectionName) {
    return {
      doc(docId) {
        return makeDocRef(collectionName, docId);
      },
      async get() {
        const matched = [];
        for (const [path, data] of docs.entries()) {
          if (!path.startsWith(`${collectionName}/`)) continue;
          const id = path.slice(collectionName.length + 1);
          matched.push({
            id,
            ref: makeDocRef(collectionName, id),
            data: () => cloneValue(data),
          });
        }
        return { empty: matched.length === 0, docs: matched };
      },
      where(field, op, value) {
        const filters = [{ field, op, value }];
        const builder = {
          where(nextField, nextOp, nextValue) {
            filters.push({ field: nextField, op: nextOp, value: nextValue });
            return builder;
          },
          async get() {
            const matched = [];
            for (const [path, data] of docs.entries()) {
              if (!path.startsWith(`${collectionName}/`)) continue;
              const matchesAll = filters.every((f) => f.op === "==" && data[f.field] === f.value);
              if (matchesAll) {
                const id = path.slice(collectionName.length + 1);
                matched.push({
                  id,
                  ref: makeDocRef(collectionName, id),
                  data: () => cloneValue(data),
                });
              }
            }
            return { empty: matched.length === 0, docs: matched };
          },
          limit(n) {
            return {
              async get() {
                const full = await builder.get();
                const sliced = full.docs.slice(0, n);
                return { empty: sliced.length === 0, docs: sliced };
              },
            };
          },
        };
        return builder;
      },
    };
  },
  batch() {
    const ops = [];
    return {
      set(ref, data, options) {
        ops.push(() => ref.set(data, options));
      },
      update(ref, data) {
        ops.push(() => ref.update(data));
      },
      delete(ref) {
        ops.push(() => ref.delete());
      },
      async commit() {
        for (const op of ops) {
          await op();
        }
      },
    };
  },
  async runTransaction(fn) {
    const ops = [];
    const tx = {
      get: (ref) => ref.get(),
      set: (ref, data, options) => ops.push(() => ref.set(data, options)),
      update: (ref, data) => ops.push(() => ref.update(data)),
      delete: (ref) => ops.push(() => ref.delete()),
    };
    const result = await fn(tx);
    for (const op of ops) {
      await op();
    }
    return result;
  },
};

const fakeAuth = {
  async setCustomUserClaims(uid, claims) {
    customClaimsByUid.set(uid, cloneValue(claims));
  },
  async updateUser(uid, props) {
    if (typeof props.disabled === "boolean") {
      disabledByUid.set(uid, props.disabled);
    }
  },
};

const originalLoad = Module._load;
Module._load = function patchedLoad(request, parent, isMain) {
  if (request === "firebase-functions/v2/https") {
    return {
      HttpsError: FakeHttpsError,
      onCall(optsOrHandler, maybeHandler) {
        const handler = typeof optsOrHandler === "function" ? optsOrHandler : maybeHandler;
        handler._opts = typeof optsOrHandler === "function" ? {} : optsOrHandler;
        return handler;
      },
      onRequest(optsOrHandler, maybeHandler) {
        const handler = typeof optsOrHandler === "function" ? optsOrHandler : maybeHandler;
        handler._opts = typeof optsOrHandler === "function" ? {} : optsOrHandler;
        return handler;
      },
    };
  }
  if (request === "firebase-functions/v2/firestore") {
    return {
      onDocumentCreated: (_opts, handler) => handler,
      onDocumentUpdated: (_opts, handler) => handler,
    };
  }
  if (request === "firebase-admin/app") {
    return { initializeApp: () => ({}) };
  }
  if (request === "firebase-admin/auth") {
    return { getAuth: () => fakeAuth };
  }
  if (request === "firebase-admin/firestore") {
    return {
      getFirestore: () => fakeDb,
      FieldValue: {
        serverTimestamp: () => "__SERVER_TIMESTAMP__",
        delete: () => "__DELETE__",
        arrayRemove: (...items) => ({ __op: "arrayRemove", items }),
      },
    };
  }
  if (request === "firebase-admin/messaging") {
    return {
      getMessaging: () => ({
        async send(msg) {
          sentSingleMessages.push(cloneValue(msg));
          if (invalidTokensForTest.has(msg.token)) {
            const err = new Error("Token unregistered");
            err.code = "messaging/registration-token-not-registered";
            throw err;
          }
          return "msg-id";
        },
        async sendEachForMulticast(payload) {
          sentMulticastMessages.push(cloneValue(payload));
          const responses = (payload.tokens || []).map((tok) => {
            if (invalidTokensForTest.has(tok)) {
              return {
                success: false,
                error: { code: "messaging/registration-token-not-registered", message: "Not registered" },
              };
            }
            return { success: true, messageId: `msg_${tok}` };
          });
          return {
            successCount: responses.filter((r) => r.success).length,
            failureCount: responses.filter((r) => !r.success).length,
            responses,
          };
        },
      }),
    };
  }
  return originalLoad.call(this, request, parent, isMain);
};

const { registerAdmin, getPublicCatalog } = require("./index.js");
Module._load = originalLoad;

function resetStore() {
  docs.clear();
  customClaimsByUid.clear();
  disabledByUid.clear();
  sentSingleMessages.length = 0;
  sentMulticastMessages.length = 0;
  invalidTokensForTest.clear();
}

test("registerAdmin binds only region asia-south1 without Secret Manager secrets", () => {
  assert.deepEqual(registerAdmin._opts, { region: "asia-south1" });
});

test("registerAdmin rejects unauthenticated callers", async () => {
  resetStore();
  await assert.rejects(
    () => registerAdmin({ data: { registrationCode: "ADMIN-999", fullName: "Owner", phone: "9876543210" } }),
    (err) => err.code === "unauthenticated"
  );
});

test("registerAdmin rejects calls when appConfig/adminSettings is missing or adminRegistrationEnabled is false", async () => {
  resetStore();
  docs.set("settings/security", { verificationCode: "ABZ-CONSOLE-2026" });

  // Missing appConfig/adminSettings
  await assert.rejects(
    () =>
      registerAdmin({
        auth: { uid: "admin_disabled_1", token: { email: "admin@arunbazaar.in" } },
        data: {
          registrationCode: "ABZ-CONSOLE-2026",
          fullName: "Arun Admin",
          phone: "9876543210",
          email: "admin@arunbazaar.in",
        },
      }),
    (err) => err.code === "permission-denied"
  );
  assert.equal(docs.has("admins/admin_disabled_1"), false);
  assert.equal(customClaimsByUid.has("admin_disabled_1"), false);

  // Explicit false in appConfig/adminSettings
  docs.set("appConfig/adminSettings", {
    adminRegistrationEnabled: false,
  });
  await assert.rejects(
    () =>
      registerAdmin({
        auth: { uid: "admin_disabled_2", token: { email: "admin2@arunbazaar.in" } },
        data: {
          registrationCode: "ABZ-CONSOLE-2026",
          fullName: "Arun Admin",
          phone: "9876543210",
          email: "admin2@arunbazaar.in",
        },
      }),
    (err) => err.code === "permission-denied"
  );
  assert.equal(docs.has("admins/admin_disabled_2"), false);

  // Explicit false in appConfig/adminSettings STILL blocks even if appConfigPortal/adminSettings is true
  docs.set("appConfigPortal/adminSettings", {
    adminPortalEnabled: true,
  });
  docs.set("appConfig/adminSettings", {
    adminRegistrationEnabled: false,
  });
  await assert.rejects(
    () =>
      registerAdmin({
        auth: { uid: "admin_disabled_2b", token: { email: "admin2b@arunbazaar.in" } },
        data: {
          registrationCode: "ABZ-CONSOLE-2026",
          fullName: "Arun Admin",
          phone: "9876543210",
          email: "admin2b@arunbazaar.in",
        },
      }),
    (err) => err.code === "permission-denied"
  );
  assert.equal(docs.has("admins/admin_disabled_2b"), false);

  // Non-boolean truthy string must also be rejected
  docs.set("appConfig/adminSettings", {
    adminRegistrationEnabled: "true",
  });
  await assert.rejects(
    () =>
      registerAdmin({
        auth: { uid: "admin_disabled_3", token: { email: "admin3@arunbazaar.in" } },
        data: {
          registrationCode: "ABZ-CONSOLE-2026",
          fullName: "Arun Admin",
          phone: "9876543210",
          email: "admin3@arunbazaar.in",
        },
      }),
    (err) => err.code === "permission-denied"
  );
  assert.equal(docs.has("admins/admin_disabled_3"), false);
});

test("registerAdmin fails with failed-precondition when settings/security is missing", async () => {
  resetStore();
  docs.set("appConfig/adminSettings", {
    adminRegistrationEnabled: true,
  });
  await assert.rejects(
    () =>
      registerAdmin({
        auth: { uid: "admin1", token: { email: "admin@arunbazaar.in" } },
        data: {
          registrationCode: "ANY-CODE",
          fullName: "Arun Admin",
          phone: "9876543210",
          email: "admin@arunbazaar.in",
        },
      }),
    (err) => err.code === "failed-precondition"
  );
  assert.equal(docs.has("adminRegistrationAttempts/admin1"), false);
  assert.equal(customClaimsByUid.has("admin1"), false);
});

test("registerAdmin fails with failed-precondition when settings/security.verificationCode is blank", async () => {
  resetStore();
  docs.set("appConfig/adminSettings", {
    adminRegistrationEnabled: true,
  });
  docs.set("settings/security", { verificationCode: "   " });

  await assert.rejects(
    () =>
      registerAdmin({
        auth: { uid: "admin1", token: { email: "admin@arunbazaar.in" } },
        data: {
          registrationCode: "ANY-CODE",
          fullName: "Arun Admin",
          phone: "9876543210",
          email: "admin@arunbazaar.in",
        },
      }),
    (err) => err.code === "failed-precondition"
  );
  assert.equal(docs.has("admins/admin1"), false);
  assert.equal(customClaimsByUid.has("admin1"), false);
});

test("registerAdmin rejects incorrect code, records attempts, and locks out after 5 failures", async () => {
  resetStore();
  docs.set("appConfig/adminSettings", {
    adminRegistrationEnabled: true,
  });
  docs.set("settings/security", { verificationCode: "ABZ-CONSOLE-2026" });

  for (let i = 1; i <= 5; i++) {
    await assert.rejects(
      () =>
        registerAdmin({
          auth: { uid: "admin_brute", token: { email: "brute@arunbazaar.in" } },
          data: {
            registrationCode: `WRONG-${i}`,
            fullName: "Attempt User",
            phone: "9876543210",
            email: "brute@arunbazaar.in",
          },
        }),
      (err) => err.code === "permission-denied"
    );
  }

  const attempts = docs.get("adminRegistrationAttempts/admin_brute");
  assert.equal(attempts.count, 5);
  assert.ok(attempts.lockedUntilMs > Date.now());
  assert.equal(docs.has("admins/admin_brute"), false);
  assert.equal(customClaimsByUid.has("admin_brute"), false);

  // Even the correct code must be blocked while locked out
  await assert.rejects(
    () =>
      registerAdmin({
        auth: { uid: "admin_brute", token: { email: "brute@arunbazaar.in" } },
        data: {
          registrationCode: "ABZ-CONSOLE-2026",
          fullName: "Attempt User",
          phone: "9876543210",
          email: "brute@arunbazaar.in",
        },
      }),
    (err) => err.code === "resource-exhausted"
  );
  assert.equal(docs.has("admins/admin_brute"), false);
});

test("registerAdmin verifies against settings/security.verificationCode, sets ADMIN claim, and writes admins + users", async () => {
  resetStore();
  docs.set("appConfig/adminSettings", {
    adminRegistrationEnabled: true,
  });
  docs.set("settings/security", { verificationCode: "  ABZ-CONSOLE-2026  " });
  docs.set("adminRegistrationAttempts/admin_ok", { count: 2, windowStartMs: Date.now(), lockedUntilMs: 0 });

  const result = await registerAdmin({
    auth: { uid: "admin_ok", token: { email: "dekekama70@gmail.com" } },
    data: {
      registrationCode: "ABZ-CONSOLE-2026",
      fullName: "Deke Admin",
      phone: "+919876543210",
      email: "dekekama70@gmail.com",
    },
  });

  assert.deepEqual(result, { success: true, role: "ADMIN" });
  assert.deepEqual(customClaimsByUid.get("admin_ok"), { role: "ADMIN" });
  assert.equal(docs.has("adminRegistrationAttempts/admin_ok"), false);
  assert.deepEqual(docs.get("admins/admin_ok"), {
    uid: "admin_ok",
    email: "dekekama70@gmail.com",
    createdAt: "__SERVER_TIMESTAMP__",
  });
  assert.deepEqual(docs.get("users/admin_ok"), {
    uid: "admin_ok",
    fullName: "Deke Admin",
    email: "dekekama70@gmail.com",
    phone: "+919876543210",
    role: "ADMIN",
    accountStatus: "ACTIVE",
    createdAt: "__SERVER_TIMESTAMP__",
    updatedAt: "__SERVER_TIMESTAMP__",
  });
});

test("registerAdmin respects live Console updates to settings/security.verificationCode and appConfig/adminSettings independently of appConfigPortal", async () => {
  resetStore();
  docs.set("appConfig/adminSettings", {
    adminRegistrationEnabled: true,
  });
  docs.set("settings/security", { verificationCode: "OLD-CODE-111" });
  docs.set("settings/security", { verificationCode: "NEW-CODE-222" });

  await assert.rejects(
    () =>
      registerAdmin({
        auth: { uid: "admin2", token: { email: "admin2@arunbazaar.in" } },
        data: {
          registrationCode: "OLD-CODE-111",
          fullName: "Admin Two",
          phone: "9876543210",
          email: "admin2@arunbazaar.in",
        },
      }),
    (err) => err.code === "permission-denied"
  );

  // Toggling adminRegistrationEnabled off in Console immediately blocks even valid codes
  docs.set("appConfig/adminSettings", {
    adminRegistrationEnabled: false,
  });
  await assert.rejects(
    () =>
      registerAdmin({
        auth: { uid: "admin2", token: { email: "admin2@arunbazaar.in" } },
        data: {
          registrationCode: "NEW-CODE-222",
          fullName: "Admin Two",
          phone: "9876543210",
          email: "admin2@arunbazaar.in",
        },
      }),
    (err) => err.code === "permission-denied"
  );

  // Re-enabling appConfig/adminSettings.adminRegistrationEnabled immediately allows registration
  // even without touching appConfigPortal/adminSettings
  docs.set("appConfigPortal/adminSettings", {
    adminPortalEnabled: false,
  });
  docs.set("appConfig/adminSettings", {
    adminRegistrationEnabled: true,
  });
  const ok = await registerAdmin({
    auth: { uid: "admin2", token: { email: "admin2@arunbazaar.in" } },
    data: {
      registrationCode: "NEW-CODE-222",
      fullName: "Admin Two",
      phone: "9876543210",
      email: "admin2@arunbazaar.in",
    },
  });
  assert.deepEqual(ok, { success: true, role: "ADMIN" });
});

test("registerAdmin blocks existing non-ADMIN account from escalating to ADMIN", async () => {
  resetStore();
  docs.set("appConfig/adminSettings", { adminRegistrationEnabled: true });
  docs.set("settings/security", { verificationCode: "ABZ-CONSOLE-2026" });
  docs.set("users/cust1", { uid: "cust1", role: "CUSTOMER", accountStatus: "ACTIVE" });

  await assert.rejects(
    () =>
      registerAdmin({
        auth: { uid: "cust1", token: { email: "cust@arunbazaar.in" } },
        data: {
          registrationCode: "ABZ-CONSOLE-2026",
          fullName: "Customer User",
          phone: "9876543210",
          email: "cust@arunbazaar.in",
        },
      }),
    (err) => err.code === "already-exists"
  );
  assert.equal(customClaimsByUid.has("cust1"), false);
  assert.equal(docs.has("admins/cust1"), false);
});

test("registerShopOwner initializes logoUrl as empty string and approveShop backfills from owner photoUrl", async () => {
  resetStore();
  const { registerShopOwner, approveShop } = require("./index.js");

  const regRes = await registerShopOwner({
    auth: { uid: "shop_owner_1", token: { email: "owner1@arunbazaar.in" } },
    data: {
      ownerFullName: "Tashi Dorjee",
      shopName: "Itanagar Artisans",
      phone: "9876500001",
      email: "owner1@arunbazaar.in",
      shopAddress: "14 Ganga Market, Itanagar",
      category: "Handicrafts",
    },
  });
  assert.equal(regRes.success, true);
  assert.equal(docs.get("shops/shop_owner_1").logoUrl, "");

  // Simulate owner uploading profile photo before admin approval
  const ownerPhoto = "https://res.cloudinary.com/arun_bazaar/image/upload/v1/arun_bazaar/profiles/itanagar.jpg";
  docs.get("users/shop_owner_1").photoUrl = ownerPhoto;

  docs.set("admins/admin1", { uid: "admin1" });
  const approveRes = await approveShop({
    auth: { uid: "admin1", token: { role: "ADMIN" } },
    data: { shopDocId: "shop_owner_1" },
  });
  assert.equal(approveRes.success, true);
  assert.equal(docs.get("shops/shop_owner_1").logoUrl, ownerPhoto);
});

test("registerDeliveryPartner accepts valid Shop ID format without live verification, approveDeliveryPartner preserves/links metadata, and updateDeliveryPartnerShopId updates partner Shop ID", async () => {
  resetStore();
  const {
    verifyShopId,
    approveShop,
    registerDeliveryPartner,
    approveDeliveryPartner,
    updateDeliveryPartnerShopId,
  } = require("./index.js");

  // 1. Existing approved shop with legacy lowercase/whitespace shopId and NO shopDirectory doc yet
  docs.set("shops/legacy_doc_id", {
    shopId: "  abz-shop-10001  ",
    ownerId: "owner_legacy",
    shopName: "Arun Fresh Mart",
    category: "Groceries",
    verificationStatus: "VERIFIED",
    shopStatus: "ACTIVE",
  });

  // 2. Pending shop with pre-populated ID
  docs.set("shops/pending_owner", {
    shopId: "ABZ-SHOP-10002",
    ownerId: "pending_owner",
    shopName: "Pending Store",
    category: "Fashion",
    verificationStatus: "PENDING_APPROVAL",
    shopStatus: "ACTIVE",
  });

  // 3. Suspended shop
  docs.set("shops/suspended_owner", {
    shopId: "ABZ-SHOP-10003",
    ownerId: "suspended_owner",
    shopName: "Suspended Bazaar",
    category: "Electronics",
    verificationStatus: "VERIFIED",
    shopStatus: "SUSPENDED",
  });

  // Registration rejects empty or malformed Shop ID
  await assert.rejects(
    () =>
      registerDeliveryPartner({
        auth: { uid: "dp_bad", token: { email: "bad@arunbazaar.in" } },
        data: {
          fullName: "Bad Shop",
          phone: "9876543210",
          address: "12 MG Road, Itanagar",
          vehicleType: "Bike",
          shopId: "NOT-A-SHOP",
        },
      }),
    (err) => err.code === "invalid-argument"
  );

  // Registration succeeds with ANY valid-format Shop ID text without checking Firestore / verifyShopId
  const regUnchecked = await registerDeliveryPartner({
    auth: { uid: "dp_1", token: { email: "dp@arunbazaar.in" } },
    data: {
      fullName: "Ravi Kumar",
      phone: "9876543210",
      email: "dp@arunbazaar.in",
      address: "12 MG Road, Itanagar",
      vehicleType: "Bike",
      shopId: "  abz-shop-55555 ",
    },
  });
  assert.equal(regUnchecked.success, true);
  assert.equal(regUnchecked.verificationStatus, "PENDING_APPROVAL");
  assert.equal(regUnchecked.linkedShopId, "ABZ-SHOP-55555");
  assert.equal(docs.get("deliveryPartners/dp_1").linkedShopId, "ABZ-SHOP-55555");
  assert.equal(docs.get("deliveryPartners/dp_1").linkedShopDocId, "");
  assert.equal(docs.get("deliveryPartners/dp_1").verificationStatus, "PENDING_APPROVAL");

  // Admin edits partner's Shop ID to ABZ-SHOP-10001 and verified active shop metadata syncs
  docs.set("admins/admin1", { uid: "admin1" });
  const editRes = await updateDeliveryPartnerShopId({
    auth: { uid: "admin1", token: { role: "ADMIN" } },
    data: { partnerId: "dp_1", shopId: "abz-shop-10001" },
  });
  assert.equal(editRes.success, true);
  assert.equal(editRes.linkedShopId, "ABZ-SHOP-10001");
  assert.equal(editRes.linkedShopDocId, "legacy_doc_id");
  assert.equal(editRes.linkedShopName, "Arun Fresh Mart");
  assert.equal(docs.get("deliveryPartners/dp_1").shopOwnerId, "owner_legacy");

  // Approving partner preserves ABZ-SHOP-10001 and marks VERIFIED
  const approvePartnerRes = await approveDeliveryPartner({
    auth: { uid: "admin1", token: { role: "ADMIN" } },
    data: { partnerId: "dp_1" },
  });
  assert.equal(approvePartnerRes.success, true);
  assert.equal(approvePartnerRes.verificationStatus, "VERIFIED");
  assert.equal(approvePartnerRes.linkedShopId, "ABZ-SHOP-10001");
  assert.equal(docs.get("deliveryPartners/dp_1").linkedShopId, "ABZ-SHOP-10001");

  // Re-approving an existing approved shop preserves ABZ-SHOP-10001 and does NOT generate a new Shop ID
  const reapprove = await approveShop({
    auth: { uid: "admin1", token: { role: "ADMIN" } },
    data: { shopDocId: "legacy_doc_id" },
  });
  assert.equal(reapprove.shopId, "ABZ-SHOP-10001");

  // Approving a brand new shop picks ABZ-SHOP-10004 (past max existing 10003, no collision!)
  docs.set("shops/new_owner", {
    shopId: "",
    ownerId: "new_owner",
    shopName: "Ziro Organics",
    category: "Groceries",
    verificationStatus: "PENDING_APPROVAL",
    shopStatus: "ACTIVE",
  });
  const newApprove = await approveShop({
    auth: { uid: "admin1", token: { role: "ADMIN" } },
    data: { shopDocId: "new_owner" },
  });
  assert.equal(newApprove.shopId, "ABZ-SHOP-10004");

  // Existing verifyShopId callable still accurately distinguishes verified vs unapproved/suspended/missing shops
  const ok = await verifyShopId({ data: { shopId: " abz-shop-10001 " } });
  assert.equal(ok.valid, true);
  assert.equal(ok.shopId, "ABZ-SHOP-10001");

  const pendingRes = await verifyShopId({ data: { shopId: "ABZ-SHOP-10002" } });
  assert.equal(pendingRes.valid, false);
  assert.equal(pendingRes.reason, "UNAPPROVED");

  const suspendedRes = await verifyShopId({ data: { shopId: "ABZ-SHOP-10003" } });
  assert.equal(suspendedRes.valid, false);
  assert.equal(suspendedRes.reason, "SUSPENDED");

  const missingRes = await verifyShopId({ data: { shopId: "ABZ-SHOP-99999" } });
  assert.equal(missingRes.valid, false);
  assert.equal(missingRes.reason, "NOT_FOUND");
});

test("onOrderCreated notifies Admin and relevant Shop Owner with custom chime, deduplicates retries, and ignores incomplete orders", async () => {
  resetStore();
  const { onOrderCreated } = require("./index.js");

  docs.set("products/prod_1", { productId: "prod_1", stock: 5 });
  docs.set("shops/shop_doc_1", {
    shopId: "ABZ-SHOP-10001",
    ownerId: "owner_1",
    shopName: "Arun Fresh Mart",
    verificationStatus: "VERIFIED",
    shopStatus: "ACTIVE",
  });
  docs.set("users/owner_1", {
    uid: "owner_1",
    role: "SHOP_OWNER",
    accountStatus: "ACTIVE",
    fcmToken: "tok_owner_a",
    fcmTokens: ["tok_owner_a", "tok_owner_b"],
  });
  docs.set("admins/admin_1", { uid: "admin_1" });
  docs.set("users/admin_1", {
    uid: "admin_1",
    role: "ADMIN",
    accountStatus: "ACTIVE",
    fcmTokens: ["tok_admin_1"],
  });
  docs.set("admins/admin_suspended", { uid: "admin_suspended" });
  docs.set("users/admin_suspended", {
    uid: "admin_suspended",
    role: "ADMIN",
    accountStatus: "SUSPENDED",
    fcmToken: "tok_suspended",
  });

  const validOrder = {
    orderId: "ord_1001",
    customerId: "cust_1",
    customerName: "Riya",
    shopDocId: "shop_doc_1",
    shopId: "ABZ-SHOP-10001",
    shopOwnerId: "owner_1",
    shopName: "Arun Fresh Mart",
    items: [{ productId: "prod_1", qty: 2 }],
    totalAmount: 450,
    orderStatus: "PLACED",
  };

  await onOrderCreated({
    id: "evt_order_create_1",
    params: { orderId: "ord_1001" },
    data: { data: () => validOrder },
  });

  assert.equal(docs.get("products/prod_1").stock, 3);

  const notifs = [];
  for (const [path, val] of docs.entries()) {
    if (path.startsWith("notifications/")) notifs.push(val);
  }
  assert.equal(notifs.length, 2);
  const recipientIds = new Set(notifs.map((n) => n.userId));
  assert.deepEqual(recipientIds, new Set(["owner_1", "admin_1"]));
  for (const n of notifs) {
    assert.equal(n.title, "New Order Received!");
    assert.equal(n.message, "A customer has placed a new order. Please check your orders.");
    assert.equal(n.type, "ORDER_CREATED");
    assert.equal(n.orderId, "ord_1001");
    assert.equal(n.shopId, "ABZ-SHOP-10001");
  }

  assert.equal(sentMulticastMessages.length, 2);
  for (const m of sentMulticastMessages) {
    assert.equal(m.notification.title, "New Order Received!");
    assert.equal(m.notification.body, "A customer has placed a new order. Please check your orders.");
    assert.equal(m.android.priority, "high");
    assert.equal(m.android.notification.channelId, "arun_bazaar_order_alerts_v1");
    assert.equal(m.android.notification.sound, "arun_bazaar_chime");
    assert.equal(m.data.orderId, "ord_1001");
    assert.equal(m.data.shopId, "ABZ-SHOP-10001");
  }
  const ownerMulticast = sentMulticastMessages.find((m) => m.tokens.includes("tok_owner_b"));
  assert.deepEqual(ownerMulticast.tokens, ["tok_owner_a", "tok_owner_b"]);

  // Duplicate trigger retry must NOT duplicate notifications or FCM pushes
  await onOrderCreated({
    id: "evt_order_create_1",
    params: { orderId: "ord_1001" },
    data: { data: () => validOrder },
  });
  assert.equal(sentMulticastMessages.length, 2);

  // Failed / incomplete / cancelled order must NOT decrement stock or notify
  sentMulticastMessages.length = 0;
  await onOrderCreated({
    id: "evt_order_bad",
    params: { orderId: "ord_failed" },
    data: {
      data: () => ({
        orderId: "ord_failed",
        shopDocId: "shop_doc_1",
        shopId: "ABZ-SHOP-10001",
        shopOwnerId: "owner_1",
        items: [],
        totalAmount: 0,
        orderStatus: "CANCELLED",
      }),
    },
  });
  assert.equal(sentMulticastMessages.length, 0);
  assert.equal(docs.get("products/prod_1").stock, 3);
});

test("onOrderUpdated notifies ONLY verified active shop-linked assigned delivery partner, skips later status edits, and prunes dead FCM tokens", async () => {
  resetStore();
  const { onOrderUpdated } = require("./index.js");

  docs.set("users/cust_1", { uid: "cust_1", role: "CUSTOMER", accountStatus: "ACTIVE", fcmTokens: ["tok_cust"] });
  docs.set("users/owner_1", { uid: "owner_1", role: "SHOP_OWNER", accountStatus: "ACTIVE", fcmTokens: ["tok_owner"] });
  docs.set("users/dp_1", {
    uid: "dp_1",
    role: "DELIVERY_PARTNER",
    accountStatus: "ACTIVE",
    fcmToken: "dp_dead_tok",
    fcmTokens: ["dp_dead_tok", "dp_live_tok"],
  });
  docs.set("deliveryPartners/dp_1", {
    partnerId: "dp_1",
    verificationStatus: "VERIFIED",
    accountStatus: "ACTIVE",
    linkedShopId: "ABZ-SHOP-10001",
  });
  docs.set("users/dp_other_shop", {
    uid: "dp_other_shop",
    role: "DELIVERY_PARTNER",
    accountStatus: "ACTIVE",
    fcmTokens: ["tok_other_dp"],
  });
  docs.set("deliveryPartners/dp_other_shop", {
    partnerId: "dp_other_shop",
    verificationStatus: "VERIFIED",
    accountStatus: "ACTIVE",
    linkedShopId: "ABZ-SHOP-99999",
  });
  invalidTokensForTest.add("dp_dead_tok");

  const baseOrder = {
    orderId: "ord_2001",
    customerId: "cust_1",
    shopOwnerId: "owner_1",
    shopId: "ABZ-SHOP-10001",
    shopName: "Arun Fresh Mart",
    deliveryPartnerId: "",
    orderStatus: "PLACED",
  };

  // Assign dp_1 while orderStatus also transitions PLACED -> CONFIRMED
  await onOrderUpdated({
    id: "evt_assign_1",
    params: { orderId: "ord_2001" },
    data: {
      before: { data: () => baseOrder },
      after: { data: () => ({ ...baseOrder, orderStatus: "CONFIRMED", deliveryPartnerId: "dp_1" }) },
    },
  });

  const partnerPush = sentMulticastMessages.filter((m) => m.data.type === "DELIVERY_ASSIGNED");
  assert.equal(partnerPush.length, 1);
  assert.deepEqual(partnerPush[0].tokens, ["dp_dead_tok", "dp_live_tok"]);
  assert.equal(partnerPush[0].notification.title, "New Delivery Assigned!");
  assert.equal(
    partnerPush[0].notification.body,
    "A new customer order has been assigned to you. Open Arun Bazaar to view delivery details."
  );
  assert.equal(partnerPush[0].android.notification.channelId, "arun_bazaar_order_alerts_v1");
  assert.equal(partnerPush[0].android.notification.sound, "arun_bazaar_chime");

  // Dead token pruned cleanly while live token preserved
  const updatedDpUser = docs.get("users/dp_1");
  assert.deepEqual(updatedDpUser.fcmTokens, ["dp_live_tok"]);
  assert.equal(updatedDpUser.fcmToken, "");

  // No other delivery partner got a notification
  assert.equal(sentMulticastMessages.some((m) => m.tokens.includes("tok_other_dp")), false);

  // Subsequent status update without changing partner must NOT re-send assignment notification
  await onOrderUpdated({
    id: "evt_pack_2",
    params: { orderId: "ord_2001" },
    data: {
      before: { data: () => ({ ...baseOrder, orderStatus: "CONFIRMED", deliveryPartnerId: "dp_1" }) },
      after: { data: () => ({ ...baseOrder, orderStatus: "PACKED", deliveryPartnerId: "dp_1" }) },
    },
  });
  assert.equal(sentMulticastMessages.filter((m) => m.data.type === "DELIVERY_ASSIGNED").length, 1);

  // Cross-shop partner assignment must NOT notify mismatched partner
  await onOrderUpdated({
    id: "evt_cross_shop_3",
    params: { orderId: "ord_2001" },
    data: {
      before: { data: () => ({ ...baseOrder, orderStatus: "CONFIRMED", deliveryPartnerId: "dp_1" }) },
      after: { data: () => ({ ...baseOrder, orderStatus: "CONFIRMED", deliveryPartnerId: "dp_other_shop" }) },
    },
  });
  assert.equal(sentMulticastMessages.filter((m) => m.data.type === "DELIVERY_ASSIGNED").length, 1);
});

test("getPublicCatalog returns only verified active shops, active categories, and approved active products with Cloudinary URLs and zero PII", async () => {
  resetStore();

  docs.set("shops/dk_owner", {
    shopId: "ABZ-SHOP-10001",
    ownerId: "dk_owner",
    shopName: "Dk Shop",
    shopAddress: "Main Market",
    phone: "9999988888",
    category: "Grocery",
    logoUrl: "https://res.cloudinary.com/arun_bazaar/image/upload/v1/arun_bazaar/profiles/dk.jpg",
    verificationStatus: "VERIFIED",
    shopStatus: "ACTIVE",
    createdAt: { seconds: 100, nanoseconds: 0 },
  });
  docs.set("shops/pending_owner", {
    shopId: "",
    ownerId: "pending_owner",
    shopName: "Pending Shop",
    verificationStatus: "PENDING_APPROVAL",
    shopStatus: "ACTIVE",
  });
  docs.set("categories/cat_groc", {
    categoryId: "cat_groc",
    categoryName: "Grocery",
    categoryStatus: "ACTIVE",
  });
  docs.set("categories/cat_hidden", {
    categoryId: "cat_hidden",
    categoryName: "Disabled Cat",
    categoryStatus: "DISABLED",
  });
  docs.set("products/prod_ok", {
    productId: "prod_ok",
    shopDocId: "dk_owner",
    shopId: "ABZ-SHOP-10001",
    shopName: "Dk Shop",
    shopVerified: true,
    shopActive: true,
    ownerId: "dk_owner",
    productName: "Organic Rice",
    description: "Hill rice 5kg",
    category: "Grocery",
    categoryId: "cat_groc",
    categoryName: "Grocery",
    price: 350,
    discount: 10,
    stock: 15,
    imageUrls: [
      "https://res.cloudinary.com/arun_bazaar/image/upload/v1700/arun_bazaar/products/rice1.jpg",
      "https://res.cloudinary.com/arun_bazaar/image/upload/v1700/arun_bazaar/products/rice2.jpg",
    ],
    moderationStatus: "APPROVED",
    productStatus: "ACTIVE",
    createdAt: { seconds: 200, nanoseconds: 0 },
  });
  docs.set("products/prod_pending", {
    productId: "prod_pending",
    shopDocId: "dk_owner",
    shopId: "ABZ-SHOP-10001",
    shopVerified: true,
    shopActive: true,
    productName: "Pending Item",
    moderationStatus: "PENDING",
    productStatus: "ACTIVE",
    imageUrls: ["https://res.cloudinary.com/arun_bazaar/image/upload/v1700/arun_bazaar/products/p.jpg"],
  });
  docs.set("users/secret_user", { uid: "secret_user", email: "private@example.com", phone: "1111111111" });
  docs.set("orders/secret_order", { orderId: "secret_order", totalAmount: 999 });

  let statusCode = 0;
  let jsonBody = null;
  const headers = {};
  const res = {
    set(k, v) { headers[k] = v; },
    status(code) { statusCode = code; return this; },
    json(body) { jsonBody = body; return this; },
    end() { return this; },
  };

  await getPublicCatalog({ method: "GET" }, res);
  assert.equal(statusCode, 200);
  assert.equal(jsonBody.ok, true);
  assert.equal(jsonBody.shops.length, 1);
  assert.equal(jsonBody.shops[0].shopId, "ABZ-SHOP-10001");
  assert.equal(jsonBody.shops[0].shopName, "Dk Shop");
  assert.equal("phone" in jsonBody.shops[0], false);
  assert.equal(jsonBody.categories.length, 1);
  assert.equal(jsonBody.categories[0].categoryName, "Grocery");
  assert.equal(jsonBody.products.length, 1);
  assert.equal(jsonBody.products[0].productId, "prod_ok");
  assert.equal(jsonBody.products[0].imageUrls.length, 2);
  assert.deepEqual(jsonBody.products[0].imagePublicIds, [
    "arun_bazaar/products/rice1",
    "arun_bazaar/products/rice2",
  ]);

  let postStatus = 0;
  await getPublicCatalog({ method: "POST" }, {
    status(c) { postStatus = c; return this; },
    json() {},
  });
  assert.equal(postStatus, 405);
});



