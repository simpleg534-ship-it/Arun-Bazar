const test = require("node:test");
const assert = require("node:assert/strict");
const crypto = require("node:crypto");
const Module = require("node:module");
const paymentService = require("../functions/paymentService");

test("computeDiscountedUnitPrice computes rounded discounted INR prices", () => {
  assert.equal(paymentService.computeDiscountedUnitPrice(1000, 0), 1000);
  assert.equal(paymentService.computeDiscountedUnitPrice(999, 10), 899.1);
  assert.equal(paymentService.computeDiscountedUnitPrice(249.5, 20), 199.6);
  assert.equal(paymentService.computeDiscountedUnitPrice(0, 10), 0);
});

test("verifyRazorpaySignature validates genuine HMAC-SHA256 signature and rejects tampering", () => {
  const orderId = "order_AbzTest001";
  const paymentId = "pay_AbzTest001";
  const secret = "rzp_test_secret_123456";
  const validSig = crypto
    .createHmac("sha256", secret)
    .update(`${orderId}|${paymentId}`)
    .digest("hex");

  assert.equal(
    paymentService.verifyRazorpaySignature({
      orderId,
      paymentId,
      signature: validSig,
      keySecret: secret,
    }),
    true
  );

  assert.equal(
    paymentService.verifyRazorpaySignature({
      orderId,
      paymentId,
      signature: "0".repeat(validSig.length),
      keySecret: secret,
    }),
    false
  );

  assert.equal(
    paymentService.verifyRazorpaySignature({
      orderId: "order_Tampered",
      paymentId,
      signature: validSig,
      keySecret: secret,
    }),
    false
  );
});

test("fetchAndVerifyRazorpayPayment rejects mismatched order or amount and authorizes+captures", async () => {
  const mismatchResp = await paymentService.fetchAndVerifyRazorpayPayment({
    keyId: "rzp_test_1",
    keySecret: "sec_1",
    razorpayPaymentId: "pay_1",
    expectedOrderId: "order_expected",
    expectedAmountPaise: 50000,
    fetchImpl: async () => ({
      ok: true,
      status: 200,
      async json() {
        return {
          id: "pay_1",
          order_id: "order_other",
          amount: 50000,
          currency: "INR",
          status: "captured",
        };
      },
    }),
  });
  assert.equal(mismatchResp.verified, false);

  const authorizedCalls = [];
  const captureSuccess = await paymentService.fetchAndVerifyRazorpayPayment({
    keyId: "rzp_test_1",
    keySecret: "sec_1",
    razorpayPaymentId: "pay_2",
    expectedOrderId: "order_expected",
    expectedAmountPaise: 50000,
    fetchImpl: async (url, opts) => {
      authorizedCalls.push({ url, method: opts.method });
      if (url.endsWith("/capture")) {
        return {
          ok: true,
          status: 200,
          async json() {
            return { id: "pay_2", status: "captured" };
          },
        };
      }
      return {
        ok: true,
        status: 200,
        async json() {
          return {
            id: "pay_2",
            order_id: "order_expected",
            amount: 50000,
            currency: "INR",
            status: "authorized",
            method: "upi",
          };
        },
      };
    },
  });
  assert.equal(captureSuccess.verified, true);
  assert.equal(captureSuccess.paymentStatus, "PAID");
  assert.equal(authorizedCalls.length, 2);
});

