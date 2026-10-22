"use strict";
const {test, before, beforeEach, after} = require("node:test");
const assert = require("node:assert/strict");
const {randomBytes, randomUUID} = require("node:crypto");
const fs = require("node:fs");
const path = require("node:path");
const {initializeTestEnvironment, assertSucceeds, assertFails} = require("@firebase/rules-unit-testing");
const {doc, collection, getDoc, getDocs, setDoc, updateDoc, deleteDoc, writeBatch,
  runTransaction, serverTimestamp, query, where, documentId, Timestamp, onSnapshot} = require("firebase/firestore");

const projectId = "demo-co-live-spark";
let env;
const code = () => randomBytes(32).toString("hex").toUpperCase();
function client(uid) {
  return {uid, email: uid + "@example.test",
    db: env.authenticatedContext(uid, {email: uid + "@example.test"}).firestore()};
}
const userData = (c, h, mid) => ({uid: c.uid, householdId: h, membershipId: mid, updatedAt: serverTimestamp()});
const memberData = (c, mid, inviteCode) => ({uid: c.uid, email: c.email, membershipId: mid,
  inviteCode, joinDate: serverTimestamp()});
const houseData = (c, inviteCode) => ({name: "Home", address: "Shared Street",
  creatorUid: c.uid, adminUid: c.uid, inviteCode, createdDate: serverTimestamp()});

test("a terminated membership listener can be reattached after same-household rejoin", async () => {
  const owner = client("owner"), alice = client("alice");
  const home = await create(owner);
  await join(alice, home.code);
  const members = collection(alice.db, "households/" + home.h + "/members");
  let unsubscribe = () => {};
  let freshUnsubscribe = () => {};
  let firstTimer;
  let revokedTimer;
  let freshTimer;
  try {
    let onRevoked;
    const revoked = new Promise((resolve) => { onRevoked = resolve; });
    await new Promise((resolve, reject) => {
      firstTimer = setTimeout(() => reject(new Error("Initial listener did not synchronize")), 10000);
      unsubscribe = onSnapshot(members, {includeMetadataChanges: true}, (snapshot) => {
        if (!snapshot.metadata.fromCache && snapshot.size === 2) {
          clearTimeout(firstTimer);
          resolve();
        }
      }, (error) => {
        clearTimeout(firstTimer);
        onRevoked(error);
        reject(error);
      });
    });
    await leave(alice, home.h);
    const timeout = new Promise((resolve) => {
      revokedTimer = setTimeout(() => resolve(null), 10000);
    });
    const error = await Promise.race([revoked, timeout]);
    assert.ok(error, "Revocation must terminate the old listener");
    assert.equal(error.code, "permission-denied");
    await join(alice, home.code);
    await new Promise((resolve, reject) => {
      freshTimer = setTimeout(() => reject(new Error("Fresh listener did not synchronize")), 10000);
      freshUnsubscribe = onSnapshot(members, {includeMetadataChanges: true}, (snapshot) => {
        if (!snapshot.metadata.fromCache && snapshot.size === 2) {
          clearTimeout(freshTimer);
          resolve();
        }
      }, reject);
    });
    await assertState(owner, home.h, 2, owner.uid);
  } finally {
    unsubscribe();
    freshUnsubscribe();
    clearTimeout(firstTimer);
    clearTimeout(revokedTimer);
    clearTimeout(freshTimer);
  }
});

