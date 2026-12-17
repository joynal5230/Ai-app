const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_creator_123";
const BOB_UID = "bob_creator_456";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validProjectPayload(uid, overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    userId: uid,
    title: "3 Lighting Mistakes Creators Make",
    topic: "Fix flat webcam lighting using a single desk lamp",
    platform: "YOUTUBE_SHORTS",
    tone: "EDUCATIONAL",
    status: "IDEA",
    hook: "Stop filming in overhead room light — do this 10-second desk trick instead.",
    script: "Beat 1: Show bad overhead shadow. Beat 2: Switch to 45-degree warm key light.",
    caption: "Your lighting matters more than your camera sensor.",
    hashtags: ["#CreatorTips", "#VideoLighting", "#YouTubeShorts"],
    cta: "Save this for your next shoot.",
    thumbnailFeedback: "",
    pinned: false,
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function validBrandVoicePayload(uid, overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    userId: uid,
    niche: "Tech & Productivity Creators",
    audience: "Solo video creators and indie founders",
    voiceStyle: "Crisp, practical, zero-fluff studio storytelling",
    defaultPlatform: "YOUTUBE_SHORTS",
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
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

test("Unauthenticated user cannot read or write creator projects or brand voice", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("projects").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("projects")
      .doc("proj_1")
      .set(validProjectPayload(ALICE_UID))
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("brandVoice")
      .doc("default")
      .set(validBrandVoicePayload(ALICE_UID))
  );
});

test("Owner can create, list, partially update, and delete CreatorProject", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const projectRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("projects")
    .doc("proj_1");

  await assertSucceeds(projectRef.set(validProjectPayload(ALICE_UID)));
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("projects").get()
  );

  // Quick pin & status toggle
  await assertSucceeds(
    projectRef.update({
      status: "READY",
      pinned: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Full content update preserving createdAt & userId
  await assertSucceeds(
    projectRef.update({
      title: "3 Studio Lighting Upgrades",
      hook: "Wait until you see the before-and-after at second 4.",
      updatedAt: new Date(Date.now() - 300),
    })
  );

  // Reject ghost field
  await assertFails(
    projectRef.update({
      isVerified: true,
      updatedAt: new Date(Date.now() - 200),
    })
  );

  // Reject immutable createdAt mutation
  await assertFails(
    projectRef.update({
      createdAt: new Date(Date.now() - 100),
      updatedAt: new Date(Date.now() - 100),
    })
  );

  // Reject @DocumentId `id` field on create
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("projects")
      .doc("proj_with_id")
      .set({
        id: "proj_with_id",
        ...validProjectPayload(ALICE_UID),
      })
  );

  await assertSucceeds(projectRef.delete());
});

test("Cross-user isolation blocks Bob from Alice's projects and brand voice", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const adminDb = context.firestore();
    await adminDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("projects")
      .doc("alice_proj")
      .set(validProjectPayload(ALICE_UID));
    await adminDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("brandVoice")
      .doc("default")
      .set(validBrandVoicePayload(ALICE_UID));
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("projects").get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("projects")
      .doc("alice_proj")
      .get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("projects")
      .doc("alice_proj")
      .update({ title: "Hijacked", updatedAt: new Date(Date.now() - 500) })
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("brandVoice")
      .doc("default")
      .get()
  );
});

test("Schema validation rejects invalid enums, future timestamps, and oversized hashtags", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const projects = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("projects");

  await assertFails(
    projects
      .doc("bad_platform")
      .set(validProjectPayload(ALICE_UID, { platform: "MYSPACE" }))
  );
  await assertFails(
    projects
      .doc("future_ts")
      .set(
        validProjectPayload(ALICE_UID, {
          createdAt: new Date(Date.now() + 60000),
        })
      )
  );
  await assertFails(
    projects
      .doc("too_many_tags")
      .set(
        validProjectPayload(ALICE_UID, {
          hashtags: Array.from({ length: 16 }, (_, i) => `#tag${i}`),
        })
      )
  );
});

test("Owner can create and update BrandVoiceProfile", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const voiceRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("brandVoice")
    .doc("default");

  await assertSucceeds(voiceRef.set(validBrandVoicePayload(ALICE_UID)));
  await assertSucceeds(
    voiceRef.update({
      niche: "AI Filmmaking & Short-Form Video",
      defaultPlatform: "TIKTOK",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});
