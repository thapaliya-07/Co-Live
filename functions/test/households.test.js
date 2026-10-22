"use strict";

const {test, before, beforeEach, after} = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const {initializeApp, deleteApp} = require("firebase-admin/app");
const {getFirestore} = require("firebase-admin/firestore");
const {initializeTestEnvironment, assertFails, assertSucceeds} = require("@firebase/rules-unit-testing");
const {doc, getDoc, setDoc, updateDoc, getDocs, collection, deleteDoc} = require("firebase/firestore");
const service = require("../household-service");

const projectId = "demo-co-live";
let app;
let db;
let rules;
const admin = {uid: "admin-user", email: "admin@example.test"};
const alice = {uid: "alice-user", email: "alice@example.test"};
const bob = {uid: "bob-user", email: "bob@example.test"};
const make = () => service.createHousehold(db, admin, {name: "Our Home", address: "42 Shared Street"});
const codeFor = async (id) => (await db.doc("households/" + id).get()).get("inviteCode");

// Supply the membership identifier a client reads from its own user document.
async function leave(identity, data) {
  if (!identity || !data || typeof data !== "object" || Array.isArray(data)) {
    return service.leaveHousehold(db, identity, data);
  }
  const user = await db.doc("users/" + identity.uid).get();
  return service.leaveHousehold(db, identity, {
    membershipId: user.get("membershipId") || require("node:crypto").randomUUID(), ...data
  });
}

test("a delayed leave cannot remove a new membership in the same household", async () => {
  const {householdId} = await make();
  const inviteCode = await codeFor(householdId);
  const oldMembership = await service.joinHousehold(db, alice, {inviteCode});
  await leave(alice, oldMembership);
  const newMembership = await service.joinHousehold(db, alice, {inviteCode});
  await assert.rejects(service.leaveHousehold(db, alice, {householdId}), {code: "invalid-argument"});
  assert.notEqual(oldMembership.membershipId, newMembership.membershipId);
  await assert.rejects(leave(alice, oldMembership), {code: "failed-precondition"});
  assert.equal((await db.doc("users/" + alice.uid).get()).get("membershipId"), newMembership.membershipId);
  assert.equal((await db.doc("households/" + householdId).get()).get("memberCount"), 2);
});

test("a different user's membership identifier cannot authorize a leave", async () => {
  const owner = await make();
  await service.joinHousehold(db, alice, {inviteCode: await codeFor(owner.householdId)});
  await assert.rejects(service.leaveHousehold(db, alice, owner), {code: "failed-precondition"});
  assert.equal((await db.doc("households/" + owner.householdId).get()).get("memberCount"), 2);
});

test("invite collision retries without overwriting another household", async (t) => {
  const crypto = require("node:crypto");
  const originalRandom = crypto.randomBytes;
  const {householdId} = await make();
  const inviteCode = await codeFor(householdId);
  let calls = 0;
  const mocked = t.mock.method(crypto, "randomBytes", (size) => {
    if (size !== 16) return originalRandom(size);
    calls++;
    return calls === 1 ? Buffer.from(inviteCode, "hex") : originalRandom(size);
  });
  try {
    const other = await service.createHousehold(db, alice, {name: "Another home", address: "Other street"});
    assert.notEqual(await codeFor(other.householdId), inviteCode);
    assert.equal((await db.doc("householdInvites/" + inviteCode).get()).get("householdId"), householdId);
    assert.ok(calls >= 2);
  } finally {
    mocked.mock.restore();
  }
});

test("repeated invite collisions abort without partial household creation", async (t) => {
  const crypto = require("node:crypto");
  const originalRandom = crypto.randomBytes;
  const {householdId} = await make();
  const inviteCode = await codeFor(householdId);
  const mocked = t.mock.method(crypto, "randomBytes", (size) =>
    size === 16 ? Buffer.from(inviteCode, "hex") : originalRandom(size));
  try {
    await assert.rejects(service.createHousehold(db, alice, {name: "Other", address: "Other"}),
        {code: "aborted"});
    assert.equal((await db.collection("households").get()).size, 1);
    assert.equal((await db.doc("users/" + alice.uid).get()).exists, false);
  } finally {
    mocked.mock.restore();
  }
});