test("functions/index.js payment flow: Razorpay, Razorpay-powered UPI, cancellation/tamper rejection, and COD delivery PAID update", async () => {
  const docs = new Map();

  function cloneValue(val) {
    if (val === undefined) return undefined;
    if (val === null || typeof val !== "object") return val;
    if (Array.isArray(val)) return val.map(cloneValue);
    const out = {};
    for (const [k, v] of Object.entries(val)) out[k] = cloneValue(v);
    return out;
  }

  function applyWrite(path, data, merge = false) {
    const incoming = cloneValue(data);
    if (!merge || !docs.has(path)) {
      const clean = {};
      for (const [k, v] of Object.entries(incoming)) {
        if (v !== "__DELETE__") clean[k] = v;
      }
      docs.set(path, clean);
      return;
    }
    const existing = cloneValue(docs.get(path));
    for (const [k, v] of Object.entries(incoming)) {
      if (v === "__DELETE__") delete existing[k];
      else existing[k] = v;
    }
    docs.set(path, existing);
  }

  function makeDocRef(collectionName, docId) {
    const id = docId;
    const path = `${collectionName}/${id}`;
    return {
      id,
      path,
      async get() {
        const d = docs.get(path);
        return {
          id,
          ref: makeDocRef(collectionName, id),
          exists: d !== undefined,
          data: () => (d !== undefined ? cloneValue(d) : undefined),
        };
      },
      async set(data, options = {}) {
        applyWrite(path, data, Boolean(options && options.merge));
      },
      async update(data) {
        if (!docs.has(path)) throw new Error(`Missing doc ${path}`);
        applyWrite(path, data, true);
      },
    };
  }

  const dbMock = {
    collection(name) {
      return {
        doc(id) {
          return makeDocRef(name, id || `auto_${docs.size + 1}`);
        },
        where(field, op, val) {
          return {
            async get() {
              const prefix = `${name}/`;
              const matched = [];
              for (const [path, data] of docs.entries()) {
                if (path.startsWith(prefix) && op === "==" && data[field] === val) {
                  const id = path.slice(prefix.length);
                  matched.push({
                    id,
                    ref: makeDocRef(name, id),
                    exists: true,
                    data: () => cloneValue(data),
                  });
                }
              }
              return { empty: matched.length === 0, docs: matched };
            },
          };
        },
      };
    },
    batch() {
      const ops = [];
      return {
        set(ref, data, opts) { ops.push(() => applyWrite(ref.path, data, Boolean(opts && opts.merge))); },
        update(ref, data) { ops.push(() => applyWrite(ref.path, data, true)); },
        async commit() { ops.forEach((fn) => fn()); },
      };
    },
    async runTransaction(fn) {
      const writes = [];
      const tx = {
        async get(ref) { return ref.get(); },
        set(ref, data, opts) { writes.push(() => applyWrite(ref.path, data, Boolean(opts && opts.merge))); },
        update(ref, data) { writes.push(() => applyWrite(ref.path, data, true)); },
      };
      const res = await fn(tx);
      writes.forEach((fnWrite) => fnWrite());
      return res;
    },
  };

  class FakeHttpsError extends Error {
    constructor(code, message) {
      super(message);
      this.code = code;
    }
  }

  const originalLoad = Module._load;
  const originalFetch = globalThis.fetch;
  process.env.RAZORPAY_KEY_ID = "rzp_test_key_123";
  process.env.RAZORPAY_KEY_SECRET = "rzp_test_secret_abc";

  let orderCounter = 0;
  const paymentById = new Map();

  globalThis.fetch = async (url, options) => {
    if (url === "https://api.razorpay.com/v1/orders") {
      orderCounter += 1;
      const body = JSON.parse(options.body || "{}");
      const orderId = `order_rzp_mock_${orderCounter}`;
      const payId = `pay_rzp_mock_${orderCounter}`;
      paymentById.set(payId, {
        id: payId,
        order_id: orderId,
        amount: body.amount,
        currency: "INR",
        status: "captured",
        method: body?.notes?.paymentMethod === "UPI" ? "upi" : "card",
      });
      return {
        ok: true,
        status: 200,
        async json() {
          return { id: orderId, amount: body.amount, currency: "INR" };
        },
      };
    }
    if (url.startsWith("https://api.razorpay.com/v1/payments/")) {
      const payId = decodeURIComponent(url.split("/").pop());
      const matched = paymentById.get(payId);
      if (!matched) {
        return {
          ok: false,
          status: 404,
          async json() {
            return { error: { description: "Payment not found" } };
          },
        };
      }
      return {
        ok: true,
        status: 200,
        async json() {
          return matched;
        },
      };
    }
    throw new Error(`Unexpected fetch URL: ${url} (${options?.method})`);
  };

  Module._load = function (request, parent, isMain) {
    if (request === "firebase-admin/app") return { initializeApp: () => ({}) };
    if (request === "firebase-admin/auth") return { getAuth: () => ({}) };
    if (request === "firebase-admin/messaging") {
      return { getMessaging: () => ({ send: async () => "m1", sendEachForMulticast: async () => ({ failureCount: 0, responses: [] }) }) };
    }
    if (request === "firebase-admin/firestore") {
      return {
        getFirestore: () => dbMock,
        FieldValue: {
          serverTimestamp: () => "SERVER_TS",
          delete: () => "__DELETE__",
          arrayUnion: (...items) => ({ __op: "arrayUnion", items }),
          arrayRemove: (...items) => ({ __op: "arrayRemove", items }),
        },
      };
    }
    if (request === "firebase-functions/v2/https") {
      return {
        HttpsError: FakeHttpsError,
        onCall: (opts, handler) => Object.assign((req) => handler(req), { __handler: handler, _opts: opts }),
        onRequest: (opts, handler) => Object.assign((req, res) => handler(req, res), { __handler: handler, _opts: opts }),
      };
    }
    if (request === "firebase-functions/v2/firestore") {
      return {
        onDocumentCreated: (_opts, handler) => Object.assign((ev) => handler(ev), { __handler: handler }),
        onDocumentUpdated: (_opts, handler) => Object.assign((ev) => handler(ev), { __handler: handler }),
      };
    }
    if (request === "firebase-functions/params") {
      return {
        defineSecret: (name) => ({
          name,
          value: () => process.env[name] || "",
        }),
      };
    }
    return originalLoad.call(this, request, parent, isMain);
  };

  delete require.cache[require.resolve("../functions/index.js")];
  const fnModule = require("../functions/index.js");

  try {
    // 0) Verify payment functions bind asia-south1 and Secret Manager secrets, with zero duplicate UPI endpoints
    assert.equal(fnModule.createRazorpayOrder._opts.region, "asia-south1");
    assert.equal(fnModule.verifyRazorpayPayment._opts.region, "asia-south1");
    assert.equal(fnModule.initiateUpiPayment, undefined);
    assert.equal(fnModule.verifyUpiPayment, undefined);
    assert.equal(fnModule.upiPaymentWebhook, undefined);

    // Seed customer, shop, and product (price 100 with 10% discount => 90 each; qty 2 => 180 INR / 18000 paise)
    docs.set("users/cust_1", {
      uid: "cust_1",
      fullName: "Asha Devi",
      phone: "9876543210",
      email: "asha@arunbazaar.in",
      role: "CUSTOMER",
      accountStatus: "ACTIVE",
    });
    docs.set("shops/shop_doc_1", {
      shopId: "ABZ-SHOP-10001",
      ownerId: "shop_doc_1",
      shopName: "Itanagar Fresh",
      verificationStatus: "VERIFIED",
      shopStatus: "ACTIVE",
    });
    docs.set("products/prod_1", {
      productId: "prod_1",
      productName: "Organic Honey",
      price: 100,
      discount: 10,
      stock: 10,
      productStatus: "ACTIVE",
      moderationStatus: "APPROVED",
      shopVerified: true,
      shopActive: true,
      shopDocId: "shop_doc_1",
      shopId: "ABZ-SHOP-10001",
      ownerId: "shop_doc_1",
      shopName: "Itanagar Fresh",
      imageUrls: ["https://cdn.example.com/honey.jpg"],
    });

    // 1) Create Razorpay order ignores tampered client prices and computes authoritative 180 INR
    const rzpSession = await fnModule.createRazorpayOrder({
      auth: { uid: "cust_1", token: { email: "asha@arunbazaar.in" } },
      data: {
        items: [{ productId: "prod_1", qty: 2, price: 1 }],
        deliveryAddress: "Sector D, Itanagar 791111",
        idempotencyKey: "idem_rzp_1001",
        paymentMethod: "RAZORPAY",
      },
    });
    assert.equal(rzpSession.paymentMethod, "RAZORPAY");
    assert.equal(rzpSession.razorpayOrderId, "order_rzp_mock_1");
    assert.equal(rzpSession.orderAmount, 180);
    assert.equal(rzpSession.amountPaise, 18000);
    assert.equal(rzpSession.keyId, "rzp_test_key_123");

    // 2) Tampered Razorpay signature is rejected and does NOT create any order
    await assert.rejects(
      () => fnModule.verifyRazorpayPayment({
        auth: { uid: "cust_1" },
        data: {
          sessionId: rzpSession.sessionId,
          razorpayOrderId: "order_rzp_mock_1",
          razorpayPaymentId: "pay_rzp_mock_1",
          razorpaySignature: "invalid_signature",
        },
      }),
      /signature verification failed/i
    );
    assert.equal(docs.has(`orders/ord_${rzpSession.sessionId}_0`), false);

    // 3) Valid Razorpay signature verifies and creates PAID order idempotently
    const validSignature = crypto
      .createHmac("sha256", process.env.RAZORPAY_KEY_SECRET)
      .update("order_rzp_mock_1|pay_rzp_mock_1")
      .digest("hex");

    const verifiedFirst = await fnModule.verifyRazorpayPayment({
      auth: { uid: "cust_1" },
      data: {
        sessionId: rzpSession.sessionId,
        razorpayOrderId: "order_rzp_mock_1",
        razorpayPaymentId: "pay_rzp_mock_1",
        razorpaySignature: validSignature,
      },
    });
    assert.equal(verifiedFirst.verified, true);
    assert.equal(verifiedFirst.paymentMethod, "RAZORPAY");
    assert.equal(verifiedFirst.paymentStatus, "PAID");
    assert.equal(verifiedFirst.orderIds.length, 1);

    const createdOrder = docs.get(`orders/${verifiedFirst.orderIds[0]}`);
    assert.equal(createdOrder.paymentMethod, "RAZORPAY");
    assert.equal(createdOrder.paymentStatus, "PAID");
    assert.equal(createdOrder.paymentId, "pay_rzp_mock_1");
    assert.equal(createdOrder.razorpayOrderId, "order_rzp_mock_1");
    assert.equal(createdOrder.orderAmount, 180);

    // Repeating verification call returns idempotently without creating duplicate orders
    const verifiedAgain = await fnModule.verifyRazorpayPayment({
      auth: { uid: "cust_1" },
      data: {
        sessionId: rzpSession.sessionId,
        razorpayOrderId: "order_rzp_mock_1",
        razorpayPaymentId: "pay_rzp_mock_1",
        razorpaySignature: validSignature,
      },
    });
    assert.equal(verifiedAgain.alreadyConfirmed, true);
    assert.deepEqual(verifiedAgain.orderIds, verifiedFirst.orderIds);

    // 4) Razorpay-powered UPI order creation + cancellation/tamper rejection + verified PAID UPI order
    const upiSession = await fnModule.createRazorpayOrder({
      auth: { uid: "cust_1", token: { email: "asha@arunbazaar.in" } },
      data: {
        items: [{ productId: "prod_1", qty: 2 }],
        deliveryAddress: "Sector D, Itanagar 791111",
        idempotencyKey: "idem_upi_2002",
        paymentMethod: "UPI",
      },
    });
    assert.equal(upiSession.paymentMethod, "UPI");
    assert.equal(upiSession.razorpayOrderId, "order_rzp_mock_2");
    assert.equal(upiSession.orderAmount, 180);
    assert.equal(upiSession.amountPaise, 18000);
    assert.equal(upiSession.keyId, "rzp_test_key_123");

    // Cancellation updates session status without confirming any order
    const cancelRes = await fnModule.updatePaymentSessionStatus({
      auth: { uid: "cust_1" },
      data: {
        sessionId: upiSession.sessionId,
        status: "CANCELLED",
        reason: "User cancelled UPI payment",
      },
    });
    assert.equal(cancelRes.paymentStatus, "CANCELLED");
    assert.equal(docs.has(`orders/ord_${upiSession.sessionId}_0`), false);

    // Tampered UPI signature is rejected without confirming order
    await assert.rejects(
      () => fnModule.verifyRazorpayPayment({
        auth: { uid: "cust_1" },
        data: {
          sessionId: upiSession.sessionId,
          razorpayOrderId: "order_rzp_mock_2",
          razorpayPaymentId: "pay_rzp_mock_2",
          razorpaySignature: "tampered_upi_sig",
        },
      }),
      /signature verification failed/i
    );
    assert.equal(docs.has(`orders/ord_${upiSession.sessionId}_0`), false);

    // Valid Razorpay UPI signature & capture confirms UPI order with paymentMethod = "UPI" and paymentStatus = "PAID"
    const validUpiSignature = crypto
      .createHmac("sha256", process.env.RAZORPAY_KEY_SECRET)
      .update("order_rzp_mock_2|pay_rzp_mock_2")
      .digest("hex");

    const upiVerifyResult = await fnModule.verifyRazorpayPayment({
      auth: { uid: "cust_1" },
      data: {
        sessionId: upiSession.sessionId,
        razorpayOrderId: "order_rzp_mock_2",
        razorpayPaymentId: "pay_rzp_mock_2",
        razorpaySignature: validUpiSignature,
      },
    });
    assert.equal(upiVerifyResult.verified, true);
    assert.equal(upiVerifyResult.paymentMethod, "UPI");
    assert.equal(upiVerifyResult.paymentStatus, "PAID");
    assert.equal(upiVerifyResult.paymentId, "pay_rzp_mock_2");
    assert.equal(upiVerifyResult.orderIds.length, 1);

    const createdUpiOrder = docs.get(`orders/${upiVerifyResult.orderIds[0]}`);
    assert.equal(createdUpiOrder.paymentMethod, "UPI");
    assert.equal(createdUpiOrder.paymentStatus, "PAID");
    assert.equal(createdUpiOrder.paymentId, "pay_rzp_mock_2");
    assert.equal(createdUpiOrder.razorpayOrderId, "order_rzp_mock_2");
    assert.equal(createdUpiOrder.orderStatus, "PLACED");

    // 5) Missing Razorpay secrets fail clearly without creating sessions
    const savedSecret = process.env.RAZORPAY_KEY_SECRET;
    process.env.RAZORPAY_KEY_SECRET = "";
    await assert.rejects(
      () => fnModule.createRazorpayOrder({
        auth: { uid: "cust_1", token: { email: "asha@arunbazaar.in" } },
        data: {
          items: [{ productId: "prod_1", qty: 1 }],
          deliveryAddress: "Sector D, Itanagar 791111",
          idempotencyKey: "idem_missing_secret",
          paymentMethod: "UPI",
        },
      }),
      /RAZORPAY_KEY_SECRET/i
    );
    process.env.RAZORPAY_KEY_SECRET = savedSecret;

    // 6) onOrderUpdated automatically ensures COD order becomes PAID upon DELIVERED
    docs.set("orders/cod_order_1", {
      orderId: "cod_order_1",
      customerId: "cust_1",
      shopOwnerId: "shop_doc_1",
      shopName: "Itanagar Fresh",
      paymentMethod: "COD",
      paymentStatus: "PENDING",
      orderStatus: "OUT_FOR_DELIVERY",
    });
    await fnModule.onOrderUpdated({
      params: { orderId: "cod_order_1" },
      data: {
        before: { data: () => ({ orderStatus: "OUT_FOR_DELIVERY", paymentMethod: "COD", paymentStatus: "PENDING" }) },
        after: {
          ref: makeDocRef("orders", "cod_order_1"),
          data: () => ({
            customerId: "cust_1",
            shopOwnerId: "shop_doc_1",
            shopName: "Itanagar Fresh",
            deliveryPartnerId: "dp_1",
            orderStatus: "DELIVERED",
            paymentMethod: "COD",
            paymentStatus: "PENDING",
          }),
        },
      },
    });
    assert.equal(docs.get("orders/cod_order_1").paymentStatus, "PAID");
  } finally {
    Module._load = originalLoad;
    globalThis.fetch = originalFetch;
    delete process.env.RAZORPAY_KEY_ID;
    delete process.env.RAZORPAY_KEY_SECRET;
  }
});
