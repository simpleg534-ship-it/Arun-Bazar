const crypto = require("node:crypto");

function timingSafeEqualString(a, b) {
  const bufA = Buffer.from(String(a || ""), "utf8");
  const bufB = Buffer.from(String(b || ""), "utf8");
  if (bufA.length !== bufB.length) {
    crypto.timingSafeEqual(bufA, bufA);
    return false;
  }
  return crypto.timingSafeEqual(bufA, bufB);
}

function roundCurrency(amount) {
  return Math.round((Number(amount) + Number.EPSILON) * 100) / 100;
}

function computeDiscountedUnitPrice(price, discount = 0) {
  const safePrice = Number(price);
  const safeDiscount = Number(discount) || 0;
  if (!Number.isFinite(safePrice) || safePrice <= 0) return 0;
  if (safeDiscount > 0 && safeDiscount < 100) {
    return roundCurrency(safePrice * (1.0 - safeDiscount / 100.0));
  }
  return roundCurrency(safePrice);
}

function verifyRazorpaySignature({ orderId, paymentId, signature, keySecret }) {
  if (!orderId || !paymentId || !signature || !keySecret) {
    return false;
  }
  const cleanOrderId = String(orderId).trim();
  const cleanPaymentId = String(paymentId).trim();
  const cleanSignature = String(signature).trim();
  const expected = crypto
    .createHmac("sha256", String(keySecret))
    .update(`${cleanOrderId}|${cleanPaymentId}`)
    .digest("hex");
  return timingSafeEqualString(expected, cleanSignature);
}

function sanitizeIdPart(raw) {
  return String(raw || "")
    .trim()
    .replace(/[^a-zA-Z0-9_-]/g, "_")
    .slice(0, 64);
}

async function validateAndGroupCheckoutItems({ db, cartItems, HttpsErrorCtor }) {
  const makeError = (code, msg) =>
    HttpsErrorCtor ? new HttpsErrorCtor(code, msg) : new Error(`${code}: ${msg}`);

  if (!Array.isArray(cartItems) || cartItems.length === 0 || cartItems.length > 50) {
    throw makeError("invalid-argument", "Between 1 and 50 cart items are required.");
  }

  const requestedQtyByProduct = new Map();
  for (const entry of cartItems) {
    const productId = typeof entry?.productId === "string" ? entry.productId.trim() : "";
    const qty = Number(entry?.qty ?? entry?.quantity ?? 0);
    if (!productId || !/^[a-zA-Z0-9_-]{1,128}$/.test(productId)) {
      throw makeError("invalid-argument", "Invalid product ID in cart.");
    }
    if (!Number.isInteger(qty) || qty < 1 || qty > 99) {
      throw makeError("invalid-argument", "Product quantity must be between 1 and 99.");
    }
    requestedQtyByProduct.set(productId, (requestedQtyByProduct.get(productId) || 0) + qty);
  }

  const productIds = Array.from(requestedQtyByProduct.keys());
  const productSnaps = await Promise.all(
    productIds.map((pid) => db.collection("products").doc(pid).get())
  );

  const shopCache = new Map();
  const ordersByShop = new Map();

  for (let i = 0; i < productSnaps.length; i += 1) {
    const snap = productSnaps[i];
    const pid = productIds[i];
    const qty = requestedQtyByProduct.get(pid);

    if (!snap.exists) {
      throw makeError("not-found", `Product ${pid} was not found.`);
    }
    const p = snap.data() || {};
    if (
      String(p.productStatus || "").trim().toUpperCase() !== "ACTIVE" ||
      String(p.moderationStatus || "").trim().toUpperCase() !== "APPROVED" ||
      p.shopVerified !== true ||
      p.shopActive !== true
    ) {
      throw makeError("failed-precondition", `${p.productName || "A product"} is currently unavailable.`);
    }

    const availableStock = Number.isFinite(Number(p.stock)) ? Math.trunc(Number(p.stock)) : 0;
    if (availableStock < qty) {
      throw makeError(
        "failed-precondition",
        `${p.productName || "Product"} only has ${availableStock} unit(s) left in stock.`
      );
    }

    const shopDocId = String(p.shopDocId || p.ownerId || "").trim();
    if (!shopDocId) {
      throw makeError("failed-precondition", "Product shop metadata is missing.");
    }

    let shop = shopCache.get(shopDocId);
    if (!shop) {
      const shopSnap = await db.collection("shops").doc(shopDocId).get();
      if (!shopSnap.exists) {
        throw makeError("failed-precondition", "One or more shops are unavailable.");
      }
      shop = shopSnap.data() || {};
      if (
        String(shop.verificationStatus || "").trim().toUpperCase() !== "VERIFIED" ||
        String(shop.shopStatus || "").trim().toUpperCase() !== "ACTIVE"
      ) {
        throw makeError("failed-precondition", `${shop.shopName || "Shop"} is currently unavailable.`);
      }
      shopCache.set(shopDocId, shop);
    }

    const unitPrice = computeDiscountedUnitPrice(p.price, p.discount);
    if (unitPrice <= 0) {
      throw makeError("failed-precondition", `Invalid price for ${p.productName || pid}.`);
    }
    const lineTotal = roundCurrency(unitPrice * qty);

    const existingGroup = ordersByShop.get(shopDocId) || {
      shopDocId,
      shopId: String(shop.shopId || p.shopId || "").trim().toUpperCase(),
      shopOwnerId: String(shop.ownerId || p.ownerId || shopDocId).trim(),
      shopName: String(shop.shopName || p.shopName || "Arun Bazaar Shop").trim(),
      items: [],
      totalAmount: 0,
    };

    const imageUrl = Array.isArray(p.imageUrls) && typeof p.imageUrls[0] === "string"
      ? p.imageUrls[0].trim()
      : "";

    existingGroup.items.push({
      productId: pid,
      productName: String(p.productName || "").trim().slice(0, 120),
      price: unitPrice,
      qty,
      imageUrl,
    });
    existingGroup.totalAmount = roundCurrency(existingGroup.totalAmount + lineTotal);
    ordersByShop.set(shopDocId, existingGroup);
  }

  const shopOrderBlueprints = Array.from(ordersByShop.values());
  const orderAmount = roundCurrency(
    shopOrderBlueprints.reduce((acc, grp) => acc + grp.totalAmount, 0)
  );
  const amountPaise = Math.round(orderAmount * 100);

  if (orderAmount <= 0 || amountPaise <= 0) {
    throw makeError("invalid-argument", "Calculated order amount must be greater than zero.");
  }

  return {
    shopOrderBlueprints,
    orderAmount,
    amountPaise,
  };
}

