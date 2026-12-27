const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE = "alice_uid_1";
const BOB = "bob_uid_2";
const CHARLIE = "charlie_uid_3";
const INVITE_CODE = "AB12CD34EF56GH78";
const CONV_ID = "pair_alice_bob_1";
const SAMPLE_PUBKEY = "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAE1234567890abcdef1234567890abcdef";
const SAMPLE_FP = "AA:BB:CC:DD:EE:FF:00:11";
const SAMPLE_IV = "AAAAAAAAAAAAAAAA";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastDate(msAgo = 5000) {
  return new Date(Date.now() - msAgo);
}

function futureDate(msAhead = 86400000) {
  return new Date(Date.now() + msAhead);
}

function profilePayload(uid, username, displayName) {
  const now = pastDate(2000);
  return {
    userId: uid,
    displayName,
    username,
    publicKeyBase64: SAMPLE_PUBKEY,
    keyFingerprint: SAMPLE_FP,
    onlineStatus: "online",
    createdAt: now,
    updatedAt: now,
  };
}

async function seedPairedUsers() {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    const now = pastDate(10000);
    await db.collection("profiles").doc(ALICE).set({
      ...profilePayload(ALICE, "alice_user", "أليس"),
      partnerUid: BOB,
      conversationId: CONV_ID,
      createdAt: now,
      updatedAt: now,
    });
    await db.collection("profiles").doc(BOB).set({
      ...profilePayload(BOB, "bob_user", "بوب"),
      partnerUid: ALICE,
      conversationId: CONV_ID,
      createdAt: now,
      updatedAt: now,
    });
    await db.collection("invitations").doc(INVITE_CODE).set({
      creatorUid: ALICE,
      creatorDisplayName: "أليس",
      creatorPublicKeyBase64: SAMPLE_PUBKEY,
      creatorKeyFingerprint: SAMPLE_FP,
      status: "used",
      usedByUid: BOB,
      conversationId: CONV_ID,
      expiresAt: futureDate(),
      createdAt: now,
      updatedAt: now,
    });
    await db.collection("private_pairs").doc(CONV_ID).set({
      userAUid: ALICE,
      userBUid: BOB,
      memberUids: [ALICE, BOB],
      inviteCode: INVITE_CODE,
      status: "active",
      blockedByUids: [],
      createdAt: now,
      updatedAt: now,
    });
  });
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: { rules, host: emulatorHost, port: emulatorPort },
  });
});

after(async () => {
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

test("Unauthenticated users cannot read or write any collection", async () => {
  const db = testEnv.unauthenticatedContext().firestore();
  await assertFails(db.collection("profiles").doc(ALICE).get());
  await assertFails(db.collection("profiles").get());
  await assertFails(db.collection("invitations").doc(INVITE_CODE).get());
  await assertFails(db.collection("private_pairs").doc(CONV_ID).get());
  await assertFails(
    db.collection("conversations").doc(CONV_ID).collection("messages").doc("m1").get()
  );
  await assertFails(
    db.collection("profiles").doc(ALICE).set(profilePayload(ALICE, "alice_1", "أليس"))
  );
});

test("Profiles prohibit listing/discovery and cross-user reads when unpaired", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE).firestore();

  await assertSucceeds(
    aliceDb.collection("profiles").doc(ALICE).set(profilePayload(ALICE, "alice_1", "أليس"))
  );
  await assertSucceeds(aliceDb.collection("profiles").doc(ALICE).get());

  // No public listing or discovery
  await assertFails(aliceDb.collection("profiles").get());
  await assertFails(charlieDb.collection("profiles").get());
  // Unpaired user cannot read Alice's profile
  await assertFails(charlieDb.collection("profiles").doc(ALICE).get());

  // Ghost field rejection on create
  await assertFails(
    charlieDb.collection("profiles").doc(CHARLIE).set({
      ...profilePayload(CHARLIE, "charlie_1", "تشارلي"),
      isAdmin: true,
    })
  );
});

test("Username reservations prevent listing and hijacking", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const bobDb = testEnv.authenticatedContext(BOB).firestore();
  const now = pastDate(1000);

  await assertSucceeds(
    aliceDb.collection("usernames").doc("alice_name").set({ userId: ALICE, createdAt: now })
  );
  await assertSucceeds(bobDb.collection("usernames").doc("alice_name").get());
  await assertFails(bobDb.collection("usernames").get());
  await assertFails(bobDb.collection("usernames").doc("alice_name").delete());
  await assertFails(
    bobDb.collection("usernames").doc("bad_hijack").set({ userId: ALICE, createdAt: now })
  );
});

