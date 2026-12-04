const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const OWNER_UID = "ISI_FIREBASE_UID_KUBRA_RAJA";
const OWNER_EMAIL = "duniayangpana1@gmail.com";
const ALICE_UID = "alice_uid_123";
const ALICE_EMAIL = "alice@gmail.com";
const BOB_UID = "bob_uid_456";
const BOB_EMAIL = "bob@gmail.com";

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

test("Unauthenticated user cannot read, list, or write /users", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).set({
      uid: ALICE_UID,
      displayName: "Anon",
      email: ALICE_EMAIL,
      firstLoginAt: new Date(Date.now() - 1000),
      lastLoginAt: new Date(Date.now() - 1000),
      status: "active",
    })
  );
});

test("Regular user creates own record, updates lastLoginAt/status, and cannot tamper immutable fields or extra keys", async () => {
  const aliceDb = testEnv
    .authenticatedContext(ALICE_UID, { email: ALICE_EMAIL, email_verified: true })
    .firestore();
  const initialLogin = new Date(Date.now() - 10000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      uid: ALICE_UID,
      displayName: "Alice Operator",
      email: ALICE_EMAIL,
      photoUrl: "https://example.com/alice.jpg",
      firstLoginAt: initialLogin,
      lastLoginAt: initialLogin,
      status: "active",
    })
  );

  // Subsequent login preserves firstLoginAt and updates lastLoginAt/status
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      displayName: "Alice Operator",
      lastLoginAt: new Date(Date.now() - 1000),
      status: "active",
    })
  );

  // Sign-out marks offline
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      status: "offline",
    })
  );

  // Reject mutating firstLoginAt
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      firstLoginAt: new Date(Date.now() - 500),
      lastLoginAt: new Date(Date.now() - 500),
    })
  );

  // Reject ghost field / privilege escalation
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isOwner: true,
      status: "active",
    })
  );

  // Reject future client timestamp
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      lastLoginAt: new Date(Date.now() + 60000),
    })
  );
});

test("Regular user cannot list /users or read/write another user's document (even if named Kubra Raja)", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const adminDb = ctx.firestore();
    const ts = new Date(Date.now() - 5000);
    await adminDb.collection("users").doc(BOB_UID).set({
      uid: BOB_UID,
      displayName: "Bob",
      email: BOB_EMAIL,
      firstLoginAt: ts,
      lastLoginAt: ts,
      status: "active",
    });
  });

  // Spoofer uses displayName "Kubra Raja" or even has wrong UID / unverified email
  const fakeNameDb = testEnv
    .authenticatedContext(ALICE_UID, {
      email: ALICE_EMAIL,
      email_verified: true,
      name: "Kubra Raja",
    })
    .firestore();

  await assertFails(fakeNameDb.collection("users").get());
  await assertFails(fakeNameDb.collection("users").doc(BOB_UID).get());
  await assertFails(
    fakeNameDb.collection("users").doc(BOB_UID).update({ status: "offline" })
  );
  await assertFails(fakeNameDb.collection("users").doc(BOB_UID).delete());

  // Email spoofing check: same email & uid, but email_verified = false
  const unverifiedOwnerDb = testEnv
    .authenticatedContext(OWNER_UID, {
      email: OWNER_EMAIL,
      email_verified: false,
    })
    .firestore();
  await assertFails(unverifiedOwnerDb.collection("users").get());

  // Wrong UID check: same verified email, but different UID
  const wrongUidDb = testEnv
    .authenticatedContext("wrong_uid_999", {
      email: OWNER_EMAIL,
      email_verified: true,
    })
    .firestore();
  await assertFails(wrongUidDb.collection("users").get());
});

test("Verified Owner (matching email + email_verified + UID) can list and read all users", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const adminDb = ctx.firestore();
    const ts = new Date(Date.now() - 5000);
    await adminDb.collection("users").doc(ALICE_UID).set({
      uid: ALICE_UID,
      displayName: "Alice",
      email: ALICE_EMAIL,
      firstLoginAt: ts,
      lastLoginAt: ts,
      status: "active",
    });
    await adminDb.collection("users").doc(BOB_UID).set({
      uid: BOB_UID,
      displayName: "Bob",
      email: BOB_EMAIL,
      firstLoginAt: ts,
      lastLoginAt: ts,
      status: "offline",
    });
  });

  const ownerDb = testEnv
    .authenticatedContext(OWNER_UID, {
      email: OWNER_EMAIL,
      email_verified: true,
    })
    .firestore();

  await assertSucceeds(ownerDb.collection("users").get());
  await assertSucceeds(ownerDb.collection("users").doc(ALICE_UID).get());
  await assertSucceeds(ownerDb.collection("users").doc(BOB_UID).get());

  // Even owner cannot mutate another user's profile doc
  await assertFails(
    ownerDb.collection("users").doc(BOB_UID).update({ status: "active" })
  );
});