for (const size of [2, 3, 5]) {
  test("admin transfer with " + size + " members keeps exactly one admin", async () => {
    // This owner sorts after all successors, exercising the limit(2) query when
    // the departing admin does not appear in its results.
    const owner = {uid: "z-owner", email: "owner@example.test"};
    const {householdId} = await service.createHousehold(db, owner, {name: "Home", address: "Street"});
    const inviteCode = await codeFor(householdId);
    for (let i = 0; i < size - 1; i++) {
      await service.joinHousehold(db, {uid: "member-" + i, email: "member" + i + "@example.test"}, {inviteCode});
    }
    await leave(owner, {householdId});
    const house = await db.doc("households/" + householdId).get();
    const members = await house.ref.collection("members").get();
    assert.equal(house.get("memberCount"), size - 1);
    assert.equal(members.size, size - 1);
    assert.equal(house.get("adminUid"), "member-0");
    assert.equal(members.docs.filter((m) => m.get("role") === "admin").length, 1);
    assert.equal(house.get("status"), size === 2 ? "Waiting for Members" : "Active");
    assert.equal((await db.doc("householdInvites/" + inviteCode).get()).get("householdId"), householdId);
  });
}

test("simultaneous joins into different households cannot create cross-household membership", async () => {
  const first = await make();
  const second = await service.createHousehold(db, bob, {name: "Other", address: "Other"});
  const results = await Promise.allSettled([
    service.joinHousehold(db, alice, {inviteCode: await codeFor(first.householdId)}),
    service.joinHousehold(db, alice, {inviteCode: await codeFor(second.householdId)})
  ]);
  assert.equal(results.filter((r) => r.status === "fulfilled").length, 1);
  assert.equal(results.find((r) => r.status === "rejected").reason.code, "already-exists");
  const houses = await db.collection("households").get();
  assert.equal(houses.docs.reduce((sum, house) => sum + house.get("memberCount"), 0), 3);
  const pointer = (await db.doc("users/" + alice.uid).get()).get("householdId");
  for (const id of [first.householdId, second.householdId]) {
    assert.equal((await db.doc("households/" + id + "/members/" + alice.uid).get()).exists, id === pointer);
  }
});

test("concurrent creation for the same UID creates exactly one complete household", async () => {
  const results = await Promise.allSettled([make(), make()]);
  assert.equal(results.filter((r) => r.status === "fulfilled").length, 1);
  assert.equal((await db.collection("households").get()).size, 1);
  assert.equal((await db.collection("householdInvites").get()).size, 1);
});

test("simultaneous member departures archive once without losing retained data", async () => {
  const {householdId} = await make();
  const inviteCode = await codeFor(householdId);
  await service.joinHousehold(db, alice, {inviteCode});
  await service.joinHousehold(db, bob, {inviteCode});
  const house = db.doc("households/" + householdId);
  await house.update({retainedData: "keep"});
  await Promise.all([admin, alice, bob].map((identity) =>
    leave(identity, {householdId})));
  const archived = await house.get();
  assert.equal(archived.get("memberCount"), 0);
  assert.equal(archived.get("status"), "Archived");
  assert.equal(archived.get("adminUid"), null);
  assert.equal(archived.get("retainedData"), "keep");
  assert.equal((await house.collection("members").get()).size, 0);
  assert.equal((await db.doc("householdInvites/" + inviteCode).get()).exists, false);
});

test("last-member departure racing with join serializes to a valid state", async () => {
  const {householdId} = await make();
  const inviteCode = await codeFor(householdId);
  const results = await Promise.allSettled([
    leave(admin, {householdId}),
    service.joinHousehold(db, alice, {inviteCode})
  ]);
  assert.equal(results[0].status, "fulfilled");
  const house = await db.doc("households/" + householdId).get();
  const members = await house.ref.collection("members").get();
  assert.equal(house.get("memberCount"), members.size);
  if (results[1].status === "fulfilled") {
    assert.equal(house.get("memberCount"), 1);
    assert.equal(house.get("status"), "Waiting for Members");
    assert.equal(house.get("adminUid"), alice.uid);
    assert.equal(members.docs[0].get("role"), "admin");
  } else {
    assert.equal(results[1].reason.code, "not-found");
    assert.equal(house.get("memberCount"), 0);
    assert.equal(house.get("status"), "Archived");
  }
});

test("a delayed leave for an old household cannot remove a new membership", async () => {
  const old = await make();
  await leave(admin, old);
  const current = await service.createHousehold(db, admin, {name: "New home", address: "New street"});
  await assert.rejects(leave(admin, old), {code: "failed-precondition"});
  assert.equal((await db.doc("users/" + admin.uid).get()).get("householdId"), current.householdId);
  assert.equal((await db.doc("households/" + current.householdId).get()).get("memberCount"), 1);
});