test("Atomic single-use invite redemption creates strict 2-user pair and blocks 3rd user", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const bobDb = testEnv.authenticatedContext(BOB).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE).firestore();
  const now = pastDate(2000);

  await assertSucceeds(
    aliceDb.collection("profiles").doc(ALICE).set(profilePayload(ALICE, "alice_1", "أليس"))
  );
  await assertSucceeds(
    bobDb.collection("profiles").doc(BOB).set(profilePayload(BOB, "bob_1", "بوب"))
  );
  await assertSucceeds(
    charlieDb.collection("profiles").doc(CHARLIE).set(profilePayload(CHARLIE, "charlie_1", "تشارلي"))
  );

  await assertSucceeds(
    aliceDb.collection("invitations").doc(INVITE_CODE).set({
      creatorUid: ALICE,
      creatorDisplayName: "أليس",
      creatorPublicKeyBase64: SAMPLE_PUBKEY,
      creatorKeyFingerprint: SAMPLE_FP,
      status: "active",
      expiresAt: futureDate(),
      createdAt: now,
      updatedAt: now,
    })
  );

  // Creator can list own invitations; Charlie cannot list Alice's
  await assertSucceeds(
    aliceDb.collection("invitations").where("creatorUid", "==", ALICE).get()
  );
  await assertFails(charlieDb.collection("invitations").get());

  // Bob redeems atomically with WriteBatch
  const batch = bobDb.batch();
  batch.update(bobDb.collection("invitations").doc(INVITE_CODE), {
    status: "used",
    usedByUid: BOB,
    conversationId: CONV_ID,
    updatedAt: pastDate(500),
  });
  batch.set(bobDb.collection("private_pairs").doc(CONV_ID), {
    userAUid: ALICE,
    userBUid: BOB,
    memberUids: [ALICE, BOB],
    inviteCode: INVITE_CODE,
    status: "active",
    blockedByUids: [],
    createdAt: pastDate(500),
    updatedAt: pastDate(500),
  });
  batch.update(bobDb.collection("profiles").doc(BOB), {
    partnerUid: ALICE,
    conversationId: CONV_ID,
    updatedAt: pastDate(500),
  });
  batch.update(bobDb.collection("profiles").doc(ALICE), {
    partnerUid: BOB,
    conversationId: CONV_ID,
    updatedAt: pastDate(500),
  });
  await assertSucceeds(batch.commit());

  // Now Alice & Bob can read each other's profile; Charlie still CANNOT
  await assertSucceeds(aliceDb.collection("profiles").doc(BOB).get());
  await assertSucceeds(bobDb.collection("profiles").doc(ALICE).get());
  await assertFails(charlieDb.collection("profiles").doc(ALICE).get());

  // Charlie tries to reuse the leaked invite code -> MUST FAIL!
  const hijackBatch = charlieDb.batch();
  hijackBatch.update(charlieDb.collection("invitations").doc(INVITE_CODE), {
    status: "used",
    usedByUid: CHARLIE,
    conversationId: "pair_alice_charlie",
    updatedAt: pastDate(200),
  });
  hijackBatch.set(charlieDb.collection("private_pairs").doc("pair_alice_charlie"), {
    userAUid: ALICE,
    userBUid: CHARLIE,
    memberUids: [ALICE, CHARLIE],
    inviteCode: INVITE_CODE,
    status: "active",
    blockedByUids: [],
    createdAt: pastDate(200),
    updatedAt: pastDate(200),
  });
  await assertFails(hijackBatch.commit());
});

