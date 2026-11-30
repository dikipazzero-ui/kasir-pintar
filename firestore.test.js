const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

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

test("Unauthenticated user: cannot read or write store profile, settings, products, or transactions", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const past = new Date(Date.now() - 1000);

  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("settings").doc("store").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("products").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("transactions").get());

  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("products").doc("p1").set({
      userId: ALICE_UID,
      barcode: "8998866200578",
      name: "Indomie Goreng",
      price: 3500,
      stock: 10,
      category: "Makanan",
      createdAt: past,
      updatedAt: past,
    })
  );
});

test("Authenticated owner: user store profile and store settings create/update succeed; cross-user fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      seededDefaults: true,
      createdAt: past,
      updatedAt: past,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("settings").doc("store").set({
      userId: ALICE_UID,
      storeName: "Warung Berkah",
      storeAddress: "Jl. Sudirman No. 45",
      storeWhatsapp: "081234567890",
      watermarkStyle: "BANK_AND_STAMP",
      watermarkBankLabel: "MUTASI BRI • LUNAS",
      paymentChannels: [
        {
          method: "DANA",
          enabled: true,
          accountName: "Warung Berkah",
          accountNumber: "081234567890",
          qrPayload: "00020101021126610014COM.DANA.WWW0118936009153",
          qrImageBase64: "",
        },
      ],
      createdAt: past,
      updatedAt: past,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("settings").doc("store").update({
      storeName: "Warung Berkah Jaya",
      storeWhatsapp: "081299998888",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("settings").doc("other").set({
      userId: ALICE_UID,
      storeName: "Invalid",
      storeAddress: "",
      storeWhatsapp: "",
      watermarkStyle: "BANK_MUTATION",
      watermarkBankLabel: "",
      paymentChannels: [],
      createdAt: past,
      updatedAt: past,
    })
  );

  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("settings").doc("store").get());
  await assertFails(aliceDb.collection("users").doc(ALICE_UID).collection("settings").doc("store").delete());
});

test("Authenticated owner: product CRUD and stock updates enforce validation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 10000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("products").doc("p1").set({
      userId: ALICE_UID,
      barcode: "8998866200578",
      name: "Indomie Goreng Spesial 85g",
      price: 3500,
      stock: 24,
      category: "Makanan",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Stock-only update (scan add stock or checkout deduction)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("products").doc("p1").update({
      stock: 34,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Negative stock rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("products").doc("p1").update({
      stock: -1,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("products").get());
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("products").doc("p1").delete()
  );
});

test("Authenticated owner: transactions create with payment channel succeeds; invalid paymentMethod fails", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("transactions").doc("tx_1").set({
      userId: ALICE_UID,
      receiptCode: "TRX-261129-1024",
      dateFormatted: "29 Nov 2026 20:15",
      dayKey: "2026-11-29",
      items: [
        {
          productId: "p1",
          barcode: "8998866200578",
          name: "Indomie Goreng Spesial 85g",
          price: 3500,
          qty: 2,
        },
      ],
      subtotal: 7000,
      discount: 1000,
      total: 6000,
      cash: 6000,
      change: 0,
      paymentMethod: "DANA",
      paymentChannelLabel: "DANA",
      paymentAccountInfo: "081234567890 • Warung Berkah",
      createdAt: created,
    })
  );

  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("transactions").doc("tx_bad").set({
      userId: ALICE_UID,
      receiptCode: "TRX-261129-9999",
      dateFormatted: "29 Nov 2026 20:16",
      dayKey: "2026-11-29",
      items: [
        {
          productId: "p1",
          barcode: "8998866200578",
          name: "Indomie",
          price: 3500,
          qty: 1,
        },
      ],
      subtotal: 3500,
      discount: 0,
      total: 3500,
      cash: 3500,
      change: 0,
      paymentMethod: "CRYPTO",
      paymentChannelLabel: "Crypto",
      paymentAccountInfo: "",
      createdAt: created,
    })
  );
});
