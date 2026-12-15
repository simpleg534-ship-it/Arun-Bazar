const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const CUSTOMER_UID = "customer_101";
const OTHER_CUSTOMER_UID = "customer_102";
const SHOP_OWNER_UID = "owner_201";
const OTHER_SHOP_OWNER_UID = "owner_202";
const PARTNER_UID = "partner_301";
const OTHER_PARTNER_UID = "partner_302";
const ADMIN_UID = "admin_901";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastDate(msOffset = 5000) {
  return new Date(Date.now() - msOffset);
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("1. Customer registration succeeds only for CUSTOMER role and isolates PII", async () => {
  const custDb = testEnv.authenticatedContext(CUSTOMER_UID).firestore();
  const otherDb = testEnv.authenticatedContext(OTHER_CUSTOMER_UID).firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = pastDate();

  // Unauthenticated access denied
  await assertFails(unauthDb.collection("users").doc(CUSTOMER_UID).get());

  // Customer self-registration succeeds
  await assertSucceeds(
    custDb.collection("users").doc(CUSTOMER_UID).set({
      uid: CUSTOMER_UID,
      fullName: "Arun Kumar",
      email: "arun@example.com",
      phone: "9876543210",
      role: "CUSTOMER",
      accountStatus: "ACTIVE",
      address: "12 MG Road, Bengaluru",
      pinCode: "560001",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Customer can update their own photoUrl
  await assertSucceeds(
    custDb.collection("users").doc(CUSTOMER_UID).update({
      photoUrl: "https://firebasestorage.googleapis.com/v0/b/apbazaar-9c3e3.firebasestorage.app/o/avatar.jpg",
      updatedAt: pastDate(1000),
    })
  );

  // Other customer cannot read or list PII
  await assertFails(otherDb.collection("users").doc(CUSTOMER_UID).get());
  await assertFails(otherDb.collection("users").get());

  // Customer cannot self-assign ADMIN or SHOP_OWNER role
  await assertFails(
    otherDb.collection("users").doc(OTHER_CUSTOMER_UID).set({
      uid: OTHER_CUSTOMER_UID,
      fullName: "Malicious User",
      phone: "9999999999",
      role: "ADMIN",
      accountStatus: "ACTIVE",
      createdAt: now,
    })
  );
  await assertFails(
    custDb.collection("users").doc(CUSTOMER_UID).update({
      role: "ADMIN",
      updatedAt: pastDate(1000),
    })
  );
});

test("2 & 3. Shop owner direct registration stays PENDING_APPROVAL and cannot forge verified shop or publish products", async () => {
  const ownerDb = testEnv.authenticatedContext(SHOP_OWNER_UID).firestore();
  const otherCustDb = testEnv.authenticatedContext(CUSTOMER_UID).firestore();
  const now = pastDate();

  // Client cannot directly create a VERIFIED shop or assign a Shop ID
  const forgedBatch = ownerDb.batch();
  forgedBatch.set(ownerDb.collection("users").doc(SHOP_OWNER_UID), {
    uid: SHOP_OWNER_UID,
    fullName: "Shop Owner",
    phone: "9876543211",
    role: "SHOP_OWNER",
    accountStatus: "ACTIVE",
    createdAt: now,
  });
  forgedBatch.set(ownerDb.collection("shops").doc(SHOP_OWNER_UID), {
    shopId: "ABZ-SHOP-10001",
    ownerId: SHOP_OWNER_UID,
    shopName: "Fake Verified Store",
    shopAddress: "123 Market St",
    phone: "9876543211",
    category: "Fashion",
    verificationStatus: "VERIFIED",
    shopStatus: "ACTIVE",
    manuallyClosed: false,
    openingTime: "09:00 AM",
    closingTime: "09:00 PM",
    workingDays: ["Mon", "Tue"],
    createdAt: now,
  });
  await assertFails(forgedBatch.commit());

  // Customer cannot create a shops/{uid} document
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("users").doc(CUSTOMER_UID).set({
      uid: CUSTOMER_UID,
      fullName: "Customer One",
      phone: "9876543210",
      role: "CUSTOMER",
      accountStatus: "ACTIVE",
      createdAt: now,
    });
  });
  await assertFails(
    otherCustDb.collection("shops").doc(CUSTOMER_UID).set({
      shopId: "",
      ownerId: CUSTOMER_UID,
      shopName: "Unauthorized Shop",
      shopAddress: "123 Market Street",
      phone: "9876543210",
      category: "General",
      verificationStatus: "PENDING_APPROVAL",
      shopStatus: "ACTIVE",
      manuallyClosed: false,
      openingTime: "09:00 AM",
      closingTime: "09:00 PM",
      workingDays: ["Mon", "Tue"],
      createdAt: now,
    })
  );

  // Legitimate shop owner direct batch self-registration with PENDING_APPROVAL succeeds
  const validBatch = ownerDb.batch();
  validBatch.set(ownerDb.collection("users").doc(SHOP_OWNER_UID), {
    uid: SHOP_OWNER_UID,
    fullName: "Shop Owner",
    email: "owner@example.com",
    phone: "9876543211",
    role: "SHOP_OWNER",
    accountStatus: "ACTIVE",
    address: "123 Market Street",
    pinCode: "",
    createdAt: now,
    updatedAt: now,
  });
  validBatch.set(ownerDb.collection("shops").doc(SHOP_OWNER_UID), {
    shopId: "",
    ownerId: SHOP_OWNER_UID,
    shopName: "Arun Fashion Store",
    shopAddress: "123 Market Street",
    pinCode: "",
    phone: "9876543211",
    category: "Fashion",
    description: "",
    verificationStatus: "PENDING_APPROVAL",
    shopStatus: "ACTIVE",
    manuallyClosed: false,
    openingTime: "09:00 AM",
    closingTime: "09:00 PM",
    workingDays: ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat"],
    weeklyHoliday: "Sunday",
    createdAt: now,
    updatedAt: now,
  });
  await assertSucceeds(validBatch.commit());

  // Pending shop owner can read their own pending shop
  await assertSucceeds(ownerDb.collection("shops").doc(SHOP_OWNER_UID).get());

  // Pending shop owner CANNOT self-verify or assign a Shop ID
  await assertFails(
    ownerDb.collection("shops").doc(SHOP_OWNER_UID).update({
      verificationStatus: "VERIFIED",
      shopId: "ABZ-SHOP-10001",
      updatedAt: pastDate(1000),
    })
  );

  // Pending shop owner CANNOT create a product directly
  await assertFails(
    ownerDb.collection("products").doc("prod_1").set({
      productId: "prod_1",
      shopDocId: SHOP_OWNER_UID,
      shopId: "ABZ-SHOP-10001",
      shopName: "Arun Fashion Store",
      shopVerified: true,
      shopActive: true,
      ownerId: SHOP_OWNER_UID,
      productName: "Silk Kurta",
      description: "Pure cotton silk kurta",
      category: "Fashion",
      price: 1299,
      discount: 10,
      stock: 20,
      imageUrls: ["https://res.cloudinary.com/arun_bazaar/image/upload/v1/sample.jpg"],
      moderationStatus: "APPROVED",
      productStatus: "ACTIVE",
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("4 & 5. Admin approval generates Shop ID and verified shop owner can update timings", async () => {
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { role: "ADMIN" }).firestore();
  const ownerDb = testEnv.authenticatedContext(SHOP_OWNER_UID).firestore();
  const custDb = testEnv.authenticatedContext(CUSTOMER_UID).firestore();
  const now = pastDate(10000);

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(SHOP_OWNER_UID).set({
      uid: SHOP_OWNER_UID,
      fullName: "Shop Owner",
      phone: "9876543211",
      role: "SHOP_OWNER",
      accountStatus: "ACTIVE",
      createdAt: now,
    });
    await db.collection("shops").doc(SHOP_OWNER_UID).set({
      shopId: "",
      ownerId: SHOP_OWNER_UID,
      shopName: "Arun Fashion Store",
      shopAddress: "123 Market Street",
      phone: "9876543211",
      category: "Fashion",
      verificationStatus: "PENDING_APPROVAL",
      shopStatus: "ACTIVE",
      manuallyClosed: false,
      openingTime: "09:00 AM",
      closingTime: "09:00 PM",
      workingDays: ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat"],
      createdAt: now,
      updatedAt: now,
    });
  });

  // Customer cannot read pending shop
  await assertFails(custDb.collection("shops").doc(SHOP_OWNER_UID).get());

  // Admin approves shop with unique ABZ-SHOP-10001
  await assertSucceeds(
    adminDb.collection("shops").doc(SHOP_OWNER_UID).update({
      shopId: "ABZ-SHOP-10001",
      verificationStatus: "VERIFIED",
      approvedAt: pastDate(2000),
      updatedAt: pastDate(2000),
    })
  );

  // Verified active shop is now readable by customer
  await assertSucceeds(custDb.collection("shops").doc(SHOP_OWNER_UID).get());

  // Verified active shop owner can toggle manuallyClosed, update hours, and update shop logoUrl
  await assertSucceeds(
    ownerDb.collection("shops").doc(SHOP_OWNER_UID).update({
      manuallyClosed: true,
      openingTime: "10:00 AM",
      closingTime: "08:00 PM",
      logoUrl: "https://res.cloudinary.com/arun_bazaar/image/upload/v1/shop_logo.jpg",
      updatedAt: pastDate(1000),
    })
  );
});

test("6. Delivery partner approval gating, mandatory shop linking, and access isolation", async () => {
  const partnerDb = testEnv.authenticatedContext(PARTNER_UID).firestore();
  const otherPartnerDb = testEnv.authenticatedContext(OTHER_PARTNER_UID).firestore();
  const ownerDb = testEnv.authenticatedContext(SHOP_OWNER_UID).firestore();
  const custDb = testEnv.authenticatedContext(CUSTOMER_UID).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { role: "ADMIN" }).firestore();
  const now = pastDate();

  // Seed a verified active shop so valid registration can link to it
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("shops").doc(SHOP_OWNER_UID).set({
      shopId: "ABZ-SHOP-10001",
      ownerId: SHOP_OWNER_UID,
      shopName: "Arun Fashion Store",
      shopAddress: "123 Market Street",
      phone: "9876543211",
      category: "Fashion",
      verificationStatus: "VERIFIED",
      shopStatus: "ACTIVE",
      manuallyClosed: false,
      openingTime: "09:00 AM",
      closingTime: "09:00 PM",
      workingDays: ["Mon", "Tue"],
      approvedAt: now,
      createdAt: now,
      updatedAt: now,
    });
  });

  // Client cannot directly create a VERIFIED delivery partner or spoof linkedShopDocId/linkedShopName
  const forgedPartnerBatch = partnerDb.batch();
  forgedPartnerBatch.set(partnerDb.collection("users").doc(PARTNER_UID), {
    uid: PARTNER_UID,
    fullName: "Ravi Delivery",
    phone: "9876500000",
    role: "DELIVERY_PARTNER",
    accountStatus: "ACTIVE",
    createdAt: now,
  });
  forgedPartnerBatch.set(partnerDb.collection("deliveryPartners").doc(PARTNER_UID), {
    partnerId: PARTNER_UID,
    fullName: "Ravi Delivery",
    phone: "9876500000",
    address: "12 MG Road, Bengaluru",
    linkedShopId: "ABZ-SHOP-10001",
    linkedShopDocId: SHOP_OWNER_UID,
    linkedShopName: "Arun Fashion Store",
    shopOwnerId: SHOP_OWNER_UID,
    vehicleType: "Bike",
    verificationStatus: "VERIFIED",
    accountStatus: "ACTIVE",
    createdAt: now,
  });
  await assertFails(forgedPartnerBatch.commit());

  // Legitimate direct batch self-registration with PENDING_APPROVAL and mandatory Shop ID (without live shop metadata) succeeds
  const validPartnerBatch = partnerDb.batch();
  validPartnerBatch.set(partnerDb.collection("users").doc(PARTNER_UID), {
    uid: PARTNER_UID,
    fullName: "Ravi Delivery",
    email: "ravi@example.com",
    phone: "9876500000",
    role: "DELIVERY_PARTNER",
    accountStatus: "ACTIVE",
    address: "12 MG Road, Bengaluru",
    createdAt: now,
    updatedAt: now,
  });
  validPartnerBatch.set(partnerDb.collection("deliveryPartners").doc(PARTNER_UID), {
    partnerId: PARTNER_UID,
    fullName: "Ravi Delivery",
    phone: "9876500000",
    email: "ravi@example.com",
    address: "12 MG Road, Bengaluru",
    linkedShopId: "ABZ-SHOP-10001",
    linkedShopDocId: "",
    linkedShopName: "",
    shopOwnerId: "",
    vehicleType: "Bike",
    vehicleNumber: "",
    verificationStatus: "PENDING_APPROVAL",
    accountStatus: "ACTIVE",
    createdAt: now,
    updatedAt: now,
  });
  await assertSucceeds(validPartnerBatch.commit());

  await assertSucceeds(partnerDb.collection("deliveryPartners").doc(PARTNER_UID).get());
  await assertFails(otherPartnerDb.collection("deliveryPartners").doc(PARTNER_UID).get());
  await assertFails(custDb.collection("deliveryPartners").where("verificationStatus", "==", "VERIFIED").get());

  // Pending delivery partner cannot self-approve
  await assertFails(
    partnerDb.collection("deliveryPartners").doc(PARTNER_UID).update({
      verificationStatus: "VERIFIED",
      updatedAt: pastDate(1000),
    })
  );

  // Admin approves delivery partner -> verified shop matching ABZ-SHOP-10001 can read & list verified active partners
  await assertSucceeds(
    adminDb.collection("deliveryPartners").doc(PARTNER_UID).update({
      verificationStatus: "VERIFIED",
      linkedShopDocId: SHOP_OWNER_UID,
      linkedShopName: "Arun Fashion Store",
      shopOwnerId: SHOP_OWNER_UID,
      approvedAt: pastDate(1000),
      updatedAt: pastDate(1000),
    })
  );
  await assertSucceeds(ownerDb.collection("deliveryPartners").doc(PARTNER_UID).get());
  await assertSucceeds(
    ownerDb
      .collection("deliveryPartners")
      .where("verificationStatus", "==", "VERIFIED")
      .where("accountStatus", "==", "ACTIVE")
      .get()
  );

  // Partner cannot change verificationStatus or linkedShopId after approval
  await assertFails(
    partnerDb.collection("deliveryPartners").doc(PARTNER_UID).update({
      linkedShopId: "ABZ-SHOP-99999",
      updatedAt: pastDate(500),
    })
  );

  // Admin can edit partner's linkedShopId and reject partner
  await assertSucceeds(
    adminDb.collection("deliveryPartners").doc(PARTNER_UID).update({
      linkedShopId: "ABZ-SHOP-20002",
      linkedShopDocId: "",
      linkedShopName: "",
      shopOwnerId: "",
      updatedAt: pastDate(450),
    })
  );
  await assertSucceeds(
    adminDb.collection("deliveryPartners").doc(PARTNER_UID).update({
      verificationStatus: "REJECTED",
      rejectionReason: "Incomplete vehicle documents",
      updatedAt: pastDate(400),
    })
  );
});

test("7, 8, 9 & 10. Product visibility, soft-deletion, and suspended shop restrictions", async () => {
  const ownerDb = testEnv.authenticatedContext(SHOP_OWNER_UID).firestore();
  const custDb = testEnv.authenticatedContext(CUSTOMER_UID).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { role: "ADMIN" }).firestore();
  const now = pastDate(10000);

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(SHOP_OWNER_UID).set({
      uid: SHOP_OWNER_UID,
      fullName: "Shop Owner",
      phone: "9876543211",
      role: "SHOP_OWNER",
      accountStatus: "ACTIVE",
      createdAt: now,
    });
    await db.collection("shops").doc(SHOP_OWNER_UID).set({
      shopId: "ABZ-SHOP-10001",
      ownerId: SHOP_OWNER_UID,
      shopName: "Arun Fashion Store",
      shopAddress: "123 Market Street",
      phone: "9876543211",
      category: "Fashion",
      verificationStatus: "VERIFIED",
      shopStatus: "ACTIVE",
      manuallyClosed: false,
      openingTime: "09:00 AM",
      closingTime: "09:00 PM",
      workingDays: ["Mon", "Tue"],
      approvedAt: now,
      createdAt: now,
      updatedAt: now,
    });
    await db.collection("products").doc("prod_active").set({
      productId: "prod_active",
      shopDocId: SHOP_OWNER_UID,
      shopId: "ABZ-SHOP-10001",
      shopName: "Arun Fashion Store",
      shopVerified: true,
      shopActive: true,
      ownerId: SHOP_OWNER_UID,
      productName: "Cotton Shirt",
      description: "Breathable cotton shirt",
      category: "Fashion",
      price: 799,
      discount: 10,
      stock: 15,
      imageUrls: ["https://res.cloudinary.com/nm8b52yz/image/upload/v1/shirt.jpg"],
      moderationStatus: "APPROVED",
      productStatus: "ACTIVE",
      createdAt: now,
      updatedAt: now,
    });
  });

  // Customer filtered query succeeds
  await assertSucceeds(
    custDb
      .collection("products")
      .where("productStatus", "==", "ACTIVE")
      .where("moderationStatus", "==", "APPROVED")
      .where("shopVerified", "==", true)
      .where("shopActive", "==", true)
      .get()
  );

  // Unfiltered product query is denied
  await assertFails(custDb.collection("products").get());

  // Verified owner can update price and stock, but CANNOT tamper with moderationStatus
  await assertSucceeds(
    ownerDb.collection("products").doc("prod_active").update({
      price: 749,
      stock: 12,
      updatedAt: pastDate(2000),
    })
  );
  await assertFails(
    ownerDb.collection("products").doc("prod_active").update({
      moderationStatus: "REJECTED",
      updatedAt: pastDate(2000),
    })
  );

  // Owner soft-deletes product -> immediately inaccessible to customer
  await assertSucceeds(
    ownerDb.collection("products").doc("prod_active").update({
      productStatus: "DELETED",
      updatedAt: pastDate(1500),
    })
  );
  await assertFails(custDb.collection("products").doc("prod_active").get());

  // Admin suspends shop & cascades shopActive=false -> owner cannot edit products & customer cannot read
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("products").doc("prod_active").update({
      productStatus: "ACTIVE",
    });
  });
  await assertSucceeds(
    adminDb.collection("shops").doc(SHOP_OWNER_UID).update({
      shopStatus: "SUSPENDED",
      updatedAt: pastDate(1000),
    })
  );
  await assertSucceeds(
    adminDb.collection("products").doc("prod_active").update({
      shopActive: false,
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(custDb.collection("products").doc("prod_active").get());
  await assertFails(
    ownerDb.collection("products").doc("prod_active").update({
      price: 500,
      updatedAt: pastDate(500),
    })
  );

  // Customer CANNOT place an order for a suspended shop
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("users").doc(CUSTOMER_UID).set({
      uid: CUSTOMER_UID,
      fullName: "Customer One",
      phone: "9876543210",
      role: "CUSTOMER",
      accountStatus: "ACTIVE",
      createdAt: now,
    });
  });
  await assertFails(
    custDb.collection("orders").doc("ord_suspended_shop").set({
      orderId: "ord_suspended_shop",
      customerId: CUSTOMER_UID,
      customerName: "Customer One",
      customerPhone: "9876543210",
      shopDocId: SHOP_OWNER_UID,
      shopId: "ABZ-SHOP-10001",
      shopOwnerId: SHOP_OWNER_UID,
      shopName: "Arun Fashion Store",
      deliveryPartnerId: "",
      items: [{ productId: "prod_active", name: "Cotton Shirt", qty: 1, price: 799 }],
      totalAmount: 799,
      deliveryAddress: "12 MG Road, Bengaluru",
      orderStatus: "PLACED",
      createdAt: pastDate(400),
      updatedAt: pastDate(400),
    })
  );
});

