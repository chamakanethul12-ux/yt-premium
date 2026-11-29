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

test("Unauthenticated user cannot read or write profiles or saved videos", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("saved_videos").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .set({
        userId: ALICE_UID,
        displayName: "Alice",
        youtubeConnected: false,
        createdAt: new Date(Date.now() - 1000),
        updatedAt: new Date(Date.now() - 1000),
      })
  );
});

test("Authenticated owner can create and partially update UserProfile", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      youtubeConnected: false,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      youtubeConnected: true,
      youtubeChannelTitle: "Alice Studio",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject immutable createdAt modification
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject unknown ghost field
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Authenticated user cannot read or write another user's profile or saved videos", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await db.collection("users").doc(BOB_UID).set({
      userId: BOB_UID,
      displayName: "Bob",
      youtubeConnected: true,
      createdAt: new Date(Date.now() - 10000),
      updatedAt: new Date(Date.now() - 10000),
    });
    await db
      .collection("users")
      .doc(BOB_UID)
      .collection("saved_videos")
      .doc("dQw4w9WgXcQ")
      .set({
        userId: BOB_UID,
        videoId: "dQw4w9WgXcQ",
        title: "Bob Video",
        channelTitle: "Bob Channel",
        thumbnailUrl: "https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg",
        durationFormatted: "3:33",
        bucket: "QUEUE",
        createdAt: new Date(Date.now() - 10000),
        updatedAt: new Date(Date.now() - 10000),
      });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(aliceDb.collection("users").doc(BOB_UID).get());
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).collection("saved_videos").get()
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(BOB_UID)
      .collection("saved_videos")
      .doc("dQw4w9WgXcQ")
      .delete()
  );
});

test("Authenticated owner can create, list, update bucket, and delete SavedVideo", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);
  const savedCol = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("saved_videos");

  await assertSucceeds(
    savedCol.doc("aqz-KE-bpKQ").set({
      userId: ALICE_UID,
      videoId: "aqz-KE-bpKQ",
      title: "Big Buck Bunny",
      channelTitle: "Blender Foundation",
      thumbnailUrl: "https://i.ytimg.com/vi/aqz-KE-bpKQ/hqdefault.jpg",
      durationFormatted: "9:56",
      bucket: "QUEUE",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(savedCol.get());

  await assertSucceeds(
    savedCol.doc("aqz-KE-bpKQ").update({
      bucket: "HISTORY",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject invalid bucket enum
  await assertFails(
    savedCol.doc("aqz-KE-bpKQ").update({
      bucket: "INVALID_BUCKET",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject redundant @DocumentId 'id' field in document payload
  await assertFails(
    savedCol.doc("otherVideo11").set({
      id: "otherVideo11",
      userId: ALICE_UID,
      videoId: "otherVideo11",
      title: "Extra ID",
      channelTitle: "Channel",
      thumbnailUrl: "https://i.ytimg.com/vi/otherVideo11/hqdefault.jpg",
      durationFormatted: "1:00",
      bucket: "QUEUE",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(savedCol.doc("aqz-KE-bpKQ").delete());
});