test("Android-style rotate, transfer and leave transactions fit rule access limits", async () => {
  const owner = client("owner"), alice = client("alice");
  const home = await create(owner);
  await join(alice, home.code);
  const replacement = code();
  await assertSucceeds(runTransaction(owner.db, async (tx) => {
    await tx.get(doc(owner.db, "users/owner"));
    await tx.get(doc(owner.db, "households/" + home.h + "/members/owner"));
    await tx.get(doc(owner.db, "households/" + home.h));
    assert.equal((await tx.get(doc(owner.db, "householdInvites/" + replacement))).exists(), false);
    tx.set(doc(owner.db, "householdInvites/" + replacement),
      {householdId: home.h, active: true, createdDate: serverTimestamp()});
    tx.update(doc(owner.db, "households/" + home.h), {inviteCode: replacement});
    tx.update(doc(owner.db, "householdInvites/" + home.code), {active: false});
  }));
  await assertSucceeds(runTransaction(owner.db, async (tx) => {
    await tx.get(doc(owner.db, "users/owner"));
    await tx.get(doc(owner.db, "households/" + home.h + "/members/owner"));
    await tx.get(doc(owner.db, "households/" + home.h));
    await tx.get(doc(owner.db, "households/" + home.h + "/members/alice"));
    tx.update(doc(owner.db, "households/" + home.h), {adminUid: alice.uid});
  }));
  await assertSucceeds(runTransaction(owner.db, async (tx) => {
    const profile = await tx.get(doc(owner.db, "users/owner"));
    const membership = await tx.get(doc(owner.db, "households/" + home.h + "/members/owner"));
    assert.equal(profile.data().membershipId, home.mid);
    assert.equal(membership.data().membershipId, home.mid);
    await tx.get(doc(owner.db, "households/" + home.h));
    tx.delete(doc(owner.db, "households/" + home.h + "/members/owner"));
    tx.set(doc(owner.db, "users/owner"), userData(owner, null, null));
  }));
  await assertState(alice, home.h, 1, alice.uid);
});

test("a free user cannot overwrite or reserve an existing household's invite", async () => {
  const owner = client("owner"), attacker = client("attacker");
  const home = await create(owner);
  await assertFails(create(attacker, {code: home.code}));
  assert.equal((await getDoc(doc(attacker.db, "users/attacker"))).exists(), false);
  assert.equal((await getDoc(doc(owner.db, "householdInvites/" + home.code))).data().householdId, home.h);
  await assertState(owner, home.h, 1, owner.uid);
});

test("creating two households in one batch cannot reuse one user pointer", async () => {
  const c = client("owner"), first = doc(collection(c.db, "households")).id;
  const second = doc(collection(c.db, "households")).id;
  const mid = randomUUID(), firstCode = code(), secondCode = code();
  const b = writeBatch(c.db);
  for (const [h, invitation] of [[first, firstCode], [second, secondCode]]) {
    b.set(doc(c.db, "households/" + h), houseData(c, invitation));
    b.set(doc(c.db, "households/" + h + "/members/" + c.uid), memberData(c, mid, invitation));
    b.set(doc(c.db, "householdInvites/" + invitation), {householdId: h, createdDate: serverTimestamp(), active: true});
  }
  b.set(doc(c.db, "users/" + c.uid), userData(c, first, mid));
  await assertFails(b.commit());
});

test("leaving one household and joining another in the same batch cannot bypass prior membership checks", async () => {
  const owner = client("owner"), alice = client("alice"), bob = client("bob");
  const first = await create(owner), second = await create(bob);
  await join(alice, first.code);
  const mid = randomUUID(), b = writeBatch(alice.db);
  b.delete(doc(alice.db, "households/" + first.h + "/members/alice"));
  b.set(doc(alice.db, "households/" + second.h + "/members/alice"), memberData(alice, mid, second.code));
  b.set(doc(alice.db, "users/alice"), userData(alice, second.h, mid));
  await assertFails(b.commit());
  await assertState(owner, first.h, 2, owner.uid);
  await assertState(bob, second.h, 1, bob.uid);
});

test("concurrent duplicate joins commit exactly one membership", async () => {
  const owner = client("owner"), alice = client("alice");
  const home = await create(owner);
  const results = await Promise.allSettled([join(alice, home.code), join(alice, home.code)]);
  assert.equal(results.filter((r) => r.status === "fulfilled").length, 1);
  await assertState(owner, home.h, 2, owner.uid);
});