async function createRazorpayOrderViaApi({
  keyId,
  keySecret,
  amountPaise,
  receipt,
  notes = {},
  fetchImpl = globalThis.fetch,
}) {
  const authHeader = `Basic ${Buffer.from(`${keyId}:${keySecret}`).toString("base64")}`;
  const response = await fetchImpl("https://api.razorpay.com/v1/orders", {
    method: "POST",
    headers: {
      Authorization: authHeader,
      "Content-Type": "application/json",
    },
    body: JSON.stringify({
      amount: Math.trunc(amountPaise),
      currency: "INR",
      receipt: String(receipt || "").slice(0, 40),
      payment_capture: 1,
      notes,
    }),
    signal: AbortSignal.timeout(15000),
  });

  const body = await response.json().catch(() => ({}));
  if (!response.ok || !body?.id) {
    const desc = body?.error?.description || `Razorpay order creation failed (${response.status}).`;
    throw new Error(desc);
  }
  return body;
}

async function fetchAndVerifyRazorpayPayment({
  keyId,
  keySecret,
  razorpayPaymentId,
  expectedOrderId,
  expectedAmountPaise,
  fetchImpl = globalThis.fetch,
}) {
  const authHeader = `Basic ${Buffer.from(`${keyId}:${keySecret}`).toString("base64")}`;
  const response = await fetchImpl(
    `https://api.razorpay.com/v1/payments/${encodeURIComponent(razorpayPaymentId)}`,
    {
      method: "GET",
      headers: { Authorization: authHeader },
      signal: AbortSignal.timeout(15000),
    }
  );
  const payment = await response.json().catch(() => ({}));
  if (!response.ok || !payment?.id) {
    return {
      verified: false,
      reason: payment?.error?.description || `Unable to fetch payment status (${response.status}).`,
    };
  }
  if (payment.order_id !== expectedOrderId) {
    return { verified: false, reason: "Payment order ID mismatch." };
  }
  if (Number(payment.amount) !== Math.trunc(expectedAmountPaise)) {
    return { verified: false, reason: "Paid amount does not match order amount." };
  }
  if (String(payment.currency || "").toUpperCase() !== "INR") {
    return { verified: false, reason: "Unsupported payment currency." };
  }

  let status = String(payment.status || "").toLowerCase();
  if (status === "authorized") {
    const captureResp = await fetchImpl(
      `https://api.razorpay.com/v1/payments/${encodeURIComponent(razorpayPaymentId)}/capture`,
      {
        method: "POST",
        headers: {
          Authorization: authHeader,
          "Content-Type": "application/json",
        },
        body: JSON.stringify({
          amount: Math.trunc(expectedAmountPaise),
          currency: "INR",
        }),
        signal: AbortSignal.timeout(15000),
      }
    );
    const capturedBody = await captureResp.json().catch(() => ({}));
    if (captureResp.ok && String(capturedBody?.status || "").toLowerCase() === "captured") {
      status = "captured";
    }
  }

  if (status !== "captured") {
    return {
      verified: false,
      paymentStatus: status.toUpperCase(),
      reason: `Payment is currently ${status || "unconfirmed"} and not captured yet.`,
    };
  }

  return {
    verified: true,
    paymentStatus: "PAID",
    paymentId: payment.id,
    method: payment.method || "razorpay",
  };
}

