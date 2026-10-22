"use strict";

const crypto = require("node:crypto");
const {FieldValue, FieldPath} = require("firebase-admin/firestore");
const {HttpsError} = require("firebase-functions/v2/https");

function requiredText(value, label, maximum) {
  if (typeof value !== "string" || !value.trim() || value.trim().length > maximum) {
    throw new HttpsError("invalid-argument", label + " is required (maximum " + maximum + " characters).");
  }
  return value.trim();
}

function ensureIdentity(identity) {
  if (!identity || typeof identity.uid !== "string" || !identity.uid) {
    throw new HttpsError("unauthenticated", "Sign in to manage a household.");
  }
}

function memberData(identity, role, membershipId) {
  return {uid: identity.uid, email: identity.email || "", role, membershipId,
    joinDate: FieldValue.serverTimestamp()};
}

function requestData(data) {
  if (!data || typeof data !== "object" || Array.isArray(data)) {
    throw new HttpsError("invalid-argument", "Expected an object containing household details.");
  }
  return data;
}

function documentId(value) {
  return typeof value === "string" && value.length > 0 && value.length <= 128
    && !value.includes("/") && value !== "." && value !== "..";
}

function integrityError() {
  return new HttpsError("failed-precondition", "Household membership needs administrator attention.");
}

// Fail closed on legacy/manual data corruption instead of archiving a populated household.
// All these reads happen before the caller queues any writes.
async function validateHousehold(tx, house, snapshot) {
  const count = snapshot.get("memberCount");
  const adminUid = snapshot.get("adminUid");
  if (!Number.isSafeInteger(count) || count < 1 || !documentId(adminUid)
      || snapshot.get("status") !== (count === 1 ? "Waiting for Members" : "Active")
      || typeof snapshot.get("inviteCode") !== "string"
      || !/^[A-F0-9]{32}$/.test(snapshot.get("inviteCode"))) {
    throw integrityError();
  }
  const members = house.collection("members");
  const actualCount = await tx.get(members.count());
  const adminCount = await tx.get(members.where("role", "==", "admin").count());
  const admin = await tx.get(members.doc(adminUid));
  const adminUser = await tx.get(house.firestore.collection("users").doc(adminUid));
  if (actualCount.data().count !== count || adminCount.data().count !== 1
      || !admin.exists || admin.get("uid") !== adminUid || admin.get("role") !== "admin"
      || !adminUser.exists || adminUser.get("householdId") !== house.id
      || !admin.get("membershipId") || adminUser.get("membershipId") !== admin.get("membershipId")) {
    throw integrityError();
  }
  return count;
}

async function createHousehold(db, identity, data) {
  ensureIdentity(identity);
  data = requestData(data);
  const name = requiredText(data.name, "Household name", 100);
  const address = requiredText(data.address, "Address", 300);
  const membershipId = crypto.randomUUID();
  // A document ID is an identifier, not an authorization credential.
  const house = db.collection("households").doc();
  const user = db.collection("users").doc(identity.uid);
  for (let attempt = 0; attempt < 5; attempt++) {
    const inviteCode = crypto.randomBytes(16).toString("hex").toUpperCase();
    const invite = db.collection("householdInvites").doc(inviteCode);
    const result = await db.runTransaction(async (tx) => {
      const userSnapshot = await tx.get(user);
      const inviteSnapshot = await tx.get(invite);
      if (userSnapshot.exists && userSnapshot.get("householdId")) {
        throw new HttpsError("already-exists", "You already belong to a household.");
      }
      if (inviteSnapshot.exists) return null;
      tx.create(house, {name, address, inviteCode, adminUid: identity.uid,
        memberCount: 1, status: "Waiting for Members", createdDate: FieldValue.serverTimestamp()});
      tx.create(house.collection("members").doc(identity.uid), memberData(identity, "admin", membershipId));
      tx.create(invite, {householdId: house.id, createdDate: FieldValue.serverTimestamp()});
      tx.set(user, {uid: identity.uid, householdId: house.id, membershipId,
        updatedAt: FieldValue.serverTimestamp()}, {merge: true});
      return {householdId: house.id, membershipId};
    });
    if (result) return result;
  }
  throw new HttpsError("aborted", "Could not generate an invite. Please try again.");
}

