# Household Management setup

The Android screens are implemented in Java/XML. Membership mutations require the
included trusted callable Cloud Functions; the client deliberately has no direct-write fallback.
Nothing in this change deploys functions or alters live Firestore rules.

## Decisions and data

- One current household per Firebase Auth UID; `users/{uid}.householdId` is the
  authoritative pointer. Existing profile fields are preserved, not populated.
  A new random membershipId is stored on both the user and membership document
  for every create/join. Leave requires both householdId and membershipId from
  the displayed membership; delayed requests cannot remove a later membership,
  including a later rejoin of the same household. This ID is a concurrency
  identifier, not an authorization credential.
- `households/{id}`: name, address, adminUid, inviteCode, memberCount, status,
  createdDate (server timestamp).
- `households/{id}/members/{uid}`: uid, email from the authenticated token, role, membershipId,
  joinDate (server timestamp). There is no separate Roommate screen or profile feature.
- `householdInvites/{code}`: householdId and createdDate. Invite codes contain
  128 random bits (32 hexadecimal characters), are collision-checked, and resolve only on the server.
- All membership mutations use Firestore transactions. Duplicate/cross-household
  joins are rejected; concurrent mutations serialize on household/user documents.
  Reads precede writes. Join/leave also validate the actual member count, exactly
  one matching admin, admin user pointer, and expected status before writing.
  Inconsistent data fails closed; it is never silently repaired or archived.
  The integrity checks add aggregate index reads and contention; they are intended
  for small roommate households, not large communities.
- The creator is admin. An admin leaving a nonempty household automatically
  transfers admin rights to the remaining member with the first UID in lexical order.
  Only the authenticated caller can leave; request-supplied UID/role values are ignored.
- A last-member departure retains the household as Archived, clears adminUid and
  inviteCode, and deletes the invite mapping. Shared data is never deleted.
  Remaining count 1 means Waiting for Members; count 2 or more means Active.
- Existing UML model integer IDs are unchanged. Firestore uses string document
  IDs and Firebase UIDs separately; integer IDs are never authorization credentials.
- Members can see the displayed invite code. The app exposes Android sharing to
  admins only; copying an already displayed code cannot be prevented by server rules.

## Local verification

Use Node 22 (the deployment runtime), Java, and the locked npm dependencies:

```powershell
cd functions
npm.cmd ci --ignore-scripts
$env:FIREBASE_EMULATORS_PATH = Join-Path (Get-Location).Parent.FullName '.firebase/emulators'
$env:FUNCTIONS_EMULATOR_HOST = '127.0.0.1:5001'
.\node_modules\.bin\firebase.cmd emulators:exec --only auth,firestore,functions --project demo-co-live --config ../firebase.json "npm test"
cd ..
.\gradlew.bat :app:assembleDebug
```

Tests exercise invite collisions and retry exhaustion; create/join/leave;
cross-household races; concurrent creates, joins and departures; admin transfer
with 2, 3 and 5 members; stale leave requests; corruption; and Firestore rules.
HTTP callable tests cover missing/malformed tokens, Email/Password sign-up and
sign-in, and attempts to spoof UID, email or role. The suite uses local Auth,
Firestore and Functions emulators in a demo project, including disposable
emulator-only Auth accounts. No live accounts are created.
Emulators do not prove production JWT signature/IAM behavior; device UI and
production configuration validation remain separate checks.

## Deployment requires review and approval

Before enabling the feature against the real project:

1. Review the single-household and automatic admin-transfer policies above.
2. Review `firestore.rules` against current live rules and existing data. These
   rules deny all client writes and unrelated collections; merge deliberately if
   the project already has other authorized features. Server Admin SDK writes
   bypass rules, so authorization is implemented in the callable functions.
   Repository inspection confirms that current login, registration and logout
   use Firebase Auth without Firestore writes. These rules do not govern Auth
   operations. Future profile writes require explicit reviewed rules or server
   handlers; do not enable unrestricted own-user writes because that would allow
   membership-pointer tampering. Live rules have not been fetched or changed.
   If data predates membershipId, reconcile counts, roles, user pointers and
   matching membershipIds in a trusted migration before enabling this version.
   Deploy the backend and updated Android client together: leave now requires
   householdId and membershipId. Unmodified old clients fail validation safely.
3. Confirm the Firebase project, default Firestore database, billing/deployment
   prerequisites, Node 22 runtime and `us-central1` region. Changing the region
   also requires updating HouseholdRepository.
4. With approval, deploy the three functions (`createHousehold`,
   `joinHousehold`, `leaveHousehold`) and reviewed rules through Firebase CLI.
   Use an explicit real project ID; no production project alias is committed.
5. Test on two authenticated devices/accounts: create, join, duplicates, live
   member updates, share, logout, admin leave and final leave.
6. App Check enforcement is not enabled because the Android project has no App
   Check provider configured. Configure and test it separately before enforcing it.
   Firebase Auth is required by every callable; quotas/rate monitoring should be
   configured for production.
   Authenticated users can currently create/archive multiple households over time
   or probe invalid invites at API speed. Random codes prevent practical guessing
   but do not prevent billing abuse; App Check and per-user throttling are
   deployment hardening work, not substitutes for membership authorization.
7. Backend dependencies are pinned to firebase-admin 14.5.0 and
   firebase-functions 7.4.0, with the corresponding package lock. Production
   dependency audit reports zero known advisories at this review; keep monitoring.
   [Admin SDK release notes](https://firebase.google.com/support/release-notes/admin/node)
   confirm Node 22+ is required; local verification uses Node 22.
   Archived households have no member readers under the supplied rules; retained
   data is accessible only to trusted administrators until a recovery feature exists.

Until backend deployment and rule publication are complete, Android can build and
navigate, but create/join/leave cannot succeed. No passwords, profile names or
phone numbers are written by this feature.

Email verification is not enforced, matching the existing Email/Password login
flow. Treat invite codes as transferable secrets; do not post them publicly.
No live rules, IAM configuration, billing configuration or production data were
inspected or modified during the local review.