test("members cannot forge a role during transfer or alter any other household field", async () => {
  const owner = client("owner"), alice = client("alice");
  const home = await create(owner);
  await join(alice, home.code);
  for (const change of [{adminUid: alice.uid, creatorUid: alice.uid},
      {adminUid: alice.uid, address: "Forged"}, {adminUid: alice.uid, status: "Active"},
      {adminUid: alice.uid, inviteCode: code()}]) {
    await assertFails(updateDoc(doc(owner.db, "households/" + home.h), change));
  }
  const b = writeBatch(owner.db);
  b.update(doc(owner.db, "households/" + home.h), {adminUid: alice.uid});
  b.update(doc(owner.db, "households/" + home.h + "/members/alice"), {role: "admin"});
  await assertFails(b.commit());
});

test("join tokens are bound to their household, not just to any valid invite", async () => {
  const owner = client("owner"), alice = client("alice"), bob = client("bob");
  const first = await create(owner), second = await create(bob);
  await assertFails(forgeJoin(alice, first.h, second.code));
  await assertFails(forgeJoin(alice, second.h, first.code));
});

test("concurrent rotations preserve exactly one usable mapping", async () => {
  const owner = client("owner");
  const home = await create(owner);
  const first = code(), second = code();
  const results = await Promise.allSettled([
    rotate(owner, home.h, home.code, first), rotate(owner, home.h, home.code, second)
  ]);
  assert.equal(results.filter((r) => r.status === "fulfilled").length, 1);
  const current = (await getDoc(doc(owner.db, "households/" + home.h))).data().inviteCode;
  assert.ok([first, second].includes(current));
  assert.equal((await getDoc(doc(owner.db, "householdInvites/" + home.code))).data().active, false);
  for (const candidate of [first, second]) {
    assert.equal((await getDoc(doc(owner.db, "householdInvites/" + candidate))).exists(), candidate === current);
  }
});

test("new admin can rotate, old admin cannot, and no clients can restore a revoked invite", async () => {
  const owner = client("owner"), alice = client("alice");
  const home = await create(owner);
  await join(alice, home.code);
  await updateDoc(doc(owner.db, "households/" + home.h), {adminUid: alice.uid});
  await assertFails(rotate(owner, home.h, home.code));
  const next = await rotate(alice, home.h, home.code);
  await assertFails(setDoc(doc(owner.db, "householdInvites/" + home.code),
    {householdId: home.h, createdDate: serverTimestamp(), active: true}));
  await assertFails(rotate(alice, home.h, next, home.code)); // retired IDs are never reusable
});

test("real Email/Password sessions work with Spark rules and sign-out removes server access", async () => {
  assert.match(process.env.FIREBASE_AUTH_EMULATOR_HOST || "", /^(127\.0\.0\.1|localhost):\d+$/);
  const {initializeApp, deleteApp} = require("firebase/app");
  const {getAuth, connectAuthEmulator, createUserWithEmailAndPassword,
    signInWithEmailAndPassword, signOut} = require("firebase/auth");
  const {getFirestore, connectFirestoreEmulator, getDocFromServer} = require("firebase/firestore");
  const app = initializeApp({projectId, apiKey: "demo-key", authDomain: projectId + ".firebaseapp.com"},
    "spark-auth-smoke");
  const auth = getAuth(app), db = getFirestore(app);
  connectAuthEmulator(auth, "http://" + process.env.FIREBASE_AUTH_EMULATOR_HOST, {disableWarnings: true});
  const [host, port] = process.env.FIRESTORE_EMULATOR_HOST.split(":");
  connectFirestoreEmulator(db, host, Number(port));
  const email = randomBytes(8).toString("hex") + "@example.test";
  const password = randomBytes(20).toString("hex") + "Aa1!";
  try {
    const registered = await createUserWithEmailAndPassword(auth, email, password);
    const c = {uid: registered.user.uid, email, db};
    const home = await assertSucceeds(create(c));
    await signOut(auth);
    await assertFails(getDocFromServer(doc(db, "households/" + home.h)));
    const loggedIn = await signInWithEmailAndPassword(auth, email, password);
    assert.equal(loggedIn.user.uid, c.uid);
    await assertSucceeds(getDocFromServer(doc(db, "households/" + home.h)));
    await signOut(auth);
  } finally {
    await deleteApp(app);
  }
});

