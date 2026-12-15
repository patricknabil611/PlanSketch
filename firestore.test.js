const { test, before, after, beforeEach } = require("node:test");
const { readFileSync } = require("node:fs");
const {
  initializeTestEnvironment,
  assertSucceeds,
  assertFails,
} = require("@firebase/rules-unit-testing");

const PROJECT_ID = "plansket-rules-test";
const DB_ID = "ai-studio-android-plansket-013eef93-5fbe-4672-af97-95220b3c69e4";

let testEnv;

function makeProject(overrides = {}) {
  const now = new Date();
  return {
    ownerId: "owner-uid",
    ownerEmail: "owner@example.com",
    ownerName: "Owner Architect",
    name: "Sunny Loft 2B",
    createdAt: now,
    updatedAt: now,
    members: {
      "editor-uid": "editor",
      "viewer-uid": "viewer",
    },
    memberUids: ["owner-uid", "editor-uid", "viewer-uid"],
    memberEmails: [
      "owner@example.com",
      "editor@example.com",
      "viewer@example.com",
      "invited@example.com",
    ],
    pendingRoles: {
      "editor@example.com": "editor",
      "viewer@example.com": "viewer",
      "invited@example.com": "viewer",
    },
    memberProfiles: {
      "owner-uid": {
        displayName: "Owner Architect",
        email: "owner@example.com",
        photoUrl: "",
        role: "owner",
      },
      "editor-uid": {
        displayName: "Editor Sam",
        email: "editor@example.com",
        photoUrl: "",
        role: "editor",
      },
      "viewer-uid": {
        displayName: "Viewer Alex",
        email: "viewer@example.com",
        photoUrl: "",
        role: "viewer",
      },
      "invited@example.com": {
        displayName: "invited",
        email: "invited@example.com",
        photoUrl: "",
        role: "viewer",
      },
    },
    settings: { unitSystem: "M", gridSizeMm: 100.0 },
    walls: [{ id: "w1", startX: 0, startY: 0, endX: 4000, endY: 0, updatedAtMs: 1000 }],
    openings: [],
    furniture: [],
    rooms: [],
    labels: [],
    freehandNotes: [],
    dimensions: [],
    deletedObjectIds: {},
    ...overrides,
  };
}

before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      host: "127.0.0.1",
      port: 8085,
      rules: readFileSync("firestore.rules", "utf8"),
    },
  });
});

beforeEach(async () => {
  await testEnv.clearFirestore();
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore(DB_ID);
    await db.collection("projects").doc("proj-1").set(makeProject());
  });
});

after(async () => {
  await testEnv.cleanup();
});

test("Unauthenticated users are denied get, list, create, update, delete", async () => {
  const db = testEnv.unauthenticatedContext().firestore(DB_ID);
  await assertFails(db.collection("projects").doc("proj-1").get());
  await assertFails(db.collection("projects").where("ownerId", "==", "owner-uid").get());
  await assertFails(db.collection("projects").doc("proj-new").set(makeProject()));
  await assertFails(db.collection("projects").doc("proj-1").update({ name: "Hacked" }));
  await assertFails(db.collection("projects").doc("proj-1").delete());
});

test("Outsiders cannot read, list, update, or delete projects", async () => {
  const db = testEnv
    .authenticatedContext("stranger-uid", {
      email: "stranger@example.com",
      email_verified: true,
    })
    .firestore(DB_ID);

  await assertFails(db.collection("projects").doc("proj-1").get());
  await assertFails(db.collection("projects").get());
  await assertFails(db.collection("projects").doc("proj-1").update({ name: "Hijack" }));
  await assertFails(db.collection("projects").doc("proj-1").delete());
});

test("Unverified email cannot spoof a member email to read or claim", async () => {
  const db = testEnv
    .authenticatedContext("spoof-uid", {
      email: "invited@example.com",
      email_verified: false,
    })
    .firestore(DB_ID);

  await assertFails(db.collection("projects").doc("proj-1").get());
  await assertFails(
    db.collection("projects").where("memberEmails", "array-contains", "invited@example.com").get()
  );
});