test("incorrect stored counts and admin records fail closed without partial writes", async () => {
  const {householdId} = await make();
  const inviteCode = await codeFor(householdId);
  await service.joinHousehold(db, alice, {inviteCode});
  const house = db.doc("households/" + householdId);
  await house.update({memberCount: 1, status: "Waiting for Members"});
  await assert.rejects(leave(admin, {householdId}), {code: "failed-precondition"});
  await assert.rejects(service.joinHousehold(db, bob, {inviteCode}), {code: "failed-precondition"});
  assert.equal((await house.collection("members").get()).size, 2);
  assert.equal((await db.doc("householdInvites/" + inviteCode).get()).exists, true);
  await house.update({memberCount: 2, status: "Active"});
  await house.collection("members").doc(alice.uid).update({role: "admin"});
  await assert.rejects(leave(admin, {householdId}), {code: "failed-precondition"});
  await house.collection("members").doc(alice.uid).update({role: "member"});
  await db.doc("users/" + alice.uid).update({householdId: "different-household"});
  await assert.rejects(leave(admin, {householdId}), {code: "failed-precondition"});
  assert.equal((await house.get()).get("adminUid"), admin.uid);
});

test("malformed payloads and missing leave target are clear validation failures", async () => {
  for (const data of [null, undefined, [], 42, "text"]) {
    await assert.rejects(service.createHousehold(db, admin, data), {code: "invalid-argument"});
    await assert.rejects(service.joinHousehold(db, admin, data), {code: "invalid-argument"});
    await assert.rejects(leave(admin, data), {code: "invalid-argument"});
  }
  for (const householdId of [undefined, "", "../households", "a/b"]) {
    await assert.rejects(leave(admin, {householdId}), {code: "invalid-argument"});
  }
});


before(async () => {
  if (!process.env.FIRESTORE_EMULATOR_HOST) {
    throw new Error("Tests require the local Firestore emulator; never run against production.");
  }
  app = initializeApp({projectId}, "household-tests");
  db = getFirestore(app);
  rules = await initializeTestEnvironment({projectId, firestore: {
    rules: fs.readFileSync(path.join(__dirname, "../../firestore.rules"), "utf8")
  }});
});
beforeEach(async () => rules.clearFirestore());
after(async () => {
  if (rules) await rules.cleanup();
  if (app) await deleteApp(app);
});

test("create initializes admin, server timestamp, invite and user pointer atomically", async () => {
  await db.doc("users/" + admin.uid).set({name: "Preserved Name", phone: "1234567890"});
  const {householdId} = await make();
  const house = (await db.doc("households/" + householdId).get()).data();
  assert.equal(house.memberCount, 1);
  assert.equal(house.status, "Waiting for Members");
  assert.equal(house.adminUid, admin.uid);
  assert.ok(house.createdDate.toDate() instanceof Date);
  assert.match(house.inviteCode, /^[A-F0-9]{32}$/);
  assert.equal((await db.doc("householdInvites/" + house.inviteCode).get()).get("householdId"), householdId);
  const user = (await db.doc("users/" + admin.uid).get()).data();
  assert.equal(user.householdId, householdId);
  assert.equal(user.name, "Preserved Name");
  assert.equal(user.phone, "1234567890");
  assert.equal((await db.doc("households/" + householdId + "/members/" + admin.uid).get()).get("role"), "admin");
  await assert.rejects(make(), {code: "already-exists"});
  assert.equal((await db.collection("households").get()).size, 1);
});

test("join validates code and prevents duplicate or cross-household membership", async () => {
  const {householdId} = await make();
  const code = await codeFor(householdId);
  await assert.rejects(service.joinHousehold(db, alice, {inviteCode: "bad"}), {code: "invalid-argument"});
  await assert.rejects(service.joinHousehold(db, alice, {inviteCode: "0".repeat(32)}), {code: "not-found"});
  await service.joinHousehold(db, alice, {inviteCode: code.toLowerCase(), role: "admin", uid: admin.uid});
  assert.equal((await db.doc("households/" + householdId).get()).get("status"), "Active");
  assert.equal((await db.doc("households/" + householdId + "/members/" + alice.uid).get()).get("role"), "member");
  await assert.rejects(service.joinHousehold(db, alice, {inviteCode: code}), {code: "already-exists"});
  await assert.rejects(service.createHousehold(db, alice, {name: "Other", address: "Other"}), {code: "already-exists"});
  assert.equal((await db.doc("households/" + householdId).get()).get("memberCount"), 2);
});

test("concurrent joins and duplicate requests keep exact member count", async () => {
  const {householdId} = await make();
  const inviteCode = await codeFor(householdId);
  await Promise.all([service.joinHousehold(db, alice, {inviteCode}), service.joinHousehold(db, bob, {inviteCode})]);
  const carol = {uid: "carol-user", email: "carol@example.test"};
  const duplicate = await Promise.allSettled([
    service.joinHousehold(db, carol, {inviteCode}), service.joinHousehold(db, carol, {inviteCode})
  ]);
  assert.equal(duplicate.filter((result) => result.status === "fulfilled").length, 1);
  const house = await db.doc("households/" + householdId).get();
  assert.equal(house.get("memberCount"), 4);
  assert.equal((await house.ref.collection("members").get()).size, 4);
});