async function create(c, options = {}) {
  const h = options.h || doc(collection(c.db, "households")).id;
  const inviteCode = options.code || code();
  const mid = randomUUID();
  const b = writeBatch(c.db);
  b.set(doc(c.db, "households/" + h), {...houseData(c, inviteCode), ...options.house});
  b.set(doc(c.db, "householdInvites/" + inviteCode), {householdId: h, createdDate: serverTimestamp(), active: true});
  b.set(doc(c.db, "households/" + h + "/members/" + c.uid), memberData(c, mid, inviteCode));
  b.set(doc(c.db, "users/" + c.uid), userData(c, h, mid));
  await b.commit();
  return {h, code: inviteCode, mid};
}
async function join(c, inviteCode, options = {}) {
  const invitation = await getDoc(doc(c.db, "householdInvites/" + inviteCode));
  if (!invitation.exists() || !invitation.data().active) throw new Error("invalid-invite");
  return forgeJoin(c, invitation.data().householdId, inviteCode, options);
}
async function forgeJoin(c, h, inviteCode, options = {}) {
  const mid = options.mid || randomUUID();
  const uid = options.pathUid || c.uid;
  const b = writeBatch(c.db);
  b.set(doc(c.db, "households/" + h + "/members/" + uid),
    {...memberData(c, mid, inviteCode), ...options.member});
  b.set(doc(c.db, "users/" + (options.pointerUid || c.uid)),
    {...userData(c, h, mid), ...options.user});
  await b.commit();
  return {h, mid, code: inviteCode};
}
async function leave(c, h) {
  const b = writeBatch(c.db);
  b.delete(doc(c.db, "households/" + h + "/members/" + c.uid));
  b.set(doc(c.db, "users/" + c.uid), userData(c, null, null));
  await b.commit();
}
async function rotate(c, h, oldCode, newCode = code()) {
  const b = writeBatch(c.db);
  b.set(doc(c.db, "householdInvites/" + newCode), {householdId: h, createdDate: serverTimestamp(), active: true});
  b.update(doc(c.db, "households/" + h), {inviteCode: newCode});
  b.update(doc(c.db, "householdInvites/" + oldCode), {active: false});
  await b.commit();
  return newCode;
}
async function assertState(c, h, count, adminUid) {
  const house = await getDoc(doc(c.db, "households/" + h));
  const members = await getDocs(collection(c.db, "households/" + h + "/members"));
  assert.equal(members.size, count);
  assert.equal(house.data().adminUid, adminUid);
  assert.ok(members.docs.some((m) => m.id === adminUid));
  assert.equal(house.data().memberCount, undefined);
  assert.equal(house.data().status, undefined);
}

before(async () => {
  assert.match(process.env.FIRESTORE_EMULATOR_HOST || "", /^(127\.0\.0\.1|localhost):\d+$/,
    "Only the local Firestore emulator may be used");
  env = await initializeTestEnvironment({projectId, firestore: {
    rules: fs.readFileSync(path.join(__dirname, "../../firestore.spark.rules"), "utf8")
  }});
});
beforeEach(async () => env.clearFirestore());
after(async () => { if (env) await env.cleanup(); });