async function joinHousehold(db, identity, data) {
  ensureIdentity(identity);
  data = requestData(data);
  const code = requiredText(data.inviteCode, "Invite code", 32).toUpperCase();
  if (!/^[A-F0-9]{32}$/.test(code)) {
    throw new HttpsError("invalid-argument", "Enter a valid 32-character invite code.");
  }
  const user = db.collection("users").doc(identity.uid);
  const invite = db.collection("householdInvites").doc(code);
  const membershipId = crypto.randomUUID();
  return db.runTransaction(async (tx) => {
    const userSnapshot = await tx.get(user);
    const inviteSnapshot = await tx.get(invite);
    if (userSnapshot.exists && userSnapshot.get("householdId")) {
      throw new HttpsError("already-exists", "You already belong to a household.");
    }
    if (!inviteSnapshot.exists) throw new HttpsError("not-found", "This invite code is invalid or expired.");
    if (!documentId(inviteSnapshot.get("householdId"))) throw integrityError();
    const house = db.collection("households").doc(inviteSnapshot.get("householdId"));
    const member = house.collection("members").doc(identity.uid);
    const houseSnapshot = await tx.get(house);
    const memberSnapshot = await tx.get(member);
    if (!houseSnapshot.exists || houseSnapshot.get("status") === "Archived"
        || houseSnapshot.get("inviteCode") !== code) {
      throw new HttpsError("not-found", "This invite code is invalid or expired.");
    }
    if (memberSnapshot.exists) throw new HttpsError("already-exists", "You are already a member.");
    const count = await validateHousehold(tx, house, houseSnapshot);
    if (!Number.isSafeInteger(count + 1)) throw integrityError();
    tx.create(member, memberData(identity, "member", membershipId));
    tx.update(house, {memberCount: count + 1, status: "Active"});
    tx.set(user, {uid: identity.uid, householdId: house.id, membershipId,
      updatedAt: FieldValue.serverTimestamp()}, {merge: true});
    return {householdId: house.id, membershipId};
  });
}

async function leaveHousehold(db, identity, data) {
  ensureIdentity(identity);
  data = requestData(data);
  const expectedHouseholdId = data.householdId;
  if (!documentId(expectedHouseholdId)) {
    throw new HttpsError("invalid-argument", "Specify the household you intend to leave.");
  }
  if (typeof data.membershipId !== "string" || !/^[a-f0-9-]{36}$/.test(data.membershipId)) {
    throw new HttpsError("invalid-argument", "Specify your current membership identifier.");
  }
  const user = db.collection("users").doc(identity.uid);
  return db.runTransaction(async (tx) => {
    const userSnapshot = await tx.get(user);
    const householdId = userSnapshot.exists ? userSnapshot.get("householdId") : null;
    // Idempotent after a successful leave whose response was lost.
    if (!householdId) return {left: true};
    if (householdId !== expectedHouseholdId || userSnapshot.get("membershipId") !== data.membershipId) {
      throw new HttpsError("failed-precondition", "Your household has changed. Refresh before leaving.");
    }
    const house = db.collection("households").doc(householdId);
    const member = house.collection("members").doc(identity.uid);
    const houseSnapshot = await tx.get(house);
    const memberSnapshot = await tx.get(member);
    if (!houseSnapshot.exists || !memberSnapshot.exists) {
      throw new HttpsError("failed-precondition", "Household membership needs administrator attention.");
    }
    const count = await validateHousehold(tx, house, houseSnapshot);
    const adminUid = houseSnapshot.get("adminUid");
    const isAdmin = adminUid === identity.uid && memberSnapshot.get("role") === "admin";
    if (memberSnapshot.get("uid") !== identity.uid
        || memberSnapshot.get("membershipId") !== data.membershipId
        || memberSnapshot.get("role") !== (isAdmin ? "admin" : "member")
        || (count === 1 && !isAdmin) || (adminUid === identity.uid && !isAdmin)) {
      throw integrityError();
    }
    let successor = null;
    if (isAdmin && count > 1) {
      // Stable UID ordering avoids any client-selected role assignment. Read before writing.
      const candidates = await tx.get(house.collection("members").orderBy(FieldPath.documentId()).limit(2));
      successor = candidates.docs.find((doc) => doc.id !== identity.uid);
      if (!successor) throw new HttpsError("failed-precondition", "No successor admin was found.");
      const successorUser = await tx.get(db.collection("users").doc(successor.id));
      if (successor.get("uid") !== successor.id || successor.get("role") !== "member"
          || !successorUser.exists || successorUser.get("householdId") !== householdId) {
        throw integrityError();
      }
    }
    const remaining = count - 1;
    const updates = {memberCount: remaining,
      status: remaining === 0 ? "Archived" : remaining === 1 ? "Waiting for Members" : "Active"};
    if (successor) {
      tx.update(successor.ref, {role: "admin"});
      updates.adminUid = successor.id;
    } else if (remaining === 0) {
      updates.adminUid = null;
      const invite = await tx.get(db.collection("householdInvites").doc(houseSnapshot.get("inviteCode")));
      if (!invite.exists || invite.get("householdId") !== householdId) throw integrityError();
      tx.delete(db.collection("householdInvites").doc(houseSnapshot.get("inviteCode")));
      updates.inviteCode = null;
    }
    tx.delete(member);
    tx.update(house, updates);
    tx.set(user, {householdId: null, membershipId: null,
      updatedAt: FieldValue.serverTimestamp()}, {merge: true});
    return {left: true};
  });
}

module.exports = {createHousehold, joinHousehold, leaveHousehold};