test("member leaves, admin transfers, final leave archives and revokes invite without data loss", async () => {
  const {householdId} = await make();
  const inviteCode = await codeFor(householdId);
  const house = db.doc("households/" + householdId);
  await house.update({retainedData: "preserve me"});
  await service.joinHousehold(db, alice, {inviteCode});
  await service.joinHousehold(db, bob, {inviteCode});
  await leave(bob, {householdId});
  assert.equal((await house.get()).get("memberCount"), 2);
  await leave(admin, {householdId});
  assert.equal((await house.get()).get("adminUid"), alice.uid);
  assert.equal((await house.get()).get("status"), "Waiting for Members");
  assert.equal((await house.collection("members").doc(alice.uid).get()).get("role"), "admin");
  assert.equal((await db.doc("users/" + admin.uid).get()).get("householdId"), null);
  await leave(alice, {householdId});
  const archived = await house.get();
  assert.equal(archived.get("memberCount"), 0);
  assert.equal(archived.get("status"), "Archived");
  assert.equal(archived.get("adminUid"), null);
  assert.equal(archived.get("retainedData"), "preserve me");
  assert.equal((await db.doc("householdInvites/" + inviteCode).get()).exists, false);
  await assert.rejects(service.joinHousehold(db, bob, {inviteCode}), {code: "not-found"});
  await leave(alice, {householdId});
  assert.equal((await house.get()).get("memberCount"), 0);
});

test("concurrent admin departure and join preserves ownership and counts", async () => {
  const {householdId} = await make();
  const inviteCode = await codeFor(householdId);
  await service.joinHousehold(db, alice, {inviteCode});
  await Promise.all([leave(admin, {householdId}), service.joinHousehold(db, bob, {inviteCode})]);
  const house = await db.doc("households/" + householdId).get();
  const members = await house.ref.collection("members").get();
  assert.equal(house.get("memberCount"), members.size);
  assert.equal(members.size, 2);
  assert.equal(members.docs.filter((m) => m.get("role") === "admin").length, 1);
  assert.equal((await house.ref.collection("members").doc(house.get("adminUid")).get()).get("role"), "admin");
});

test("invalid inputs and unauthenticated service calls do not create data", async () => {
  await assert.rejects(service.createHousehold(db, null, {name: "X", address: "Y"}), {code: "unauthenticated"});
  await assert.rejects(service.createHousehold(db, admin, {name: "", address: "Y"}), {code: "invalid-argument"});
  await assert.rejects(service.createHousehold(db, admin, {name: "X", address: "a".repeat(301)}), {code: "invalid-argument"});
  await assert.rejects(service.joinHousehold(db, null, {inviteCode: "0".repeat(32)}), {code: "unauthenticated"});
  await assert.rejects(leave(null), {code: "unauthenticated"});
  assert.equal((await db.collection("households").get()).size, 0);
});

test("rules deny outsiders, invite probing, self-promotion and direct writes even by admin", async () => {
  const {householdId} = await make();
  const inviteCode = await codeFor(householdId);
  await service.joinHousehold(db, alice, {inviteCode});
  const owner = rules.authenticatedContext(admin.uid).firestore();
  const member = rules.authenticatedContext(alice.uid).firestore();
  const outsider = rules.authenticatedContext("outsider").firestore();
  const anonymous = rules.unauthenticatedContext().firestore();
  const housePath = "households/" + householdId;
  await assertSucceeds(getDoc(doc(owner, housePath)));
  await assertSucceeds(getDocs(collection(member, housePath + "/members")));
  await assertSucceeds(getDoc(doc(member, "users/" + alice.uid)));
  await assertFails(getDoc(doc(outsider, housePath)));
  await assertFails(getDoc(doc(anonymous, housePath)));
  await assertFails(getDocs(collection(outsider, housePath + "/members")));
  await assertFails(getDoc(doc(member, "users/" + admin.uid)));
  await assertFails(getDocs(collection(owner, "households")));
  await assertFails(getDoc(doc(owner, "householdInvites/" + inviteCode)));
  await assertFails(setDoc(doc(outsider, "users/outsider"), {householdId}));
  await assertFails(setDoc(doc(outsider, housePath + "/members/outsider"), {role: "admin"}));
  await assertFails(updateDoc(doc(member, housePath + "/members/" + alice.uid), {role: "admin"}));
  await assertFails(updateDoc(doc(owner, housePath), {memberCount: 999}));
  await assertFails(deleteDoc(doc(owner, housePath)));
  await leave(alice, {householdId});
  await assertFails(getDoc(doc(member, housePath)));
});
