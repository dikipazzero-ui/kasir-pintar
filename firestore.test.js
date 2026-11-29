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

test("Unauthenticated user: cannot read or write store profile, products, or transactions", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const past = new Date(Date.now() - 1000);

  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("products").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("transactions").get());

  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("products").doc("p1").set({
      userId: ALICE_UID,
      barcode: "8998866200578",
      name: "Indomie Goreng",
      price: 3500,
      category: "Makanan",
      createdAt: past,
      updatedAt: past,
    })
  );
});

test("Authenticated owner: user store profile create and update succeed; delete and cross-user fail", async () => {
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
    aliceDb.collection("users").doc(ALICE_UID).update({
      seededDefaults: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Immutable createdAt cannot be overwritten
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Cross-user access denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(aliceDb.collection("users").doc(ALICE_UID).delete());
});

test("Authenticated owner: product CRUD mirrors Kotlin repository payloads and enforces validation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 10000);

  // Valid create (no @DocumentId `id` key)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("products").doc("p1").set({
      userId: ALICE_UID,
      barcode: "8998866200578",
      name: "Indomie Goreng Spesial 85g",
      price: 3500,
      category: "Makanan",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Valid partial update (preserves createdAt and userId)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("products").doc("p1").update({
      barcode: "8998866200578",
      name: "Indomie Goreng Jumbo",
      price: 4500,
      category: "Makanan",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // List query matching PosRepository.observeProducts(uid)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("products").get()
  );

  // Reject extra @DocumentId 'id' field on create
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("products").doc("p2").set({
      id: "p2",
      userId: ALICE_UID,
      barcode: "1234567890",
      name: "Ghost Field Item",
      price: 5000,
      category: "Minuman",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject invalid category & negative price & future timestamp
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("products").doc("p3").set({
      userId: ALICE_UID,
      barcode: "1234567890",
      name: "Bad Category",
      price: 5000,
      category: "Elektronik",
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("products").doc("p4").set({
      userId: ALICE_UID,
      barcode: "1234567890",
      name: "Negative Price",
      price: -100,
      category: "Makanan",
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("products").doc("p5").set({
      userId: ALICE_UID,
      barcode: "1234567890",
      name: "Future Timestamp",
      price: 1000,
      category: "Makanan",
      createdAt: new Date(Date.now() + 60000),
      updatedAt: created,
    })
  );

  // Cross-user read/write/delete denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("products").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("products").doc("p1").delete());

  // Owner delete succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("products").doc("p1").delete()
  );
});

test("Authenticated owner: transactions create, list, and delete succeed; updates and tampered totals fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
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
      cash: 10000,
      change: 4000,
      createdAt: created,
    })
  );

  // List query matching PosRepository.observeTransactions(uid)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("transactions").get()
  );

  // Transactions are immutable (update denied)
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("transactions").doc("tx_1").update({
      total: 1000,
    })
  );

  // Reject inconsistent math (cash < total or wrong change)
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("transactions").doc("tx_2").set({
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
      cash: 2000,
      change: 0,
      createdAt: created,
    })
  );

  // Cross-user access denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("transactions").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("transactions").doc("tx_1").delete());

  // Owner delete succeeds (Hapus Riwayat)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("transactions").doc("tx_1").delete()
  );
});