test("Owner can create, read, list owned plans, edit plan, share, and delete", async () => {
  const db = testEnv
    .authenticatedContext("owner-uid", {
      email: "owner@example.com",
      email_verified: true,
    })
    .firestore(DB_ID);

  await assertSucceeds(db.collection("projects").doc("proj-1").get());
  await assertSucceeds(db.collection("projects").where("ownerId", "==", "owner-uid").get());

  // Create new project
  await assertSucceeds(
    db.collection("projects").doc("proj-2").set(
      makeProject({
        name: "Studio Plan",
        members: {},
        memberUids: ["owner-uid"],
        memberEmails: ["owner@example.com"],
        pendingRoles: {},
      })
    )
  );

  // Owner updates plan & shares with new collaborator
  await assertSucceeds(
    db.collection("projects").doc("proj-1").update({
      name: "Sunny Loft Updated",
      memberEmails: [
        "owner@example.com",
        "editor@example.com",
        "viewer@example.com",
        "invited@example.com",
        "newcollab@example.com",
      ],
      pendingRoles: {
        "editor@example.com": "editor",
        "viewer@example.com": "viewer",
        "invited@example.com": "viewer",
        "newcollab@example.com": "editor",
      },
      updatedAt: new Date(),
    })
  );

  // Owner cannot mutate createdAt or ownerId
  await assertFails(
    db.collection("projects").doc("proj-1").update({
      ownerId: "someone-else",
      updatedAt: new Date(),
    })
  );
  await assertFails(
    db.collection("projects").doc("proj-1").update({
      createdAt: new Date(Date.now() - 100000),
      updatedAt: new Date(),
    })
  );

  // Owner can delete
  await assertSucceeds(db.collection("projects").doc("proj-1").delete());
});

test("Editor can read and edit plan data, but CANNOT share or delete", async () => {
  const db = testEnv
    .authenticatedContext("editor-uid", {
      email: "editor@example.com",
      email_verified: true,
    })
    .firestore(DB_ID);

  await assertSucceeds(db.collection("projects").doc("proj-1").get());
  await assertSucceeds(
    db.collection("projects").where("memberEmails", "array-contains", "editor@example.com").get()
  );

  // Allowed: edit plan geometry
  await assertSucceeds(
    db.collection("projects").doc("proj-1").update({
      walls: [
        { id: "w1", startX: 0, startY: 0, endX: 4000, endY: 0, updatedAtMs: 1000 },
        { id: "w2", startX: 4000, startY: 0, endX: 4000, endY: 3000, updatedAtMs: 2000 },
      ],
      updatedAt: new Date(),
    })
  );

  // Denied: editor tries to share with someone else
  await assertFails(
    db.collection("projects").doc("proj-1").update({
      memberEmails: ["owner@example.com", "editor@example.com", "hacker@example.com"],
      updatedAt: new Date(),
    })
  );

  // Denied: editor tries to delete project
  await assertFails(db.collection("projects").doc("proj-1").delete());
});

test("Viewer can read and list shared projects, but CANNOT write, share, or delete", async () => {
  const db = testEnv
    .authenticatedContext("viewer-uid", {
      email: "viewer@example.com",
      email_verified: true,
    })
    .firestore(DB_ID);

  await assertSucceeds(db.collection("projects").doc("proj-1").get());
  await assertSucceeds(
    db.collection("projects").where("memberEmails", "array-contains", "viewer@example.com").get()
  );

  await assertFails(
    db.collection("projects").doc("proj-1").update({
      name: "Viewer Rename Attempt",
      updatedAt: new Date(),
    })
  );
  await assertFails(db.collection("projects").doc("proj-1").delete());
});