test("create atomically establishes creator, admin, membership, pointer and server timestamps", async () => {
  const owner = client("owner");
  const home = await assertSucceeds(create(owner));
  const house = (await getDoc(doc(owner.db, "households/" + home.h))).data();
  assert.equal(house.creatorUid, owner.uid);
  assert.ok(house.createdDate instanceof Timestamp);
  assert.match(house.inviteCode, /^[A-F0-9]{64}$/);
  assert.equal((await getDoc(doc(owner.db, "users/owner"))).data().membershipId, home.mid);
  await assertState(owner, home.h, 1, owner.uid);
});

test("incomplete create operations are denied without orphan documents", async () => {
  const c = client("owner");
  const h = doc(collection(c.db, "households")).id;
  const inviteCode = code();
  await assertFails(setDoc(doc(c.db, "households/" + h), houseData(c, inviteCode)));
  await assertFails(setDoc(doc(c.db, "householdInvites/" + inviteCode),
    {householdId: h, createdDate: serverTimestamp(), active: true}));
  await assertFails(setDoc(doc(c.db, "users/owner"), userData(c, h, randomUUID())));
  await assertFails(setDoc(doc(c.db, "households/" + h + "/members/owner"),
    memberData(c, randomUUID(), inviteCode)));
  assert.equal((await getDoc(doc(c.db, "users/owner"))).exists(), false);
});

test("creation cannot forge a creator, admin, counter, status or unknown field", async () => {
  const c = client("owner");
  for (const house of [{creatorUid: "victim"}, {adminUid: "victim"}, {memberCount: 1},
      {status: "Active"}, {extra: "field"}]) {
    await assertFails(create(c, {house}));
  }
});

test("unauthenticated creation and invitation reads are denied", async () => {
  const anonymous = {uid: "anon", email: "anon@example.test", db: env.unauthenticatedContext().firestore()};
  await assertFails(create(anonymous));
  await assertFails(getDoc(doc(anonymous.db, "householdInvites/" + code())));
});

test("valid bearer joins atomically; other household details remain private beforehand", async () => {
  const owner = client("owner"), alice = client("alice");
  const home = await create(owner);
  await assertFails(getDoc(doc(alice.db, "households/" + home.h)));
  await assertFails(getDocs(collection(alice.db, "households/" + home.h + "/members")));
  const invitation = await assertSucceeds(getDoc(doc(alice.db, "householdInvites/" + home.code)));
  assert.deepEqual(Object.keys(invitation.data()).sort(), ["active", "createdDate", "householdId"]);
  await assertSucceeds(join(alice, home.code));
  await assertState(alice, home.h, 2, owner.uid);
});

test("invite collections cannot be listed, even with document-ID filters", async () => {
  const owner = client("owner");
  const home = await create(owner);
  await assertFails(getDocs(collection(owner.db, "householdInvites")));
  await assertFails(getDocs(query(collection(owner.db, "householdInvites"),
    where(documentId(), "==", home.code))));
  await assertFails(getDocs(collection(owner.db, "households")));
});

test("guessed or malformed codes cannot forge membership even when household ID is known", async () => {
  const owner = client("owner"), attacker = client("attacker");
  const home = await create(owner);
  assert.equal((await getDoc(doc(attacker.db, "householdInvites/" + code()))).exists(), false);
  await assertFails(getDoc(doc(attacker.db, "householdInvites/not-a-code")));
  await assertFails(forgeJoin(attacker, home.h, code()));
  await assertFails(forgeJoin(attacker, home.h, ""));
  await assertState(owner, home.h, 1, owner.uid);
});

test("UID, email, role, membership ID and pointer forgeries are denied", async () => {
  const owner = client("owner"), attacker = client("attacker");
  const home = await create(owner);
  for (const options of [
    {pathUid: "victim"}, {pointerUid: "victim"}, {member: {uid: "victim"}},
    {member: {email: "victim@example.test"}}, {member: {role: "admin"}},
    {member: {membershipId: randomUUID()}}, {user: {uid: "victim"}},
    {user: {membershipId: randomUUID()}}, {user: {admin: true}}
  ]) {
    await assertFails(forgeJoin(attacker, home.h, home.code, options));
  }
  await assertState(owner, home.h, 1, owner.uid);
});