async function commitVerifiedOrdersTransaction({
  db,
  FieldValue,
  sessionRef,
  paymentMethod,
  paymentId,
  razorpayOrderId = "",
  expectedAmountPaise = null,
}) {
  return db.runTransaction(async (tx) => {
    const sessionSnap = await tx.get(sessionRef);
    if (!sessionSnap.exists) {
      throw new Error("Payment session not found.");
    }
    const session = sessionSnap.data() || {};

    if (
      String(session.paymentStatus || "").toUpperCase() === "PAID" &&
      Array.isArray(session.createdOrderIds) &&
      session.createdOrderIds.length > 0
    ) {
      return {
        alreadyConfirmed: true,
        orderIds: session.createdOrderIds,
        orderAmount: Number(session.orderAmount || 0),
        paymentId: session.paymentId || paymentId,
      };
    }

    if (
      expectedAmountPaise != null &&
      Math.trunc(Number(session.amountPaise || 0)) !== Math.trunc(expectedAmountPaise)
    ) {
      throw new Error("Verified payment amount does not match session amount.");
    }

    const blueprints = Array.isArray(session.shopOrderBlueprints) ? session.shopOrderBlueprints : [];
    if (blueprints.length === 0) {
      throw new Error("Order line items missing from payment session.");
    }

    const orderIds = [];
    const safeSessionPart = sanitizeIdPart(sessionRef.id).slice(0, 48);

    blueprints.forEach((bp, idx) => {
      const deterministicOrderId = `ord_${safeSessionPart}_${idx}`;
      const orderRef = db.collection("orders").doc(deterministicOrderId);
      const shopAmount = roundCurrency(bp.totalAmount);

      tx.set(orderRef, {
        orderId: deterministicOrderId,
        customerId: session.customerId,
        customerName: session.customerName || "Customer",
        customerPhone: session.customerPhone || "0000000000",
        shopDocId: bp.shopDocId,
        shopId: bp.shopId,
        shopOwnerId: bp.shopOwnerId,
        shopName: bp.shopName,
        deliveryPartnerId: "",
        items: bp.items || [],
        totalAmount: shopAmount,
        orderAmount: shopAmount,
        paymentMethod,
        paymentStatus: "PAID",
        paymentId: String(paymentId || "").trim().slice(0, 128),
        ...(razorpayOrderId ? { razorpayOrderId: String(razorpayOrderId).trim().slice(0, 128) } : {}),
        idempotencyKey: String(session.idempotencyKey || "").trim().slice(0, 128),
        deliveryAddress: session.deliveryAddress,
        orderStatus: "PLACED",
        paymentTimestamp: FieldValue.serverTimestamp(),
        createdAt: FieldValue.serverTimestamp(),
        updatedAt: FieldValue.serverTimestamp(),
      });
      orderIds.push(deterministicOrderId);
    });

    tx.update(sessionRef, {
      paymentStatus: "PAID",
      paymentId: String(paymentId || "").trim().slice(0, 128),
      gatewayVerified: true,
      createdOrderIds: orderIds,
      paymentTimestamp: FieldValue.serverTimestamp(),
      updatedAt: FieldValue.serverTimestamp(),
    });

    return {
      alreadyConfirmed: false,
      orderIds,
      orderAmount: Number(session.orderAmount || 0),
      paymentId: String(paymentId || "").trim(),
    };
  });
}

module.exports = {
  timingSafeEqualString,
  roundCurrency,
  computeDiscountedUnitPrice,
  verifyRazorpaySignature,
  sanitizeIdPart,
  validateAndGroupCheckoutItems,
  createRazorpayOrderViaApi,
  fetchAndVerifyRazorpayPayment,
  commitVerifiedOrdersTransaction,
};
