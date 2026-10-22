"use strict";

const {initializeApp} = require("firebase-admin/app");
const {getFirestore} = require("firebase-admin/firestore");
const {onCall, HttpsError} = require("firebase-functions/v2/https");
const service = require("./household-service");

initializeApp();
const db = getFirestore();

function callable(action) {
  return onCall({region: "us-central1", maxInstances: 10}, async (request) => {
    if (!request.auth) {
      throw new HttpsError("unauthenticated", "Sign in to manage a household.");
    }
    // UID and email come from the verified Firebase token, never from request.data.
    return action(db, {uid: request.auth.uid, email: request.auth.token.email || ""},
        request.data);
  });
}

exports.createHousehold = callable(service.createHousehold);
exports.joinHousehold = callable(service.joinHousehold);
exports.leaveHousehold = callable(service.leaveHousehold);