test("duplicate joins and new-household creation while a member are denied", async () => {
  const owner = client("owner"), alice = client("alice");
  const home = await create(owner);
  await join(alice, home.code);
  await assertFails(join(alice, home.code));
  await assertFails(create(alice));
  await assertFails(create(owner));
  await assertState(owner, home.h, 2, owner.uid);
});

test("cross-household joins and pointer swaps are denied", async () => {
  const owner = client("owner"), alice = client("alice"), bob = client("bob");
  const first = await create(owner), second = await create(bob);
  await join(alice, first.code);
  await assertFails(join(alice, second.code));
  await assertFails(updateDoc(doc(alice.db, "users/alice"),
    {householdId: second.h, membershipId: randomUUID(), updatedAt: serverTimestamp()}));
  await assertState(owner, first.h, 2, owner.uid);
  await assertState(bob, second.h, 1, bob.uid);
});

test("simultaneous joins into different households produce only one membership", async () => {
  const owner = client("owner"), alice = client("alice"), bob = client("bob");
  const first = await create(owner), second = await create(bob);
  const results = await Promise.allSettled([join(alice, first.code), join(alice, second.code)]);
  assert.equal(results.filter((r) => r.status === "fulfilled").length, 1);
  const pointer = (await getDoc(doc(alice.db, "users/alice"))).data();
  for (const h of [first.h, second.h]) {
    assert.equal((await getDoc(doc(alice.db, "households/" + h + "/members/alice"))).exists(),
      h === pointer.householdId);
  }
});

test("two memberships in one atomic batch cannot bypass the one-household restriction", async () => {
  const owner = client("owner"), alice = client("alice"), bob = client("bob");
  const first = await create(owner), second = await create(bob);
  const mid = randomUUID();
  const b = writeBatch(alice.db);
  b.set(doc(alice.db, "users/alice"), userData(alice, first.h, mid));
  b.set(doc(alice.db, "households/" + first.h + "/members/alice"), memberData(alice, mid, first.code));
  b.set(doc(alice.db, "households/" + second.h + "/members/alice"), memberData(alice, mid, second.code));
  await assertFails(b.commit());
});

test("pointer clearing, deletion, and member-only deletion cannot orphan membership", async () => {
  const owner = client("owner"), alice = client("alice");
  const home = await create(owner);
  await join(alice, home.code);
  await assertFails(setDoc(doc(alice.db, "users/alice"), userData(alice, null, null)));
  await assertFails(deleteDoc(doc(alice.db, "users/alice")));
  await assertFails(deleteDoc(doc(alice.db, "households/" + home.h + "/members/alice")));
  await assertFails(updateDoc(doc(alice.db, "households/" + home.h + "/members/alice"), {role: "admin"}));
});

test("non-admin leaves atomically and can then join another household", async () => {
  const owner = client("owner"), alice = client("alice"), bob = client("bob");
  const home = await create(owner), other = await create(bob);
  await join(alice, home.code);
  await assertSucceeds(leave(alice, home.h));
  assert.equal((await getDoc(doc(alice.db, "users/alice"))).data().householdId, null);
  await assertFails(getDoc(doc(alice.db, "households/" + home.h)));
  await assertSucceeds(join(alice, other.code));
});

test("admin and member cannot remove anyone else or edit household metadata", async () => {
  const owner = client("owner"), alice = client("alice");
  const home = await create(owner);
  await join(alice, home.code);
  for (const actor of [owner, alice]) {
    const victim = actor === owner ? alice : owner;
    const b = writeBatch(actor.db);
    b.delete(doc(actor.db, "households/" + home.h + "/members/" + victim.uid));
    b.set(doc(actor.db, "users/" + victim.uid), userData(victim, null, null));
    await assertFails(b.commit());
    await assertFails(updateDoc(doc(actor.db, "households/" + home.h), {name: "Forged"}));
    await assertFails(updateDoc(doc(actor.db, "households/" + home.h), {memberCount: 100}));
    await assertFails(deleteDoc(doc(actor.db, "households/" + home.h)));
  }
});