test("7b. Verified active shop owner direct product publish (1 & 5 Cloudinary images) and URL validation", async () => {
  const ownerDb = testEnv.authenticatedContext(SHOP_OWNER_UID).firestore();
  const custDb = testEnv.authenticatedContext(CUSTOMER_UID).firestore();
  const now = pastDate(5000);

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(SHOP_OWNER_UID).set({
      uid: SHOP_OWNER_UID,
      fullName: "Shop Owner",
      phone: "9876543211",
      role: "SHOP_OWNER",
      accountStatus: "ACTIVE",
      createdAt: now,
    });
    await db.collection("shops").doc(SHOP_OWNER_UID).set({
      shopId: "ABZ-SHOP-10001",
      ownerId: SHOP_OWNER_UID,
      shopName: "Arun Fashion Store",
      shopAddress: "123 Market Street",
      phone: "9876543211",
      category: "Fashion",
      verificationStatus: "VERIFIED",
      shopStatus: "ACTIVE",
      manuallyClosed: false,
      openingTime: "09:00 AM",
      closingTime: "09:00 PM",
      workingDays: ["Mon", "Tue"],
      approvedAt: now,
      createdAt: now,
      updatedAt: now,
    });
    await db.collection("users").doc(CUSTOMER_UID).set({
      uid: CUSTOMER_UID,
      fullName: "Customer One",
      phone: "9876543210",
      role: "CUSTOMER",
      accountStatus: "ACTIVE",
      createdAt: now,
    });
  });

  // 1-image direct publish succeeds for verified active shop owner
  await assertSucceeds(
    ownerDb.collection("products").doc("prod_1_img").set({
      productId: "prod_1_img",
      shopDocId: SHOP_OWNER_UID,
      shopId: "ABZ-SHOP-10001",
      shopName: "Arun Fashion Store",
      shopVerified: true,
      shopActive: true,
      ownerId: SHOP_OWNER_UID,
      productName: "Handloom Kurta",
      description: "Pure cotton kurta",
      category: "Fashion",
      price: 999,
      discount: 0,
      stock: 10,
      imageUrls: ["https://res.cloudinary.com/arun_bazaar/image/upload/v1/arun_bazaar/products/k1.jpg"],
      moderationStatus: "APPROVED",
      productStatus: "ACTIVE",
      createdAt: now,
      updatedAt: now,
    })
  );

  // 5-image direct publish succeeds for verified active shop owner
  const fiveUrls = [1, 2, 3, 4, 5].map(
    (i) => `https://res.cloudinary.com/arun_bazaar/image/upload/v1/arun_bazaar/products/l${i}.jpg`
  );
  await assertSucceeds(
    ownerDb.collection("products").doc("prod_5_img").set({
      productId: "prod_5_img",
      shopDocId: SHOP_OWNER_UID,
      shopId: "ABZ-SHOP-10001",
      shopName: "Arun Fashion Store",
      shopVerified: true,
      shopActive: true,
      ownerId: SHOP_OWNER_UID,
      productName: "Bridal Lehenga",
      description: "Five angle gallery product",
      category: "Fashion",
      price: 4999,
      discount: 5,
      stock: 4,
      imageUrls: fiveUrls,
      moderationStatus: "APPROVED",
      productStatus: "ACTIVE",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Owner can update imageUrls on existing product
  await assertSucceeds(
    ownerDb.collection("products").doc("prod_1_img").update({
      imageUrls: [
        "https://res.cloudinary.com/arun_bazaar/image/upload/v1/arun_bazaar/products/k1.jpg",
        "https://res.cloudinary.com/arun_bazaar/image/upload/v1/arun_bazaar/products/k2.jpg",
      ],
      updatedAt: pastDate(1000),
    })
  );

  // Reject >5 images
  await assertFails(
    ownerDb.collection("products").doc("prod_6_img").set({
      productId: "prod_6_img",
      shopDocId: SHOP_OWNER_UID,
      shopId: "ABZ-SHOP-10001",
      shopName: "Arun Fashion Store",
      shopVerified: true,
      shopActive: true,
      ownerId: SHOP_OWNER_UID,
      productName: "Too Many Photos",
      description: "Should fail",
      category: "Fashion",
      price: 500,
      discount: 0,
      stock: 2,
      imageUrls: [1, 2, 3, 4, 5, 6].map(
        (i) => `https://res.cloudinary.com/arun_bazaar/image/upload/v1/arun_bazaar/products/x${i}.jpg`
      ),
      moderationStatus: "APPROVED",
      productStatus: "ACTIVE",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Reject non-Cloudinary URLs
  await assertFails(
    ownerDb.collection("products").doc("prod_bad_url").set({
      productId: "prod_bad_url",
      shopDocId: SHOP_OWNER_UID,
      shopId: "ABZ-SHOP-10001",
      shopName: "Arun Fashion Store",
      shopVerified: true,
      shopActive: true,
      ownerId: SHOP_OWNER_UID,
      productName: "Bad URL Product",
      description: "Should fail",
      category: "Fashion",
      price: 500,
      discount: 0,
      stock: 2,
      imageUrls: ["https://evil.example.com/malicious.jpg"],
      moderationStatus: "APPROVED",
      productStatus: "ACTIVE",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Reject customer trying to publish a product
  await assertFails(
    custDb.collection("products").doc("prod_cust").set({
      productId: "prod_cust",
      shopDocId: CUSTOMER_UID,
      shopId: "ABZ-SHOP-10001",
      shopName: "Fake Shop",
      shopVerified: true,
      shopActive: true,
      ownerId: CUSTOMER_UID,
      productName: "Unauthorized",
      description: "Should fail",
      category: "Fashion",
      price: 100,
      discount: 0,
      stock: 1,
      imageUrls: ["https://res.cloudinary.com/arun_bazaar/image/upload/v1/arun_bazaar/products/u.jpg"],
      moderationStatus: "APPROVED",
      productStatus: "ACTIVE",
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("11. Unauthorized admin access & order delivery lifecycle", async () => {
  const custDb = testEnv.authenticatedContext(CUSTOMER_UID).firestore();
  const ownerDb = testEnv.authenticatedContext(SHOP_OWNER_UID).firestore();
  const partnerDb = testEnv.authenticatedContext(PARTNER_UID).firestore();
  const otherPartnerDb = testEnv.authenticatedContext(OTHER_PARTNER_UID).firestore();
  const now = pastDate(10000);

  // Unauthorized user cannot access admin-only collections, self-assign ADMIN, or write categories
  await assertFails(custDb.collection("admins").doc(CUSTOMER_UID).set({ uid: CUSTOMER_UID, createdAt: now }));
  await assertFails(
    custDb.collection("users").doc(CUSTOMER_UID).set({
      uid: CUSTOMER_UID,
      fullName: "Fake Admin",
      phone: "9876543210",
      role: "ADMIN",
      accountStatus: "ACTIVE",
      createdAt: now,
    })
  );
  await assertFails(custDb.collection("counters").doc("shopCounter").get());
  await assertFails(
    custDb.collection("categories").doc("cat_1").set({
      categoryId: "cat_1",
      categoryName: "Electronics",
      categoryStatus: "ACTIVE",
      createdAt: now,
    })
  );

  // Pre-authorized admin (UID exists in /admins/{uid}) CAN create their /users/{uid} ADMIN profile
  const adminDb = testEnv.authenticatedContext(ADMIN_UID).firestore();
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("admins").doc(ADMIN_UID).set({
      uid: ADMIN_UID,
      email: "admin@arunbazaar.in",
      createdAt: now,
    });
  });
  await assertSucceeds(
    adminDb.collection("users").doc(ADMIN_UID).set({
      uid: ADMIN_UID,
      fullName: "Authorized Admin",
      email: "admin@arunbazaar.in",
      phone: "9876543299",
      role: "ADMIN",
      accountStatus: "ACTIVE",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Security settings (settings/security): completely hidden and unwritable for ordinary users
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("settings").doc("security").set({
      verificationCode: "ARUN-ADMIN-2026-SECURE",
      updatedAt: now,
    });
  });
  await assertFails(custDb.collection("settings").doc("security").get());
  await assertFails(ownerDb.collection("settings").doc("security").get());
  await assertFails(partnerDb.collection("settings").doc("security").get());
  await assertFails(
    custDb.collection("settings").doc("security").set({
      verificationCode: "HACKED-CODE",
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(
    ownerDb.collection("settings").doc("security").update({
      verificationCode: "HACKED-CODE",
    })
  );
  await assertSucceeds(adminDb.collection("settings").doc("security").get());
  await assertSucceeds(
    adminDb.collection("settings").doc("security").update({
      verificationCode: "ROTATED-ADMIN-CODE-99",
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(adminDb.collection("settings").doc("security").delete());

  // Seed active users and verified active shop for order test
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(CUSTOMER_UID).set({
      uid: CUSTOMER_UID,
      fullName: "Customer One",
      phone: "9876543210",
      role: "CUSTOMER",
      accountStatus: "ACTIVE",
      createdAt: now,
    });
    await db.collection("users").doc(SHOP_OWNER_UID).set({
      uid: SHOP_OWNER_UID,
      fullName: "Owner One",
      phone: "9876543211",
      role: "SHOP_OWNER",
      accountStatus: "ACTIVE",
      createdAt: now,
    });
    await db.collection("users").doc(PARTNER_UID).set({
      uid: PARTNER_UID,
      fullName: "Partner One",
      phone: "9876543212",
      role: "DELIVERY_PARTNER",
      accountStatus: "ACTIVE",
      createdAt: now,
    });
    await db.collection("deliveryPartners").doc(PARTNER_UID).set({
      partnerId: PARTNER_UID,
      fullName: "Partner One",
      phone: "9876543212",
      address: "12 MG Road, Bengaluru",
      linkedShopId: "ABZ-SHOP-10001",
      linkedShopDocId: SHOP_OWNER_UID,
      linkedShopName: "Arun Fashion Store",
      shopOwnerId: SHOP_OWNER_UID,
      vehicleType: "Bike",
      verificationStatus: "VERIFIED",
      accountStatus: "ACTIVE",
      approvedAt: now,
      createdAt: now,
    });
    await db.collection("users").doc(OTHER_PARTNER_UID).set({
      uid: OTHER_PARTNER_UID,
      fullName: "Pending Partner",
      phone: "9876543219",
      role: "DELIVERY_PARTNER",
      accountStatus: "ACTIVE",
      createdAt: now,
    });
    await db.collection("deliveryPartners").doc(OTHER_PARTNER_UID).set({
      partnerId: OTHER_PARTNER_UID,
      fullName: "Pending Partner",
      phone: "9876543219",
      address: "99 Church Street, Bengaluru",
      linkedShopId: "ABZ-SHOP-10001",
      linkedShopDocId: SHOP_OWNER_UID,
      linkedShopName: "Arun Fashion Store",
      shopOwnerId: SHOP_OWNER_UID,
      vehicleType: "Scooter",
      verificationStatus: "PENDING_APPROVAL",
      accountStatus: "ACTIVE",
      createdAt: now,
    });
    await db.collection("shops").doc(SHOP_OWNER_UID).set({
      shopId: "ABZ-SHOP-10001",
      ownerId: SHOP_OWNER_UID,
      shopName: "Arun Fashion Store",
      shopAddress: "123 Market Street",
      phone: "9876543211",
      category: "Fashion",
      verificationStatus: "VERIFIED",
      shopStatus: "ACTIVE",
      manuallyClosed: false,
      openingTime: "09:00 AM",
      closingTime: "09:00 PM",
      workingDays: ["Mon", "Tue"],
      approvedAt: now,
      createdAt: now,
      updatedAt: now,
    });
  });

  // Customer places order
  await assertSucceeds(
    custDb.collection("orders").doc("ord_1").set({
      orderId: "ord_1",
      customerId: CUSTOMER_UID,
      customerName: "Customer One",
      customerPhone: "9876543210",
      shopDocId: SHOP_OWNER_UID,
      shopId: "ABZ-SHOP-10001",
      shopOwnerId: SHOP_OWNER_UID,
      shopName: "Arun Fashion Store",
      deliveryPartnerId: "",
      items: [{ productId: "prod_1", name: "Cotton Shirt", qty: 1, price: 799 }],
      totalAmount: 799,
      deliveryAddress: "12 MG Road, Bengaluru",
      orderStatus: "PLACED",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Seed a verified partner from a DIFFERENT shop (ABZ-SHOP-99999) to verify cross-shop isolation
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc("other_shop_partner").set({
      uid: "other_shop_partner",
      fullName: "Other Shop Partner",
      phone: "9876543288",
      role: "DELIVERY_PARTNER",
      accountStatus: "ACTIVE",
      createdAt: now,
    });
    await db.collection("deliveryPartners").doc("other_shop_partner").set({
      partnerId: "other_shop_partner",
      fullName: "Other Shop Partner",
      phone: "9876543288",
      address: "88 MG Road",
      linkedShopId: "ABZ-SHOP-99999",
      linkedShopDocId: "",
      linkedShopName: "",
      shopOwnerId: "",
      vehicleType: "Bike",
      verificationStatus: "VERIFIED",
      accountStatus: "ACTIVE",
      createdAt: now,
    });
  });

  // Shop owner cannot assign a PENDING_APPROVAL delivery partner
  await assertFails(
    ownerDb.collection("orders").doc("ord_1").update({
      deliveryPartnerId: OTHER_PARTNER_UID,
      orderStatus: "OUT_FOR_DELIVERY",
      updatedAt: pastDate(2000),
    })
  );

  // Shop owner CANNOT assign a VERIFIED delivery partner whose linkedShopId belongs to a different shop
  await assertFails(
    ownerDb.collection("orders").doc("ord_1").update({
      deliveryPartnerId: "other_shop_partner",
      orderStatus: "OUT_FOR_DELIVERY",
      updatedAt: pastDate(2000),
    })
  );

  // Shop owner assigns verified active delivery partner linked to ABZ-SHOP-10001 and sets OUT_FOR_DELIVERY
  await assertSucceeds(
    ownerDb.collection("orders").doc("ord_1").update({
      deliveryPartnerId: PARTNER_UID,
      orderStatus: "OUT_FOR_DELIVERY",
      updatedAt: pastDate(2000),
    })
  );

  // Unassigned partner cannot read or update order
  await assertFails(otherPartnerDb.collection("orders").doc("ord_1").get());
  await assertFails(
    otherPartnerDb.collection("orders").doc("ord_1").update({
      orderStatus: "DELIVERED",
      updatedAt: pastDate(1000),
    })
  );

  // Assigned partner marks DELIVERED; terminal state locks further updates
  await assertSucceeds(
    partnerDb.collection("orders").doc("ord_1").update({
      orderStatus: "DELIVERED",
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(
    custDb.collection("orders").doc("ord_1").update({
      orderStatus: "CANCELLED",
      updatedAt: pastDate(500),
    })
  );
});

test("12. First-admin bootstrap via settings/security without pre-added UID & rejection of unauthorized attempts", async () => {
  const NEW_ADMIN_UID = "admin_bootstrap_1";
  const ATTACKER_UID = "attacker_uid_1";
  const now = pastDate(10000);

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("appConfig").doc("adminSettings").set({
      adminRegistrationEnabled: true,
      updatedAt: now,
    });
    await db.collection("settings").doc("security").set({
      verificationCode: "ABZ-BOOTSTRAP-2026",
      updatedAt: now,
    });
    await db.collection("users").doc(CUSTOMER_UID).set({
      uid: CUSTOMER_UID,
      fullName: "Existing Customer",
      phone: "9876543210",
      role: "CUSTOMER",
      accountStatus: "ACTIVE",
      createdAt: now,
    });
  });

  const newAdminDb = testEnv.authenticatedContext(NEW_ADMIN_UID).firestore();
  const attackerDb = testEnv.authenticatedContext(ATTACKER_UID).firestore();
  const existingCustomerDb = testEnv.authenticatedContext(CUSTOMER_UID).firestore();

  // 1. Direct admin creation without adminVerification MUST fail
  await assertFails(
    attackerDb.collection("admins").doc(ATTACKER_UID).set({
      uid: ATTACKER_UID,
      email: "attacker@arunbazaar.in",
      createdAt: now,
    })
  );

  // 2. Atomic bootstrap batch with WRONG verificationCode MUST fail completely
  const badBatch = attackerDb.batch();
  badBatch.set(attackerDb.collection("adminVerification").doc(ATTACKER_UID), {
    uid: ATTACKER_UID,
    code: "WRONG-CODE",
    createdAt: now,
  });
  badBatch.set(attackerDb.collection("admins").doc(ATTACKER_UID), {
    uid: ATTACKER_UID,
    email: "attacker@arunbazaar.in",
    createdAt: now,
  });
  badBatch.set(attackerDb.collection("users").doc(ATTACKER_UID), {
    uid: ATTACKER_UID,
    fullName: "Attacker",
    email: "attacker@arunbazaar.in",
    phone: "9876543200",
    role: "ADMIN",
    accountStatus: "ACTIVE",
    createdAt: now,
    updatedAt: now,
  });
  await assertFails(badBatch.commit());

  // 3. Existing CUSTOMER cannot escalate to ADMIN even if they submit the real verificationCode
  const escalateBatch = existingCustomerDb.batch();
  escalateBatch.set(existingCustomerDb.collection("adminVerification").doc(CUSTOMER_UID), {
    uid: CUSTOMER_UID,
    code: "ABZ-BOOTSTRAP-2026",
    createdAt: now,
  });
  escalateBatch.set(existingCustomerDb.collection("admins").doc(CUSTOMER_UID), {
    uid: CUSTOMER_UID,
    email: "cust@arunbazaar.in",
    createdAt: now,
  });
  escalateBatch.set(existingCustomerDb.collection("users").doc(CUSTOMER_UID), {
    uid: CUSTOMER_UID,
    fullName: "Existing Customer",
    email: "cust@arunbazaar.in",
    phone: "9876543210",
    role: "ADMIN",
    accountStatus: "ACTIVE",
    createdAt: now,
    updatedAt: now,
  });
  await assertFails(escalateBatch.commit());

  // 4. First legitimate admin (UID NOT pre-added to /admins) CAN bootstrap with valid code in atomic batch
  const validBatch = newAdminDb.batch();
  validBatch.set(newAdminDb.collection("adminVerification").doc(NEW_ADMIN_UID), {
    uid: NEW_ADMIN_UID,
    code: "ABZ-BOOTSTRAP-2026",
    createdAt: now,
  });
  validBatch.set(newAdminDb.collection("admins").doc(NEW_ADMIN_UID), {
    uid: NEW_ADMIN_UID,
    email: "founder@arunbazaar.in",
    createdAt: now,
  });
  validBatch.set(newAdminDb.collection("users").doc(NEW_ADMIN_UID), {
    uid: NEW_ADMIN_UID,
    fullName: "Founder Admin",
    email: "founder@arunbazaar.in",
    phone: "9876543299",
    role: "ADMIN",
    accountStatus: "ACTIVE",
    createdAt: now,
    updatedAt: now,
  });
  await assertSucceeds(validBatch.commit());

  // 5. Write-only adminVerification remains unreadable even by the bootstrapped admin
  await assertFails(newAdminDb.collection("adminVerification").doc(NEW_ADMIN_UID).get());
  await assertFails(attackerDb.collection("adminVerification").doc(NEW_ADMIN_UID).get());

  // 6. Bootstrapped admin immediately holds verified admin privileges (can read/rotate settings/security)
  await assertSucceeds(newAdminDb.collection("settings").doc("security").get());
  await assertSucceeds(newAdminDb.collection("admins").doc(NEW_ADMIN_UID).get());
});

test("13. Shop ID immutability, shopDirectory exact-ID privacy, and Delivery Partner rejection for unapproved/suspended/invalid Shop IDs", async () => {
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { role: "ADMIN" }).firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const custDb = testEnv.authenticatedContext(CUSTOMER_UID).firestore();
  const partnerDb = testEnv.authenticatedContext(PARTNER_UID).firestore();
  const otherPartnerDb = testEnv.authenticatedContext(OTHER_PARTNER_UID).firestore();
  const now = pastDate(10000);

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("admins").doc(ADMIN_UID).set({ uid: ADMIN_UID, createdAt: now });
    // Shop 1: Verified & Active
    await db.collection("shops").doc("owner_active").set({
      shopId: "ABZ-SHOP-10001",
      ownerId: "owner_active",
      shopName: "Arun Fresh Mart",
      shopAddress: "12 MG Road",
      phone: "9876543211",
      category: "Groceries",
      verificationStatus: "VERIFIED",
      shopStatus: "ACTIVE",
      manuallyClosed: false,
      openingTime: "09:00 AM",
      closingTime: "09:00 PM",
      workingDays: ["Mon", "Tue"],
      approvedAt: now,
      createdAt: now,
      updatedAt: now,
    });
    await db.collection("shopDirectory").doc("ABZ-SHOP-10001").set({
      shopId: "ABZ-SHOP-10001",
      shopDocId: "owner_active",
      shopName: "Arun Fresh Mart",
      category: "Groceries",
      verificationStatus: "VERIFIED",
      shopStatus: "ACTIVE",
      updatedAt: now,
    });

    // Shop 2: Suspended
    await db.collection("shops").doc("owner_suspended").set({
      shopId: "ABZ-SHOP-10002",
      ownerId: "owner_suspended",
      shopName: "Suspended Bazaar",
      shopAddress: "45 Ring Road",
      phone: "9876543212",
      category: "Fashion",
      verificationStatus: "VERIFIED",
      shopStatus: "SUSPENDED",
      manuallyClosed: false,
      openingTime: "09:00 AM",
      closingTime: "09:00 PM",
      workingDays: ["Mon", "Tue"],
      approvedAt: now,
      createdAt: now,
      updatedAt: now,
    });

    // Shop 3: Unapproved (PENDING_APPROVAL)
    await db.collection("shops").doc("owner_pending").set({
      shopId: "",
      ownerId: "owner_pending",
      shopName: "Pending Store",
      shopAddress: "88 Park Ave",
      phone: "9876543213",
      category: "Electronics",
      verificationStatus: "PENDING_APPROVAL",
      shopStatus: "ACTIVE",
      manuallyClosed: false,
      openingTime: "09:00 AM",
      closingTime: "09:00 PM",
      workingDays: ["Mon", "Tue"],
      createdAt: now,
      updatedAt: now,
    });
  });

  // 1. Existing Shop ID CANNOT be changed or duplicated once assigned (even by admin)
  await assertFails(
    adminDb.collection("shops").doc("owner_active").update({
      shopId: "ABZ-SHOP-99999",
      updatedAt: pastDate(1000),
    })
  );

  // 2. shopDirectory supports exact-ID get for pre-auth UI preview, but blocks listing or arbitrary writes
  await assertSucceeds(unauthDb.collection("shopDirectory").doc("ABZ-SHOP-10001").get());
  await assertFails(unauthDb.collection("shopDirectory").get());
  await assertFails(custDb.collection("shopDirectory").get());
  await assertSucceeds(adminDb.collection("shopDirectory").get());

  // 3. Delivery partner registration WITHOUT shop ID MUST fail
  const missingShopBatch = partnerDb.batch();
  missingShopBatch.set(partnerDb.collection("users").doc(PARTNER_UID), {
    uid: PARTNER_UID,
    fullName: "Ravi Kumar",
    phone: "9876500001",
    role: "DELIVERY_PARTNER",
    accountStatus: "ACTIVE",
    createdAt: now,
    updatedAt: now,
  });
  missingShopBatch.set(partnerDb.collection("deliveryPartners").doc(PARTNER_UID), {
    partnerId: PARTNER_UID,
    fullName: "Ravi Kumar",
    phone: "9876500001",
    address: "12 MG Road, Bengaluru",
    linkedShopId: "",
    linkedShopDocId: "",
    linkedShopName: "",
    shopOwnerId: "",
    vehicleType: "Bike",
    verificationStatus: "PENDING_APPROVAL",
    accountStatus: "ACTIVE",
    createdAt: now,
    updatedAt: now,
  });
  await assertFails(missingShopBatch.commit());

  // 4. Delivery partner registration with invalid Shop ID format MUST fail
  const invalidFormatBatch = partnerDb.batch();
  invalidFormatBatch.set(partnerDb.collection("users").doc(PARTNER_UID), {
    uid: PARTNER_UID,
    fullName: "Ravi Kumar",
    phone: "9876500001",
    role: "DELIVERY_PARTNER",
    accountStatus: "ACTIVE",
    createdAt: now,
    updatedAt: now,
  });
  invalidFormatBatch.set(partnerDb.collection("deliveryPartners").doc(PARTNER_UID), {
    partnerId: PARTNER_UID,
    fullName: "Ravi Kumar",
    phone: "9876500001",
    address: "12 MG Road, Bengaluru",
    linkedShopId: "INVALID-SHOP",
    linkedShopDocId: "",
    linkedShopName: "",
    shopOwnerId: "",
    vehicleType: "Bike",
    verificationStatus: "PENDING_APPROVAL",
    accountStatus: "ACTIVE",
    createdAt: now,
    updatedAt: now,
  });
  await assertFails(invalidFormatBatch.commit());

  // 5. Delivery partner registration CANNOT spoof linkedShopDocId or linkedShopName during self-registration
  const spoofedShopBatch = otherPartnerDb.batch();
  spoofedShopBatch.set(otherPartnerDb.collection("users").doc(OTHER_PARTNER_UID), {
    uid: OTHER_PARTNER_UID,
    fullName: "Spoof Partner",
    phone: "9876500002",
    role: "DELIVERY_PARTNER",
    accountStatus: "ACTIVE",
    createdAt: now,
    updatedAt: now,
  });
  spoofedShopBatch.set(otherPartnerDb.collection("deliveryPartners").doc(OTHER_PARTNER_UID), {
    partnerId: OTHER_PARTNER_UID,
    fullName: "Spoof Partner",
    phone: "9876500002",
    address: "99 Park Street",
    linkedShopId: "ABZ-SHOP-10001",
    linkedShopDocId: "owner_active",
    linkedShopName: "Spoofed Shop Name",
    shopOwnerId: "owner_active",
    vehicleType: "Scooter",
    verificationStatus: "PENDING_APPROVAL",
    accountStatus: "ACTIVE",
    createdAt: now,
    updatedAt: now,
  });
  await assertFails(spoofedShopBatch.commit());

  // 6. Legitimate registration with valid-format Shop ID text succeeds WITHOUT needing live shop verification (starts PENDING_APPROVAL)
  const legitBatch = partnerDb.batch();
  legitBatch.set(partnerDb.collection("users").doc(PARTNER_UID), {
    uid: PARTNER_UID,
    fullName: "Ravi Kumar",
    email: "ravi@arunbazaar.in",
    phone: "9876500001",
    role: "DELIVERY_PARTNER",
    accountStatus: "ACTIVE",
    address: "12 MG Road, Bengaluru",
    createdAt: now,
    updatedAt: now,
  });
  legitBatch.set(partnerDb.collection("deliveryPartners").doc(PARTNER_UID), {
    partnerId: PARTNER_UID,
    fullName: "Ravi Kumar",
    phone: "9876500001",
    email: "ravi@arunbazaar.in",
    address: "12 MG Road, Bengaluru",
    linkedShopId: "ABZ-SHOP-55555",
    linkedShopDocId: "",
    linkedShopName: "",
    shopOwnerId: "",
    vehicleType: "Bike",
    vehicleNumber: "KA01AB1234",
    verificationStatus: "PENDING_APPROVAL",
    accountStatus: "ACTIVE",
    createdAt: now,
    updatedAt: now,
  });
  await assertSucceeds(legitBatch.commit());

  // 7. Delivery partner cannot alter linkedShopId, linkedShopDocId, or linkedShopName on update
  await assertFails(
    partnerDb.collection("deliveryPartners").doc(PARTNER_UID).update({
      linkedShopId: "ABZ-SHOP-10001",
      updatedAt: pastDate(500),
    })
  );
  await assertFails(
    partnerDb.collection("deliveryPartners").doc(PARTNER_UID).update({
      linkedShopDocId: "owner_suspended",
      updatedAt: pastDate(500),
    })
  );
  await assertFails(
    partnerDb.collection("deliveryPartners").doc(PARTNER_UID).update({
      linkedShopName: "Changed Store",
      updatedAt: pastDate(500),
    })
  );
});

test("14. Wishlists collection: per-user isolation, schema validation, product existence check, and delete toggle", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const custDb = testEnv.authenticatedContext(CUSTOMER_UID).firestore();
  const otherDb = testEnv.authenticatedContext(OTHER_CUSTOMER_UID).firestore();
  const now = pastDate(5000);
  const prodId = "prod_wish_1";
  const wishlistDocId = `${CUSTOMER_UID}_${prodId}`;

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("users").doc(CUSTOMER_UID).set({
      uid: CUSTOMER_UID,
      fullName: "Customer One",
      phone: "9876543210",
      role: "CUSTOMER",
      accountStatus: "ACTIVE",
      createdAt: now,
    });
    await db.collection("users").doc(OTHER_CUSTOMER_UID).set({
      uid: OTHER_CUSTOMER_UID,
      fullName: "Customer Two",
      phone: "9876543219",
      role: "CUSTOMER",
      accountStatus: "ACTIVE",
      createdAt: now,
    });
    await db.collection("products").doc(prodId).set({
      productId: prodId,
      shopDocId: SHOP_OWNER_UID,
      shopId: "ABZ-SHOP-10001",
      shopName: "Arun Fashion Store",
      shopVerified: true,
      shopActive: true,
      ownerId: SHOP_OWNER_UID,
      productName: "Handloom Jacket",
      description: "Traditional jacket",
      category: "Fashion",
      price: 2000,
      discount: 20,
      stock: 5,
      imageUrls: ["https://res.cloudinary.com/arun_bazaar/image/upload/v1/jacket.jpg"],
      moderationStatus: "APPROVED",
      productStatus: "ACTIVE",
      createdAt: now,
      updatedAt: now,
    });
  });

  // 1. Unauthenticated read/write/list MUST fail
  await assertFails(unauthDb.collection("wishlists").doc(wishlistDocId).get());
  await assertFails(unauthDb.collection("wishlists").where("userId", "==", CUSTOMER_UID).get());
  await assertFails(
    unauthDb.collection("wishlists").doc(wishlistDocId).set({
      wishlistId: wishlistDocId,
      userId: CUSTOMER_UID,
      productId: prodId,
      shopId: "ABZ-SHOP-10001",
      productName: "Handloom Jacket",
      createdAt: now,
    })
  );

  // 2. Non-existent product MUST fail
  await assertFails(
    custDb.collection("wishlists").doc(`${CUSTOMER_UID}_missing_prod`).set({
      wishlistId: `${CUSTOMER_UID}_missing_prod`,
      userId: CUSTOMER_UID,
      productId: "missing_prod",
      shopId: "ABZ-SHOP-10001",
      productName: "Ghost Item",
      createdAt: now,
    })
  );

  // 3. Identity spoofing or mismatched doc ID MUST fail
  await assertFails(
    custDb.collection("wishlists").doc(`${OTHER_CUSTOMER_UID}_${prodId}`).set({
      wishlistId: `${OTHER_CUSTOMER_UID}_${prodId}`,
      userId: OTHER_CUSTOMER_UID,
      productId: prodId,
      createdAt: now,
    })
  );
  await assertFails(
    custDb.collection("wishlists").doc("custom_arbitrary_id").set({
      wishlistId: "custom_arbitrary_id",
      userId: CUSTOMER_UID,
      productId: prodId,
      createdAt: now,
    })
  );

  // 4. Shadow / ghost field MUST fail
  await assertFails(
    custDb.collection("wishlists").doc(wishlistDocId).set({
      wishlistId: wishlistDocId,
      userId: CUSTOMER_UID,
      productId: prodId,
      isAdmin: true,
      createdAt: now,
    })
  );

  // 5. Legitimate Kotlin-mirrored create succeeds
  await assertSucceeds(
    custDb.collection("wishlists").doc(wishlistDocId).set({
      wishlistId: wishlistDocId,
      userId: CUSTOMER_UID,
      productId: prodId,
      shopId: "ABZ-SHOP-10001",
      productName: "Handloom Jacket",
      createdAt: now,
    })
  );

  // 6. Owner filtered list query & single get succeed; unfiltered list fails
  await assertSucceeds(custDb.collection("wishlists").where("userId", "==", CUSTOMER_UID).get());
  await assertSucceeds(custDb.collection("wishlists").doc(wishlistDocId).get());
  await assertFails(custDb.collection("wishlists").get());

  // 7. Cross-user get, list, update, delete MUST fail
  await assertFails(otherDb.collection("wishlists").doc(wishlistDocId).get());
  await assertFails(otherDb.collection("wishlists").where("userId", "==", CUSTOMER_UID).get());
  await assertFails(
    custDb.collection("wishlists").doc(wishlistDocId).update({ productName: "Hacked" })
  );
  await assertFails(otherDb.collection("wishlists").doc(wishlistDocId).delete());

  // 8. Owner delete (un-heart) succeeds
  await assertSucceeds(custDb.collection("wishlists").doc(wishlistDocId).delete());
});

test("15. Categories CRUD & product categoryId/categoryName sync and deleted-category safety", async () => {
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { role: "ADMIN" }).firestore();
  const ownerDb = testEnv.authenticatedContext(SHOP_OWNER_UID).firestore();
  const custDb = testEnv.authenticatedContext(CUSTOMER_UID).firestore();
  const now = pastDate(5000);

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("admins").doc(ADMIN_UID).set({ uid: ADMIN_UID, createdAt: now });
    await db.collection("users").doc(SHOP_OWNER_UID).set({
      uid: SHOP_OWNER_UID,
      fullName: "Shop Owner",
      phone: "9876543211",
      role: "SHOP_OWNER",
      accountStatus: "ACTIVE",
      createdAt: now,
    });
    await db.collection("shops").doc(SHOP_OWNER_UID).set({
      shopId: "ABZ-SHOP-10001",
      ownerId: SHOP_OWNER_UID,
      shopName: "Arun Craft Store",
      shopAddress: "123 Market Street",
      phone: "9876543211",
      category: "Handicrafts",
      verificationStatus: "VERIFIED",
      shopStatus: "ACTIVE",
      manuallyClosed: false,
      openingTime: "09:00 AM",
      closingTime: "09:00 PM",
      workingDays: ["Mon", "Tue"],
      approvedAt: now,
      createdAt: now,
      updatedAt: now,
    });
  });

  // 1. Admin creates a dynamic category
  await assertSucceeds(
    adminDb.collection("categories").doc("cat_handicrafts").set({
      categoryId: "cat_handicrafts",
      categoryName: "Handicrafts",
      categoryStatus: "ACTIVE",
      createdAt: now,
    })
  );

  // Non-admin cannot create, update, or delete categories
  await assertFails(
    ownerDb.collection("categories").doc("cat_handicrafts").update({ categoryName: "Tampered" })
  );
  await assertFails(ownerDb.collection("categories").doc("cat_handicrafts").delete());

  // Signed-in shop owner and customer can list ACTIVE categories
  await assertSucceeds(
    ownerDb.collection("categories").where("categoryStatus", "==", "ACTIVE").get()
  );
  await assertSucceeds(
    custDb.collection("categories").where("categoryStatus", "==", "ACTIVE").get()
  );

  // 2. Verified shop owner publishes product storing categoryId, categoryName, and legacy category
  await assertSucceeds(
    ownerDb.collection("products").doc("prod_cat_1").set({
      productId: "prod_cat_1",
      shopDocId: SHOP_OWNER_UID,
      shopId: "ABZ-SHOP-10001",
      shopName: "Arun Craft Store",
      shopVerified: true,
      shopActive: true,
      ownerId: SHOP_OWNER_UID,
      productName: "Woven Bamboo Basket",
      description: "Artisan woven basket",
      category: "Handicrafts",
      categoryId: "cat_handicrafts",
      categoryName: "Handicrafts",
      price: 650,
      discount: 10,
      stock: 8,
      imageUrls: ["https://res.cloudinary.com/arun_bazaar/image/upload/v1/arun_bazaar/products/b1.jpg"],
      moderationStatus: "APPROVED",
      productStatus: "ACTIVE",
      createdAt: now,
      updatedAt: now,
    })
  );

  // 3. Admin renames category, disables/re-enables, and finally deletes it; existing product remains readable
  await assertSucceeds(
    adminDb.collection("categories").doc("cat_handicrafts").update({ categoryName: "Artisan Handicrafts" })
  );
  await assertSucceeds(
    adminDb.collection("categories").doc("cat_handicrafts").update({ categoryStatus: "DISABLED" })
  );
  await assertFails(custDb.collection("categories").doc("cat_handicrafts").get());
  await assertSucceeds(adminDb.collection("categories").doc("cat_handicrafts").delete());

  // Existing product using the deleted category stays readable and intact
  await assertSucceeds(custDb.collection("products").doc("prod_cat_1").get());
});

test("16. Shop owners update logoUrl independently and customers read each verified shop's logo", async () => {
  const assert = require("node:assert/strict");
  const owner1Db = testEnv.authenticatedContext(SHOP_OWNER_UID).firestore();
  const owner2Db = testEnv.authenticatedContext(OTHER_SHOP_OWNER_UID).firestore();
  const custDb = testEnv.authenticatedContext(CUSTOMER_UID).firestore();
  const now = pastDate(5000);

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    for (const uid of [SHOP_OWNER_UID, OTHER_SHOP_OWNER_UID]) {
      await db.collection("users").doc(uid).set({
        uid,
        fullName: `Owner ${uid}`,
        phone: "9876543211",
        role: "SHOP_OWNER",
        accountStatus: "ACTIVE",
        createdAt: now,
      });
    }
    await db.collection("shops").doc(SHOP_OWNER_UID).set({
      shopId: "ABZ-SHOP-10001",
      ownerId: SHOP_OWNER_UID,
      shopName: "Ziro Silk Emporium",
      shopAddress: "10 Old Ziro Market",
      phone: "9811122233",
      category: "Fashion",
      verificationStatus: "VERIFIED",
      shopStatus: "ACTIVE",
      manuallyClosed: false,
      openingTime: "09:00 AM",
      closingTime: "09:00 PM",
      workingDays: ["Mon", "Tue", "Wed"],
      approvedAt: now,
      createdAt: now,
      updatedAt: now,
    });
    await db.collection("shops").doc("custom_shop_doc_2").set({
      shopId: "ABZ-SHOP-10002",
      ownerId: OTHER_SHOP_OWNER_UID,
      shopName: "Tawang Tea House",
      shopAddress: "5 Monastery Road",
      phone: "9811122244",
      category: "Groceries",
      verificationStatus: "VERIFIED",
      shopStatus: "ACTIVE",
      manuallyClosed: false,
      openingTime: "09:00 AM",
      closingTime: "09:00 PM",
      workingDays: ["Mon", "Tue", "Wed"],
      approvedAt: now,
      createdAt: now,
      updatedAt: now,
    });
  });

  const logo1 = "https://res.cloudinary.com/arun_bazaar/image/upload/v1/arun_bazaar/profiles/logo_1.jpg";
  const logo2 = "https://res.cloudinary.com/arun_bazaar/image/upload/v2/arun_bazaar/profiles/logo_2.jpg";

  // New shop registration initializing logoUrl: "" via WriteBatch succeeds
  const newOwnerUid = "new_shop_owner_3";
  const newOwnerDb = testEnv.authenticatedContext(newOwnerUid).firestore();
  const regBatch = newOwnerDb.batch();
  regBatch.set(newOwnerDb.collection("users").doc(newOwnerUid), {
    uid: newOwnerUid,
    fullName: "New Owner Three",
    email: "owner3@arunbazaar.in",
    phone: "9811199999",
    role: "SHOP_OWNER",
    accountStatus: "ACTIVE",
    address: "11 Main Bazaar",
    pinCode: "791111",
    createdAt: now,
    updatedAt: now,
  });
  regBatch.set(newOwnerDb.collection("shops").doc(newOwnerUid), {
    shopId: "",
    ownerId: newOwnerUid,
    shopName: "Bomdila Crafts",
    shopAddress: "11 Main Bazaar",
    pinCode: "791111",
    phone: "9811199999",
    category: "Handicrafts",
    description: "Local crafts",
    logoUrl: "",
    verificationStatus: "PENDING_APPROVAL",
    shopStatus: "ACTIVE",
    manuallyClosed: false,
    openingTime: "09:00 AM",
    closingTime: "09:00 PM",
    workingDays: ["Mon", "Tue"],
    weeklyHoliday: "Sunday",
    createdAt: now,
    updatedAt: now,
  });
  await assertSucceeds(regBatch.commit());

  // Each shop owner updates users.photoUrl + shops.logoUrl atomically via WriteBatch (including non-uid doc id)
  const owner1Batch = owner1Db.batch();
  owner1Batch.update(owner1Db.collection("users").doc(SHOP_OWNER_UID), {
    photoUrl: logo1,
    updatedAt: pastDate(1000),
  });
  owner1Batch.update(owner1Db.collection("shops").doc(SHOP_OWNER_UID), {
    logoUrl: logo1,
    updatedAt: pastDate(1000),
  });
  await assertSucceeds(owner1Batch.commit());

  const owner2Batch = owner2Db.batch();
  owner2Batch.update(owner2Db.collection("users").doc(OTHER_SHOP_OWNER_UID), {
    photoUrl: logo2,
    updatedAt: pastDate(1000),
  });
  owner2Batch.update(owner2Db.collection("shops").doc("custom_shop_doc_2"), {
    logoUrl: logo2,
    updatedAt: pastDate(1000),
  });
  await assertSucceeds(owner2Batch.commit());

  // Customer or other owner cannot modify another shop's logoUrl
  await assertFails(
    custDb.collection("shops").doc(SHOP_OWNER_UID).update({
      logoUrl: "https://res.cloudinary.com/arun_bazaar/image/upload/v9/hijack.jpg",
      updatedAt: pastDate(500),
    })
  );
  await assertFails(
    owner1Db.collection("shops").doc("custom_shop_doc_2").update({
      logoUrl: logo1,
      updatedAt: pastDate(500),
    })
  );

  // Customer Verified Shops query retrieves each shop with its own distinct logoUrl
  const verifiedSnap = await assertSucceeds(
    custDb.collection("shops")
      .where("verificationStatus", "==", "VERIFIED")
      .where("shopStatus", "==", "ACTIVE")
      .get()
  );
  const byOwner = new Map(verifiedSnap.docs.map((d) => [d.data().ownerId, d.data().logoUrl]));
  assert.equal(byOwner.get(SHOP_OWNER_UID), logo1);
  assert.equal(byOwner.get(OTHER_SHOP_OWNER_UID), logo2);

  // Each owner's users.photoUrl also matches shops.logoUrl
  const owner1User = await assertSucceeds(owner1Db.collection("users").doc(SHOP_OWNER_UID).get());
  const owner2User = await assertSucceeds(owner2Db.collection("users").doc(OTHER_SHOP_OWNER_UID).get());
  assert.equal(owner1User.data().photoUrl, logo1);
  assert.equal(owner2User.data().photoUrl, logo2);
});

test("17. Multi-device fcmTokens on /users and notification orderId/shopId metadata rules", async () => {
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { role: "ADMIN" }).firestore();
  const partnerDb = testEnv.authenticatedContext(PARTNER_UID).firestore();
  const custDb = testEnv.authenticatedContext(CUSTOMER_UID).firestore();
  const now = pastDate(5000);

  // Delivery partner can store multi-device fcmTokens on self-registration & update them
  await assertSucceeds(
    partnerDb.collection("users").doc(PARTNER_UID).set({
      uid: PARTNER_UID,
      fullName: "Partner Devices",
      phone: "9876543210",
      role: "DELIVERY_PARTNER",
      accountStatus: "ACTIVE",
      fcmToken: "tok_device_1",
      fcmTokens: ["tok_device_1"],
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    partnerDb.collection("users").doc(PARTNER_UID).update({
      fcmToken: "tok_device_2",
      fcmTokens: ["tok_device_1", "tok_device_2"],
      updatedAt: pastDate(1000),
    })
  );

  // Oversized fcmTokens (>15) is rejected
  await assertFails(
    partnerDb.collection("users").doc(PARTNER_UID).update({
      fcmTokens: Array.from({ length: 16 }, (_, i) => `tok_${i}`),
      updatedAt: pastDate(500),
    })
  );

  // Admin creates notification with orderId & shopId metadata
  await assertSucceeds(
    adminDb.collection("notifications").doc("notif_assign_1").set({
      notificationId: "notif_assign_1",
      userId: PARTNER_UID,
      title: "New Delivery Assigned!",
      message: "A new customer order has been assigned to you. Open Arun Bazaar to view delivery details.",
      read: false,
      type: "DELIVERY_ASSIGNED",
      orderId: "order_abc_123",
      shopId: "ABZ-SHOP-10001",
      createdAt: pastDate(1000),
    })
  );

  // Recipient partner can read & mark read, but another user cannot read, and partner cannot tamper with message/orderId
  await assertSucceeds(partnerDb.collection("notifications").doc("notif_assign_1").get());
  await assertFails(custDb.collection("notifications").doc("notif_assign_1").get());
  await assertSucceeds(
    partnerDb.collection("notifications").doc("notif_assign_1").update({ read: true })
  );
  await assertFails(
    partnerDb.collection("notifications").doc("notif_assign_1").update({
      orderId: "tampered_order",
      read: true,
    })
  );
});

test("18. Guest (unauthenticated) browsing reads verified shops, approved active products, and active categories while orders/pending items stay denied", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = pastDate(5000);

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("shops").doc("shop_verified").set({
      shopId: "ABZ-SHOP-10001",
      ownerId: "shop_verified",
      shopName: "Verified Public Shop",
      shopAddress: "12 Market Road",
      phone: "9876543211",
      category: "Grocery",
      verificationStatus: "VERIFIED",
      shopStatus: "ACTIVE",
      manuallyClosed: false,
      openingTime: "08:00 AM",
      closingTime: "09:00 PM",
      workingDays: ["Mon", "Tue", "Wed"],
      approvedAt: now,
      createdAt: now,
      updatedAt: now,
    });
    await db.collection("shops").doc("shop_pending").set({
      shopId: "",
      ownerId: "shop_pending",
      shopName: "Pending Private Shop",
      shopAddress: "99 Side Street",
      phone: "9876543212",
      category: "Grocery",
      verificationStatus: "PENDING_APPROVAL",
      shopStatus: "ACTIVE",
      manuallyClosed: false,
      openingTime: "08:00 AM",
      closingTime: "09:00 PM",
      workingDays: ["Mon"],
      createdAt: now,
      updatedAt: now,
    });
    await db.collection("categories").doc("cat_active").set({
      categoryId: "cat_active",
      categoryName: "Grocery",
      categoryStatus: "ACTIVE",
      createdAt: now,
    });
    await db.collection("categories").doc("cat_disabled").set({
      categoryId: "cat_disabled",
      categoryName: "Hidden",
      categoryStatus: "DISABLED",
      createdAt: now,
    });
    await db.collection("products").doc("prod_public").set({
      productId: "prod_public",
      shopDocId: "shop_verified",
      shopId: "ABZ-SHOP-10001",
      shopName: "Verified Public Shop",
      shopVerified: true,
      shopActive: true,
      ownerId: "shop_verified",
      productName: "Organic Rice",
      description: "Fresh hill rice",
      category: "Grocery",
      price: 240,
      discount: 5,
      stock: 20,
      imageUrls: ["https://res.cloudinary.com/arun_bazaar/image/upload/v1/rice.jpg"],
      moderationStatus: "APPROVED",
      productStatus: "ACTIVE",
      createdAt: now,
      updatedAt: now,
    });
    await db.collection("products").doc("prod_pending").set({
      productId: "prod_pending",
      shopDocId: "shop_verified",
      shopId: "ABZ-SHOP-10001",
      shopName: "Verified Public Shop",
      shopVerified: true,
      shopActive: true,
      ownerId: "shop_verified",
      productName: "Draft Item",
      description: "Not approved yet",
      category: "Grocery",
      price: 100,
      discount: 0,
      stock: 5,
      imageUrls: ["https://res.cloudinary.com/arun_bazaar/image/upload/v1/draft.jpg"],
      moderationStatus: "PENDING",
      productStatus: "ACTIVE",
      createdAt: now,
      updatedAt: now,
    });
  });

  // Guest can browse verified active shops, active categories, and approved active products
  await assertSucceeds(
    unauthDb.collection("shops")
      .where("verificationStatus", "==", "VERIFIED")
      .where("shopStatus", "==", "ACTIVE")
      .get()
  );
  await assertSucceeds(
    unauthDb.collection("categories")
      .where("categoryStatus", "==", "ACTIVE")
      .get()
  );
  await assertSucceeds(
    unauthDb.collection("products")
      .where("productStatus", "==", "ACTIVE")
      .where("moderationStatus", "==", "APPROVED")
      .where("shopVerified", "==", true)
      .where("shopActive", "==", true)
      .get()
  );
  await assertSucceeds(unauthDb.collection("products").doc("prod_public").get());

  // Guest cannot read pending shop, disabled category, pending product, or create orders
  await assertFails(unauthDb.collection("shops").doc("shop_pending").get());
  await assertFails(unauthDb.collection("categories").doc("cat_disabled").get());
  await assertFails(unauthDb.collection("products").doc("prod_pending").get());
  await assertFails(
    unauthDb.collection("orders").doc("guest_order").set({
      orderId: "guest_order",
      customerId: "guest",
      orderStatus: "PLACED",
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("18. appConfig/adminSettings controls backend admin registration while preserving existing admins and blocking client writes", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const newAdminUid = "new_admin_candidate";
  const newAdminDb = testEnv.authenticatedContext(newAdminUid).firestore();
  const preExistingAdminUid = "pre_existing_admin";
  const preExistingAdminDb = testEnv.authenticatedContext(preExistingAdminUid, { role: "ADMIN" }).firestore();
  const now = pastDate(10000);

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("settings").doc("security").set({
      verificationCode: "ABZ-CONSOLE-2026",
      updatedAt: now,
    });
    await db.collection("admins").doc(preExistingAdminUid).set({
      uid: preExistingAdminUid,
      email: "existing.admin@arunbazaar.in",
      createdAt: now,
    });
    await db.collection("appConfig").doc("adminSettings").set({
      adminRegistrationEnabled: false,
      updatedAt: now,
    });
  });

  // 1. Public & authenticated clients can read appConfig/adminSettings in real time,
  //    but cannot list appConfig or modify appConfig/adminSettings from client SDKs
  await assertSucceeds(unauthDb.collection("appConfig").doc("adminSettings").get());
  await assertSucceeds(newAdminDb.collection("appConfig").doc("adminSettings").get());
  await assertFails(unauthDb.collection("appConfig").get());
  await assertFails(newAdminDb.collection("appConfig").get());
  await assertFails(
    newAdminDb.collection("appConfig").doc("adminSettings").set({
      adminRegistrationEnabled: true,
    })
  );
  await assertFails(
    preExistingAdminDb.collection("appConfig").doc("adminSettings").update({
      adminRegistrationEnabled: true,
    })
  );

  // 2. When adminRegistrationEnabled is false, even a batch with the exact verificationCode MUST fail
  const blockedBatch = newAdminDb.batch();
  blockedBatch.set(newAdminDb.collection("adminVerification").doc(newAdminUid), {
    uid: newAdminUid,
    code: "ABZ-CONSOLE-2026",
    createdAt: now,
  });
  blockedBatch.set(newAdminDb.collection("admins").doc(newAdminUid), {
    uid: newAdminUid,
    email: "blocked.admin@arunbazaar.in",
    createdAt: now,
  });
  blockedBatch.set(newAdminDb.collection("users").doc(newAdminUid), {
    uid: newAdminUid,
    fullName: "Blocked Admin",
    email: "blocked.admin@arunbazaar.in",
    phone: "9876543210",
    role: "ADMIN",
    accountStatus: "ACTIVE",
    createdAt: now,
    updatedAt: now,
  });
  await assertFails(blockedBatch.commit());

  // Direct /users/{uid} ADMIN write without pre-existing /admins/{uid} MUST also fail
  await assertFails(
    newAdminDb.collection("users").doc(newAdminUid).set({
      uid: newAdminUid,
      fullName: "Direct Escalation",
      phone: "9876543210",
      role: "ADMIN",
      accountStatus: "ACTIVE",
      createdAt: now,
      updatedAt: now,
    })
  );

  // 3. Existing admin login & profile backfill still succeed while registration is disabled
  await assertSucceeds(preExistingAdminDb.collection("admins").doc(preExistingAdminUid).get());
  await assertSucceeds(
    preExistingAdminDb.collection("users").doc(preExistingAdminUid).set({
      uid: preExistingAdminUid,
      fullName: "Existing Admin",
      email: "existing.admin@arunbazaar.in",
      phone: "9876543210",
      role: "ADMIN",
      accountStatus: "ACTIVE",
      createdAt: now,
      updatedAt: now,
    })
  );

  // 4. Toggling adminRegistrationEnabled to true (simulating Firebase Console) immediately unlocks valid admin bootstrap
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("appConfig").doc("adminSettings").set({
      adminRegistrationEnabled: true,
      updatedAt: pastDate(1000),
    });
  });

  const allowedBatch = newAdminDb.batch();
  allowedBatch.set(newAdminDb.collection("adminVerification").doc(newAdminUid), {
    uid: newAdminUid,
    code: "ABZ-CONSOLE-2026",
    createdAt: pastDate(500),
  });
  allowedBatch.set(newAdminDb.collection("admins").doc(newAdminUid), {
    uid: newAdminUid,
    email: "allowed.admin@arunbazaar.in",
    createdAt: pastDate(500),
  });
  allowedBatch.set(newAdminDb.collection("users").doc(newAdminUid), {
    uid: newAdminUid,
    fullName: "Allowed Admin",
    email: "allowed.admin@arunbazaar.in",
    phone: "9876543210",
    role: "ADMIN",
    accountStatus: "ACTIVE",
    createdAt: pastDate(500),
    updatedAt: pastDate(500),
  });
  await assertSucceeds(allowedBatch.commit());
});

test("19. appConfigPortal/adminSettings allows public/auth get of adminPortalEnabled, blocks list & client writes, and stays independent of appConfig/adminSettings", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const candidateUid = "portal_admin_candidate";
  const candidateDb = testEnv.authenticatedContext(candidateUid).firestore();
  const existingAdminUid = "portal_existing_admin";
  const existingAdminDb = testEnv.authenticatedContext(existingAdminUid, { role: "ADMIN" }).firestore();
  const now = pastDate(10000);

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("settings").doc("security").set({
      verificationCode: "ABZ-PORTAL-2026",
      updatedAt: now,
    });
    await db.collection("admins").doc(existingAdminUid).set({
      uid: existingAdminUid,
      email: "existing.portal.admin@arunbazaar.in",
      createdAt: now,
    });
    await db.collection("appConfigPortal").doc("adminSettings").set({
      adminPortalEnabled: false,
      updatedAt: now,
    });
    await db.collection("appConfig").doc("adminSettings").set({
      adminRegistrationEnabled: true,
      updatedAt: now,
    });
  });

  // Clients can get appConfigPortal/adminSettings (when adminPortalEnabled is false or true),
  // cannot list appConfigPortal (except Admin), and cannot mutate docs from client SDKs
  const snapFalse = await assertSucceeds(unauthDb.collection("appConfigPortal").doc("adminSettings").get());
  if (snapFalse.data().adminPortalEnabled !== false) {
    throw new Error("Expected adminPortalEnabled === false");
  }
  await assertSucceeds(candidateDb.collection("appConfigPortal").doc("adminSettings").get());
  await assertFails(unauthDb.collection("appConfigPortal").get());
  await assertFails(candidateDb.collection("appConfigPortal").get());
  await assertFails(
    candidateDb.collection("appConfigPortal").doc("adminSettings").set({
      adminPortalEnabled: true,
    })
  );
  await assertFails(
    existingAdminDb.collection("appConfigPortal").doc("adminSettings").update({
      adminPortalEnabled: true,
    })
  );

  // Toggling adminPortalEnabled in appConfigPortal/adminSettings does NOT break existing admins
  // and keeps appConfig/adminSettings.adminRegistrationEnabled independent
  await assertSucceeds(existingAdminDb.collection("admins").doc(existingAdminUid).get());
  await assertSucceeds(
    existingAdminDb.collection("users").doc(existingAdminUid).set({
      uid: existingAdminUid,
      fullName: "Existing Admin",
      email: "existing.portal.admin@arunbazaar.in",
      phone: "9876543210",
      role: "ADMIN",
      accountStatus: "ACTIVE",
      createdAt: pastDate(5000),
      updatedAt: pastDate(5000),
    })
  );

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("appConfigPortal").doc("adminSettings").set({
      adminPortalEnabled: true,
      updatedAt: pastDate(2000),
    });
  });
  const snapTrue = await assertSucceeds(unauthDb.collection("appConfigPortal").doc("adminSettings").get());
  if (snapTrue.data().adminPortalEnabled !== true) {
    throw new Error("Expected adminPortalEnabled === true");
  }
});





