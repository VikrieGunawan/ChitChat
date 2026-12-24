const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_01";
const BOB_UID = "bob_uid_02";
const EVE_UID = "eve_uid_03";
const ADMIN_EMAIL = "vikriegunawan10@gmail.com";
const CONVERSATION_ID = `${ALICE_UID}_${BOB_UID}`;
const SAMPLE_PUB_KEY = "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAE1234567890123456789012345678901234567890123456789012345678901234567890";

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

test("Unauthenticated users are denied all collections", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  await assertFails(db.collection("user_directory").get());
  await assertFails(db.collection("user_private").doc(ALICE_UID).get());
  await assertFails(db.collection("conversations").doc(CONVERSATION_ID).get());
  await assertFails(db.collection("app_config").doc("global").get());
});

test("User directory and private PII isolation work correctly", async () => {
  const now = new Date(Date.now() - 1000);
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@example.com", email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: "bob@example.com", email_verified: true }).firestore();

  await assertSucceeds(
    aliceDb.collection("user_directory").doc(ALICE_UID).set({
      uid: ALICE_UID,
      displayName: "Alice",
      handle: "alice",
      publicKey: SAMPLE_PUB_KEY,
      statusText: "Available",
      suspended: false,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("user_private").doc(ALICE_UID).set({
      uid: ALICE_UID,
      email: "alice@example.com",
      displayName: "Alice",
      suspended: false,
      adminPanelEnabled: false,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(bobDb.collection("user_directory").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("user_private").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("user_private").get());
  await assertFails(
    aliceDb.collection("user_private").doc(ALICE_UID).update({
      adminPanelEnabled: true,
      updatedAt: now,
    })
  );
  await assertFails(
    aliceDb.collection("user_directory").doc(ALICE_UID).update({
      suspended: true,
      updatedAt: now,
    })
  );
});

test("Admin rules enforce verified email and block spoofing", async () => {
  const now = new Date(Date.now() - 1000);
  const spoofDb = testEnv.authenticatedContext(EVE_UID, { email: ADMIN_EMAIL, email_verified: false }).firestore();
  const adminDb = testEnv.authenticatedContext("admin_uid", { email: ADMIN_EMAIL, email_verified: true }).firestore();

  await assertFails(
    spoofDb.collection("app_config").doc("global").set({
      announcement: "Spoofed",
      maintenanceMode: true,
      updatedBy: EVE_UID,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    adminDb.collection("app_config").doc("global").set({
      announcement: "Welcome to ChitChat beta",
      maintenanceMode: false,
      updatedBy: "admin_uid",
      updatedAt: now,
    })
  );

  await assertSucceeds(adminDb.collection("user_private").get());
});

test("Encrypted conversation and message rules enforce participant isolation", async () => {
  const now = new Date(Date.now() - 1000);
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@example.com", email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: "bob@example.com", email_verified: true }).firestore();
  const eveDb = testEnv.authenticatedContext(EVE_UID, { email: "eve@example.com", email_verified: true }).firestore();

  await assertSucceeds(
    aliceDb.collection("conversations").doc(CONVERSATION_ID).set({
      participantIds: [ALICE_UID, BOB_UID],
      lastCiphertext: "",
      lastIv: "",
      lastSenderId: "",
      lastSenderName: "",
      lastMessageAt: now,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("conversations").doc(CONVERSATION_ID).collection("messages").doc("msg_1").set({
      conversationId: CONVERSATION_ID,
      participantIds: [ALICE_UID, BOB_UID],
      senderId: ALICE_UID,
      recipientId: BOB_UID,
      ciphertext: "dGVzdF9jaXBoZXJ0ZXh0",
      iv: "MTIzNDU2Nzg5MDEy",
      senderPublicKey: SAMPLE_PUB_KEY,
      recipientPublicKey: SAMPLE_PUB_KEY,
      createdAt: now,
    })
  );

  await assertSucceeds(
    bobDb.collection("conversations").where("participantIds", "array-contains", BOB_UID).get()
  );
  await assertSucceeds(
    bobDb.collection("conversations").doc(CONVERSATION_ID).collection("messages")
      .where("participantIds", "array-contains", BOB_UID).get()
  );
  await assertFails(eveDb.collection("conversations").doc(CONVERSATION_ID).get());
  await assertFails(
    eveDb.collection("conversations").doc(CONVERSATION_ID).collection("messages").doc("msg_1").get()
  );
  await assertFails(
    bobDb.collection("conversations").doc(CONVERSATION_ID).collection("messages").doc("msg_1").update({
      ciphertext: "dGFtcGVyZWQ=",
    })
  );
});