test("Paired E2EE messages: send, query, edit, read receipt, and server-side block enforcement", async () => {
  await seedPairedUsers();
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const bobDb = testEnv.authenticatedContext(BOB).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE).firestore();
  const now = pastDate(2000);

  const msgRef = aliceDb
    .collection("conversations")
    .doc(CONV_ID)
    .collection("messages")
    .doc("msg_1");

  await assertSucceeds(
    msgRef.set({
      senderUid: ALICE,
      recipientUid: BOB,
      memberUids: [ALICE, BOB],
      messageType: "text",
      ciphertextBase64: "ZW5jcnlwdGVkX3RleHQ=",
      ivBase64: SAMPLE_IV,
      senderKeyFingerprint: SAMPLE_FP,
      status: "sent",
      edited: false,
      deleted: false,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Scoped list query succeeds for members, unfiltered / third-party fails
  await assertSucceeds(
    bobDb
      .collection("conversations")
      .doc(CONV_ID)
      .collection("messages")
      .where("memberUids", "array-contains", BOB)
      .get()
  );
  // Third-party unfiltered query & direct read must fail; filtered query returns 0 docs
  await assertFails(
    charlieDb
      .collection("conversations")
      .doc(CONV_ID)
      .collection("messages")
      .get()
  );
  await assertFails(
    charlieDb
      .collection("conversations")
      .doc(CONV_ID)
      .collection("messages")
      .doc("msg_1")
      .get()
  );

  // Recipient can mark message read, cannot edit ciphertext
  await assertSucceeds(
    bobDb
      .collection("conversations")
      .doc(CONV_ID)
      .collection("messages")
      .doc("msg_1")
      .update({ status: "read", updatedAt: pastDate(1000) })
  );
  await assertFails(
    bobDb
      .collection("conversations")
      .doc(CONV_ID)
      .collection("messages")
      .doc("msg_1")
      .update({ ciphertextBase64: "dGFtcGVyZWQ=", edited: true, updatedAt: pastDate(900) })
  );

  // Sender can edit ciphertext
  await assertSucceeds(
    msgRef.update({
      ciphertextBase64: "ZWRpdGVkX2NpcGhlcnRleHQ=",
      ivBase64: "BBBBBBBBBBBBBBBB",
      edited: true,
      updatedAt: pastDate(800),
    })
  );

  // Future timestamp rejected
  await assertFails(
    aliceDb
      .collection("conversations")
      .doc(CONV_ID)
      .collection("messages")
      .doc("msg_future")
      .set({
        senderUid: ALICE,
        recipientUid: BOB,
        memberUids: [ALICE, BOB],
        messageType: "text",
        ciphertextBase64: "ZW5jcnlwdGVk",
        ivBase64: SAMPLE_IV,
        senderKeyFingerprint: SAMPLE_FP,
        status: "sent",
        edited: false,
        deleted: false,
        createdAt: futureDate(60000),
        updatedAt: futureDate(60000),
      })
  );

  // Bob blocks Alice -> Bob cannot remove Alice's block later; messages rejected server-side!
  await assertSucceeds(
    bobDb.collection("private_pairs").doc(CONV_ID).update({
      blockedByUids: [BOB],
      updatedAt: pastDate(500),
    })
  );

  // Alice CANNOT remove Bob's block
  await assertFails(
    aliceDb.collection("private_pairs").doc(CONV_ID).update({
      blockedByUids: [],
      updatedAt: pastDate(400),
    })
  );

  // Alice CANNOT send a message while blocked
  await assertFails(
    aliceDb
      .collection("conversations")
      .doc(CONV_ID)
      .collection("messages")
      .doc("msg_blocked")
      .set({
        senderUid: ALICE,
        recipientUid: BOB,
        memberUids: [ALICE, BOB],
        messageType: "text",
        ciphertextBase64: "YmxvY2tlZA==",
        ivBase64: SAMPLE_IV,
        senderKeyFingerprint: SAMPLE_FP,
        status: "sent",
        edited: false,
        deleted: false,
        createdAt: pastDate(300),
        updatedAt: pastDate(300),
      })
  );

  // Encrypted attachment chunk also rejected while blocked
  await assertFails(
    aliceDb
      .collection("conversations")
      .doc(CONV_ID)
      .collection("attachments")
      .doc("att_1")
      .collection("chunks")
      .doc("chunk_0")
      .set({
        senderUid: ALICE,
        memberUids: [ALICE, BOB],
        chunkIndex: 0,
        totalChunks: 1,
        ciphertextBase64: "Y2h1bms=",
        ivBase64: SAMPLE_IV,
        createdAt: pastDate(300),
      })
  );

  // Bob unblocks himself -> messaging works again
  await assertSucceeds(
    bobDb.collection("private_pairs").doc(CONV_ID).update({
      blockedByUids: [],
      updatedAt: pastDate(200),
    })
  );
  await assertSucceeds(
    aliceDb
      .collection("conversations")
      .doc(CONV_ID)
      .collection("attachments")
      .doc("att_1")
      .collection("chunks")
      .doc("chunk_0")
      .set({
        senderUid: ALICE,
        memberUids: [ALICE, BOB],
        chunkIndex: 0,
        totalChunks: 1,
        ciphertextBase64: "Y2h1bms=",
        ivBase64: SAMPLE_IV,
        createdAt: pastDate(100),
      })
  );
});

test("User devices are strictly owner-only", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const bobDb = testEnv.authenticatedContext(BOB).firestore();
  const now = pastDate(1000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE).collection("devices").doc("dev_1").set({
      userId: ALICE,
      deviceName: "Pixel 8",
      platform: "android",
      appVersion: "1.0",
      publicKeyFingerprint: SAMPLE_FP,
      lastActiveAt: now,
      createdAt: now,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE).collection("devices").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE).collection("devices").get()
  );
});
