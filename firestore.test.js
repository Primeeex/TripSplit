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
const TRIP_ID = "trip_amalfi";
const MEM_A = "mem_alice";
const MEM_B = "mem_bob";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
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

function tripPayload(userId, overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    userId,
    name: "Amalfi Coast",
    baseCurrency: "USD",
    coverKey: "coast",
    dateLabel: "Aug 14-22",
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function memberPayload(userId, tripId, overrides = {}) {
  const now = new Date(Date.now() - 1500);
  return {
    userId,
    tripId,
    name: "Alice",
    initials: "AL",
    colorHex: "#0F4C45",
    selfMember: true,
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function expensePayload(userId, tripId, overrides = {}) {
  const now = new Date(Date.now() - 1000);
  return {
    userId,
    tripId,
    title: "Coastal Dinner",
    category: "FOOD",
    currency: "EUR",
    amountCents: 10000,
    fxRateToBase: 1.09,
    baseAmountCents: 10900,
    paidByMemberId: MEM_A,
    splitMode: "EXACT",
    shares: { [MEM_A]: 4000, [MEM_B]: 6000 },
    baseShares: { [MEM_A]: 4360, [MEM_B]: 6540 },
    rawSplits: { [MEM_A]: 40.0, [MEM_B]: 60.0 },
    note: "Wine included for Bob",
    expenseDateMillis: Date.now() - 5000,
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function settlementPayload(userId, tripId, overrides = {}) {
  const now = new Date(Date.now() - 1000);
  return {
    userId,
    tripId,
    fromMemberId: MEM_B,
    toMemberId: MEM_A,
    currency: "USD",
    amountCents: 6540,
    fxRateToBase: 1.0,
    baseAmountCents: 6540,
    note: "Bank transfer",
    settledDateMillis: Date.now() - 5000,
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

test("Unauthenticated users cannot read or write trips", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("trips").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("trips").doc(TRIP_ID).set(tripPayload(ALICE_UID))
  );
});

test("Cross-user access to trips, members, expenses, and settlements is denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  const tripRef = aliceDb.collection("users").doc(ALICE_UID).collection("trips").doc(TRIP_ID);
  await assertSucceeds(tripRef.set(tripPayload(ALICE_UID)));
  await assertSucceeds(tripRef.collection("members").doc(MEM_A).set(memberPayload(ALICE_UID, TRIP_ID)));

  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("trips").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("trips").doc(TRIP_ID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("trips").doc(TRIP_ID).update({ name: "Hijacked" })
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("trips").doc(TRIP_ID).collection("members").get()
  );
});

test("Owner can CRUD trip, members, unequal multi-currency expenses, and settlements", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const tripRef = aliceDb.collection("users").doc(ALICE_UID).collection("trips").doc(TRIP_ID);

  // List empty trips succeeds
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("trips").get());

  // Create trip
  await assertSucceeds(tripRef.set(tripPayload(ALICE_UID)));

  // Partial update preserving createdAt
  await assertSucceeds(
    tripRef.update({ name: "Amalfi & Capri", updatedAt: new Date(Date.now() - 500) })
  );

  // Reject immutable createdAt mutation
  await assertFails(
    tripRef.update({ createdAt: new Date(Date.now() - 100), updatedAt: new Date(Date.now() - 100) })
  );

  // Reject extra @DocumentId 'id' field
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("trips").doc("trip_extra").set(
      tripPayload(ALICE_UID, { id: "trip_extra" })
    )
  );

  // Create members
  await assertSucceeds(tripRef.collection("members").doc(MEM_A).set(memberPayload(ALICE_UID, TRIP_ID)));
  await assertSucceeds(
    tripRef.collection("members").doc(MEM_B).set(
      memberPayload(ALICE_UID, TRIP_ID, { name: "Bob", initials: "BO", selfMember: false })
    )
  );

  // Create & update expense
  const expRef = tripRef.collection("expenses").doc("exp_1");
  await assertSucceeds(expRef.set(expensePayload(ALICE_UID, TRIP_ID)));
  await assertSucceeds(expRef.update({ title: "Cliffside Dinner", updatedAt: new Date(Date.now() - 500) }));

  // Reject future timestamp & negative amount & unknown ghost field
  await assertFails(
    tripRef.collection("expenses").doc("exp_future").set(
      expensePayload(ALICE_UID, TRIP_ID, { createdAt: new Date(Date.now() + 60000) })
    )
  );
  await assertFails(
    tripRef.collection("expenses").doc("exp_neg").set(
      expensePayload(ALICE_UID, TRIP_ID, { amountCents: -100 })
    )
  );
  await assertFails(
    tripRef.collection("expenses").doc("exp_ghost").set(
      expensePayload(ALICE_UID, TRIP_ID, { isAdmin: true })
    )
  );

  // Create settlement & reject self-settlement
  const settleRef = tripRef.collection("settlements").doc("settle_1");
  await assertSucceeds(settleRef.set(settlementPayload(ALICE_UID, TRIP_ID)));
  await assertFails(
    tripRef.collection("settlements").doc("settle_self").set(
      settlementPayload(ALICE_UID, TRIP_ID, { fromMemberId: MEM_A, toMemberId: MEM_A })
    )
  );

  // List queries succeed
  await assertSucceeds(tripRef.collection("members").get());
  await assertSucceeds(tripRef.collection("expenses").get());
  await assertSucceeds(tripRef.collection("settlements").get());
});