test("Email-invited collaborator can read, claim own UID with assigned role, but cannot escalate role", async () => {
  const db = testEnv
    .authenticatedContext("invited-uid", {
      email: "invited@example.com",
      email_verified: true,
    })
    .firestore(DB_ID);

  await assertSucceeds(db.collection("projects").doc("proj-1").get());
  await assertSucceeds(
    db.collection("projects").where("memberEmails", "array-contains", "invited@example.com").get()
  );

  // Denied: trying to claim as 'editor' when pendingRoles says 'viewer'
  await assertFails(
    db.collection("projects").doc("proj-1").update({
      members: {
        "editor-uid": "editor",
        "viewer-uid": "viewer",
        "invited-uid": "editor",
      },
      memberUids: ["owner-uid", "editor-uid", "viewer-uid", "invited-uid"],
      updatedAt: new Date(),
    })
  );

  // Allowed: claim with exact assigned role 'viewer'
  await assertSucceeds(
    db.collection("projects").doc("proj-1").update({
      members: {
        "editor-uid": "editor",
        "viewer-uid": "viewer",
        "invited-uid": "viewer",
      },
      memberUids: ["owner-uid", "editor-uid", "viewer-uid", "invited-uid"],
      updatedAt: new Date(),
    })
  );
});

test("Schema validation rejects ghost fields, invalid IDs, and future timestamps", async () => {
  const db = testEnv
    .authenticatedContext("owner-uid", {
      email: "owner@example.com",
      email_verified: true,
    })
    .firestore(DB_ID);

  // Ghost field rejected
  await assertFails(
    db.collection("projects").doc("proj-ghost").set({
      ...makeProject(),
      extraField: "sneaky",
    })
  );

  // Future timestamp rejected
  await assertFails(
    db.collection("projects").doc("proj-future").set(
      makeProject({
        updatedAt: new Date(Date.now() + 3600 * 1000),
      })
    )
  );

  // Invalid characters in project ID rejected
  await assertFails(db.collection("projects").doc("bad id!@#").set(makeProject()));

  // Default deny on unknown collection
  await assertFails(db.collection("secrets").doc("s1").set({ key: "value" }));
});

test("Removed user with stale pendingRoles cannot edit when absent from memberEmails", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const adminDb = ctx.firestore(DB_ID);
    await adminDb.collection("projects").doc("proj-stale").set(
      makeProject({
        memberEmails: ["owner@example.com"],
        pendingRoles: { "former@example.com": "editor" },
      })
    );
  });

  const formerDb = testEnv
    .authenticatedContext("former-uid", {
      email: "former@example.com",
      email_verified: true,
    })
    .firestore(DB_ID);

  await assertFails(
    formerDb.collection("projects").doc("proj-stale").update({
      name: "Unauthorized Edit",
      updatedAt: new Date(),
    })
  );
});

test("Invite claim rejects third-party UID injection and profile role spoofing", async () => {
  const invitedDb = testEnv
    .authenticatedContext("invited-uid", {
      email: "invited@example.com",
      email_verified: true,
    })
    .firestore(DB_ID);

  // Denied: injecting another UID alongside own UID
  await assertFails(
    invitedDb.collection("projects").doc("proj-1").update({
      members: {
        "editor-uid": "editor",
        "viewer-uid": "viewer",
        "invited-uid": "viewer",
      },
      memberUids: ["owner-uid", "editor-uid", "viewer-uid", "invited-uid", "attacker-uid"],
      updatedAt: new Date(),
    })
  );

  // Denied: spoofing memberProfiles[uid].role as 'owner' when pendingRoles is 'viewer'
  await assertFails(
    invitedDb.collection("projects").doc("proj-1").update({
      members: {
        "editor-uid": "editor",
        "viewer-uid": "viewer",
        "invited-uid": "viewer",
      },
      memberUids: ["owner-uid", "editor-uid", "viewer-uid", "invited-uid"],
      memberProfiles: {
        "owner-uid": { displayName: "Owner Architect", email: "owner@example.com", photoUrl: "", role: "owner" },
        "editor-uid": { displayName: "Editor Sam", email: "editor@example.com", photoUrl: "", role: "editor" },
        "viewer-uid": { displayName: "Viewer Alex", email: "viewer@example.com", photoUrl: "", role: "viewer" },
        "invited-uid": { displayName: "Invited", email: "invited@example.com", photoUrl: "", role: "owner" },
      },
      updatedAt: new Date(),
    })
  );
});