test("sole admin departure is denied, even with invite or household deletion", async () => {
  const owner = client("owner");
  const home = await create(owner);
  await assertFails(leave(owner, home.h));
  const b = writeBatch(owner.db);
  b.delete(doc(owner.db, "householdInvites/" + home.code));
  b.delete(doc(owner.db, "households/" + home.h));
  b.delete(doc(owner.db, "households/" + home.h + "/members/owner"));
  b.set(doc(owner.db, "users/owner"), userData(owner, null, null));
  await assertFails(b.commit());
  await assertState(owner, home.h, 1, owner.uid);
});

for (const size of [2, 3, 5]) {
  test("explicit admin transfer with " + size + " members, then former admin departure", async () => {
    const owner = client("owner"), alice = client("alice");
    const home = await create(owner);
    await join(alice, home.code);
    for (let i = 2; i < size; i++) await join(client("member" + i), home.code);
    await assertSucceeds(updateDoc(doc(owner.db, "households/" + home.h), {adminUid: alice.uid}));
    await assertSucceeds(leave(owner, home.h));
    await assertState(alice, home.h, size - 1, alice.uid);
    await assertFails(leave(alice, home.h));
  });
}

test("outsiders, regular members and former admins cannot transfer ownership", async () => {
  const owner = client("owner"), alice = client("alice"), bob = client("bob");
  const home = await create(owner);
  await join(alice, home.code);
  for (const actor of [alice, bob]) {
    await assertFails(updateDoc(doc(actor.db, "households/" + home.h), {adminUid: actor.uid}));
  }
  await assertFails(updateDoc(doc(owner.db, "households/" + home.h), {adminUid: bob.uid}));
  await updateDoc(doc(owner.db, "households/" + home.h), {adminUid: alice.uid});
  await assertFails(updateDoc(doc(owner.db, "households/" + home.h), {adminUid: owner.uid}));
});

test("admin transfer cannot target a departing member or erase the old admin atomically", async () => {
  const owner = client("owner"), alice = client("alice");
  const home = await create(owner);
  await join(alice, home.code);
  const b = writeBatch(owner.db);
  b.update(doc(owner.db, "households/" + home.h), {adminUid: alice.uid});
  b.delete(doc(owner.db, "households/" + home.h + "/members/owner"));
  b.set(doc(owner.db, "users/owner"), userData(owner, null, null));
  await assertFails(b.commit());
  const result = await Promise.allSettled([
    updateDoc(doc(owner.db, "households/" + home.h), {adminUid: alice.uid}),
    leave(alice, home.h)
  ]);
  assert.ok(result.filter((r) => r.status === "fulfilled").length <= 1);
  const actual = (await getDoc(doc(owner.db, "households/" + home.h))).data();
  const expectedSize = result[1].status === "fulfilled" ? 1 : 2;
  await assertState(owner, home.h, expectedSize, actual.adminUid);
});

test("rotation atomically replaces the mapping and invalidates all old-code joins", async () => {
  const owner = client("owner"), alice = client("alice"), bob = client("bob");
  const home = await create(owner);
  await join(alice, home.code);
  const next = await assertSucceeds(rotate(owner, home.h, home.code));
  assert.equal((await getDoc(doc(bob.db, "householdInvites/" + home.code))).data().active, false);
  await assertFails(forgeJoin(bob, home.h, home.code));
  await assertSucceeds(join(bob, next));
  await assertState(alice, home.h, 3, owner.uid);
});

