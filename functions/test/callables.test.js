"use strict";

const {test, before, after} = require("node:test");
const assert = require("node:assert/strict");
const {randomBytes} = require("node:crypto");
const {initializeApp, deleteApp} = require("firebase-admin/app");
const {getFirestore} = require("firebase-admin/firestore");

const projectId = "demo-co-live";
let app;
let db;

before(() => {
  if (!process.env.FIRESTORE_EMULATOR_HOST || !process.env.FIREBASE_AUTH_EMULATOR_HOST
      || !process.env.FUNCTIONS_EMULATOR_HOST) {
    throw new Error("Run the complete suite with local Auth, Firestore and Functions emulators.");
  }
  for (const key of ["FIRESTORE_EMULATOR_HOST", "FIREBASE_AUTH_EMULATOR_HOST", "FUNCTIONS_EMULATOR_HOST"]) {
    assert.match(process.env[key], /^(127\.0\.0\.1|localhost):\d+$/, "Only loopback emulators may be used");
  }
  app = initializeApp({projectId}, "callable-tests");
  db = getFirestore(app);
});
after(async () => {
  if (app) await deleteApp(app);
});

async function authRequest(action, data) {
  const response = await fetch("http://" + process.env.FIREBASE_AUTH_EMULATOR_HOST
      + "/identitytoolkit.googleapis.com/v1/accounts:" + action + "?key=demo-key", {
    method: "POST", headers: {"Content-Type": "application/json"}, body: JSON.stringify(data),
    signal: AbortSignal.timeout(15000)
  });
  const body = await response.json();
  assert.equal(response.status, 200, JSON.stringify(body));
  return body;
}

async function call(name, data, token) {
  const headers = {"Content-Type": "application/json"};
  if (token) headers.Authorization = "Bearer " + token;
  const response = await fetch("http://" + process.env.FUNCTIONS_EMULATOR_HOST
      + "/" + projectId + "/us-central1/" + name, {
    method: "POST", headers, body: JSON.stringify({data}), signal: AbortSignal.timeout(30000)
  });
  return {status: response.status, body: await response.json()};
}

test("callable endpoints reject missing and malformed Firebase tokens", async () => {
  for (const name of ["createHousehold", "joinHousehold", "leaveHousehold"]) {
    const missing = await call(name, {});
    assert.equal(missing.status, 401);
    assert.equal(missing.body.error.status, "UNAUTHENTICATED");
    const malformed = await call(name, {}, "not-a-valid-token");
    assert.equal(malformed.status, 401);
    assert.equal(malformed.body.error.status, "UNAUTHENTICATED");
  }
});

test("real emulator email/password sessions authenticate calls; payload identity cannot be spoofed", async () => {
  const email = randomBytes(8).toString("hex") + "@example.test";
  const password = randomBytes(20).toString("hex") + "Aa1!";
  const signedUp = await authRequest("signUp", {email, password, returnSecureToken: true});
  const signedIn = await authRequest("signInWithPassword", {email, password, returnSecureToken: true});
  assert.equal(signedIn.localId, signedUp.localId);
  const response = await call("createHousehold", {
    name: "Callable Home", address: "Callable Street", uid: "victim-uid", email: "spoof@example.test",
    role: "member", memberCount: 999
  }, signedIn.idToken);
  assert.equal(response.status, 200, JSON.stringify(response.body));
  const householdId = response.body.result.householdId;
  const house = await db.doc("households/" + householdId).get();
  assert.equal(house.get("adminUid"), signedIn.localId);
  assert.equal(house.get("memberCount"), 1);
  assert.equal((await house.ref.collection("members").doc(signedIn.localId).get()).get("email"), email);
  assert.equal((await db.doc("users/victim-uid").get()).exists, false);
  const malformed = await call("joinHousehold", "wrong data shape", signedIn.idToken);
  assert.equal(malformed.body.error.status, "INVALID_ARGUMENT");
  const left = await call("leaveHousehold", response.body.result, signedIn.idToken);
  assert.equal(left.status, 200, JSON.stringify(left.body));
  assert.equal((await house.ref.get()).get("status"), "Archived");
  // Household operations do not delete, replace, or require changes to the Auth account.
  const stillSignedIn = await authRequest("signInWithPassword", {email, password, returnSecureToken: true});
  assert.equal(stillSignedIn.localId, signedIn.localId);
});
