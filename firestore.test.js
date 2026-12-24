const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const OWNER_UID = "owner_uid_01";
const ADMIN_UID = "admin_uid_02";
const ALICE_UID = "alice_uid_03";
const BOB_UID = "bob_uid_04";
const EVE_UID = "eve_uid_05";
const OWNER_EMAIL = "vikriegunawan10@gmail.com";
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
  await assertFails(db.collection("admins").get());
});

test("Nonexistent conversation get succeeds for signed-in user to fix contact opening", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@example.com", email_verified: true }).firestore();
  await assertSucceeds(aliceDb.collection("conversations").doc(`${ALICE_UID}_${BOB_UID}`).get());
});

test("Owner can promote/demote admins and promoted admins cannot ban owner or promote others", async () => {
  const now = new Date(Date.now() - 1000);
  const ownerDb = testEnv.authenticatedContext(OWNER_UID, { email: OWNER_EMAIL, email_verified: true }).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID, { email: "mod@example.com", email_verified: true }).firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@example.com", email_verified: true }).firestore();

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("user_directory").doc(OWNER_UID).set({
      uid: OWNER_UID,
      displayName: "Owner",
      handle: "owner",
      publicKey: SAMPLE_PUB_KEY,
      suspended: false,
      createdAt: now,
      updatedAt: now,
    });
    await db.collection("user_private").doc(OWNER_UID).set({
      uid: OWNER_UID,
      email: OWNER_EMAIL,
      displayName: "Owner",
      suspended: false,
      adminPanelEnabled: true,
      createdAt: now,
      updatedAt: now,
    });
    await db.collection("user_directory").doc(ALICE_UID).set({
      uid: ALICE_UID,
      displayName: "Alice",
      handle: "alice",
      publicKey: SAMPLE_PUB_KEY,
      suspended: false,
      createdAt: now,
      updatedAt: now,
    });
    await db.collection("user_private").doc(ALICE_UID).set({
      uid: ALICE_UID,
      email: "alice@example.com",
      displayName: "Alice",
      suspended: false,
      adminPanelEnabled: false,
      createdAt: now,
      updatedAt: now,
    });
  });

  await assertFails(
    aliceDb.collection("admins").doc(ALICE_UID).set({
      uid: ALICE_UID,
      email: "alice@example.com",
      displayName: "Alice",
      addedBy: ALICE_UID,
      createdAt: now,
    })
  );

  await assertSucceeds(
    ownerDb.collection("admins").doc(ADMIN_UID).set({
      uid: ADMIN_UID,
      email: "mod@example.com",
      displayName: "Mod",
      addedBy: OWNER_UID,
      createdAt: now,
    })
  );

  await assertSucceeds(adminDb.collection("admins").get());
  await assertSucceeds(
    adminDb.collection("user_directory").doc(ALICE_UID).update({
      suspended: true,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    adminDb.collection("user_private").doc(ALICE_UID).update({
      suspended: true,
      updatedAt: now,
    })
  );

  await assertFails(
    adminDb.collection("user_directory").doc(OWNER_UID).update({
      suspended: true,
      updatedAt: now,
    })
  );
  await assertFails(
    adminDb.collection("user_private").doc(OWNER_UID).update({
      suspended: true,
      updatedAt: now,
    })
  );
  await assertFails(
    adminDb.collection("admins").doc(ALICE_UID).set({
      uid: ALICE_UID,
      email: "alice@example.com",
      displayName: "Alice",
      addedBy: ADMIN_UID,
      createdAt: now,
    })
  );
  await assertFails(adminDb.collection("admins").doc(ADMIN_UID).delete());
  await assertSucceeds(ownerDb.collection("admins").doc(ADMIN_UID).delete());
});

test("User directory presence, story updates, and PII isolation work correctly", async () => {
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
      online: true,
      lastSeenAt: now,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("user_directory").doc(ALICE_UID).update({
      storyText: "Having coffee",
      storyColor: "teal",
      storyUpdatedAt: now,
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
  await assertFails(
    aliceDb.collection("user_private").doc(ALICE_UID).update({
      adminPanelEnabled: true,
      updatedAt: now,
    })
  );
});

test("Conversations, messages, reactions, replies, and metadata obey participant rules", async () => {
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
    aliceDb.collection("conversations").doc(CONVERSATION_ID).update({
      pinnedBy: [ALICE_UID],
      readAtMap: { [ALICE_UID]: now },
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
    bobDb.collection("conversations").doc(CONVERSATION_ID).collection("messages").doc("msg_1").update({
      reactions: { [BOB_UID]: "👍" },
    })
  );

  await assertFails(
    bobDb.collection("conversations").doc(CONVERSATION_ID).collection("messages").doc("msg_1").update({
      ciphertext: "dGFtcGVyZWQ=",
    })
  );

  await assertFails(eveDb.collection("conversations").doc(CONVERSATION_ID).get());
  await assertFails(
    eveDb.collection("conversations").doc(CONVERSATION_ID).collection("messages").doc("msg_1").get()
  );
});