test("partial rotations, collisions, rewrites, and non-admin rotations are denied", async () => {
  const owner = client("owner"), alice = client("alice"), bob = client("bob");
  const home = await create(owner), other = await create(bob);
  await join(alice, home.code);
  await assertFails(rotate(alice, home.h, home.code));
  await assertFails(rotate(owner, home.h, home.code, other.code));
  await assertFails(updateDoc(doc(owner.db, "householdInvites/" + home.code), {householdId: other.h}));
  await assertFails(deleteDoc(doc(owner.db, "householdInvites/" + home.code)));
  await assertFails(updateDoc(doc(owner.db, "households/" + home.h), {inviteCode: code()}));
  const b = writeBatch(owner.db), next = code();
  b.update(doc(owner.db, "households/" + home.h), {inviteCode: next});
  b.set(doc(owner.db, "householdInvites/" + next), {householdId: home.h, createdDate: serverTimestamp(), active: true});
  await assertFails(b.commit()); // old mapping must be revoked in the same write
  await assertState(owner, home.h, 2, owner.uid);
  await assertState(bob, other.h, 1, bob.uid);
});

test("join racing with invite rotation either joins before revocation or is denied", async () => {
  const owner = client("owner"), alice = client("alice");
  const home = await create(owner);
  const results = await Promise.allSettled([
    forgeJoin(alice, home.h, home.code), rotate(owner, home.h, home.code)
  ]);
  assert.equal(results[1].status, "fulfilled");
  const count = results[0].status === "fulfilled" ? 2 : 1;
  await assertState(owner, home.h, count, owner.uid);
  await assertFails(forgeJoin(client("later"), home.h, home.code));
});

test("unauthorized timestamp, schema fields, membership updates and user reads are denied", async () => {
  const owner = client("owner"), alice = client("alice");
  const home = await create(owner);
  await assertFails(forgeJoin(alice, home.h, home.code, {member: {joinDate: Timestamp.fromMillis(0)}}));
  await assertFails(forgeJoin(alice, home.h, home.code, {user: {updatedAt: Timestamp.fromMillis(0)}}));
  await join(alice, home.code);
  await assertFails(updateDoc(doc(alice.db, "households/" + home.h + "/members/alice"), {membershipId: randomUUID()}));
  await assertFails(getDoc(doc(owner.db, "users/alice")));
  await assertFails(getDocs(collection(owner.db, "users")));
  await assertFails(setDoc(doc(owner.db, "unrelated/data"), {anything: true}));
});

test("Android-style create transaction and concurrent joins require no privileged household read", async () => {
  const owner = client("owner"), alice = client("alice"), bob = client("bob");
  const h = doc(collection(owner.db, "households")).id, inviteCode = code(), mid = randomUUID();
  await assertSucceeds(runTransaction(owner.db, async (tx) => {
    await tx.get(doc(owner.db, "users/owner"));
    assert.equal((await tx.get(doc(owner.db, "householdInvites/" + inviteCode))).exists(), false);
    tx.set(doc(owner.db, "households/" + h), houseData(owner, inviteCode));
    tx.set(doc(owner.db, "householdInvites/" + inviteCode), {householdId: h, createdDate: serverTimestamp(), active: true});
    tx.set(doc(owner.db, "households/" + h + "/members/owner"), memberData(owner, mid, inviteCode));
    tx.set(doc(owner.db, "users/owner"), userData(owner, h, mid));
  }));
  await Promise.all([alice, bob].map((c) => runTransaction(c.db, async (tx) => {
    await tx.get(doc(c.db, "users/" + c.uid));
    const invitation = await tx.get(doc(c.db, "householdInvites/" + inviteCode));
    const hid = invitation.data().householdId, membershipId = randomUUID();
    await tx.get(doc(c.db, "households/" + hid + "/members/" + c.uid));
    tx.set(doc(c.db, "households/" + hid + "/members/" + c.uid), memberData(c, membershipId, inviteCode));
    tx.set(doc(c.db, "users/" + c.uid), userData(c, hid, membershipId));
  })));
  await assertState(owner, h, 3, owner.uid);
});
