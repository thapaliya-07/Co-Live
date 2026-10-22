# CO-LIVE Household Management on Firebase Spark

The active Android implementation uses Firebase Authentication and Firestore only.
No Cloud Functions calls, function deployment, billing upgrade, or live rule
publication were performed. All eight UML model classes and authentication sources
are unchanged. The database is assumed empty when enabling this schema.

## Choose the correct backend configuration

- **Spark:** `firebase.spark.json` selects `firestore.spark.rules`. It contains no
  Functions configuration. Use this configuration for the current Android app.
- **Optional future Functions backend:** `functions/index.js`,
  `functions/household-service.js`, its original tests, `firebase.json`, and
  `firestore.rules` are preserved. Prior instructions are retained in
  `FUNCTIONS_HOUSEHOLD_SETUP.md`.
- These are alternative schemas and rule sets. Do not mix them or deploy the
  default Functions rules over a Spark database. Re-enabling the optional backend
  requires a deliberate client/schema migration and separate review.
- The Functions Android SDK dependency was removed. The active repository,
  request ViewModel and Activities use Firestore tasks; no callable fallback exists.

## Spark document structure

| Path | Fields |
| --- | --- |
| `users/{uid}` | uid, householdId, membershipId, updatedAt |
| `households/{householdId}` | name, address, creatorUid, adminUid, inviteCode, createdDate |
| `households/{householdId}/members/{uid}` | uid, email, membershipId, inviteCode, joinDate |
| `householdInvites/{inviteCode}` | householdId, active, createdDate |

UID is always the Firebase Auth UID. Household IDs are Firestore-generated
20-character IDs. Membership identifiers are new UUIDs for each create/join.
All dates use server timestamps. UML integer IDs are preserved in the original
models but are not used for authorization. No password, profile name or phone
number is written by this feature.

There is no stored memberCount, status, or member role. The dashboard counts the
authorized member query and derives Waiting for Members at one member and Active
at two or more. Admin labels come from the household's single adminUid. Cached or
pending snapshots are visibly marked; counts are not authoritative server counters.

## Operations and authorization

- **Create:** an Android transaction writes household, invite, creator membership
  and user pointer together. Rules require creator/admin to equal request.auth.uid
  and reject partial creation, forged identities and unexpected fields.
- **Join:** read exactly one bearer invite document, then atomically create the
  caller's membership and user pointer. Before joining, private household details
  and other member records remain unreadable. Rules independently validate the
  supplied inviteCode against the active mapping and current household code.
- **One household:** rules require a previously absent/null pointer for attachment
  and matching after-state membership and pointer. Duplicate/cross-household joins,
  two memberships in one batch, direct pointer swaps, and pointer-clearing bypasses
  are denied. Leave and join are separate committed operations.
- **Leave:** a non-admin deletes only their own membership and clears their pointer
  atomically. Neither document may be removed independently. The repository reads
  and compares the expected household/membership identifiers in its transaction
  to prevent stale dialogs from affecting later memberships.
- **Transfer:** only the current admin can change adminUid to an already existing
  member with a matching pointer. The target and old admin must remain members
  through that operation. The former admin may leave in a subsequent transaction.
  There are no writable per-member role fields.
- **Sole admin:** departure, automatic succession, household deletion and automatic
  archiving are disabled. The app explains that another member must join before
  admin rights can be transferred. Rules enforce this even for a modified client.
- **Rotate:** an admin transaction creates a new invite, updates the household code,
  and changes the old invite to active=false. Old invite documents are permanent
  tombstones: rules prohibit deletion, overwriting and reactivation. Existing
  memberships remain valid, including their historical inviteCode field.
- **Other writes:** household name/address/creation metadata edits, member edits,
  removal of another member, user-document deletion, profile writes and unrelated
  collection writes are denied in this phase.

All security-sensitive decisions above are enforced by
`firestore.spark.rules`, independently of Java checks. Reciprocal after-state
validation uses Firestore's [atomic-write rules support](https://firebase.google.com/docs/firestore/manage-data/transactions).
The tested valid operations fit rule document-access limits.

## Bearer invitation risks and Spark limitations

Invite IDs are 64 uppercase hexadecimal characters generated with Java
SecureRandom: 256 random bits. The repository checks candidate-document existence
inside its transaction and retries collisions up to five times. Rules reject
overwrites and retain revoked IDs so they cannot be reused.

Authenticated point reads are allowed for correctly shaped invite IDs, including
missing documents for collision checks. All invite-list queries are denied, even
queries filtered to a known document ID. Invite documents expose only the minimal
mapping, active flag and timestamp to code holders. Knowing a household ID alone
does not authorize joining.

Possession of an active code plus an authenticated account is the invitation.
Members can copy or forward codes. Share intents are an admin UI convenience,
not a guarantee that other members cannot share an already displayed code.
Revocation prevents later joins; it does not undo joins already committed.

Rules verify code format, not entropy or secrecy: a modified client can choose a
weak code for its own new household. They cannot prevent leaked/guessed bearer
codes being used, identify one human across multiple Auth accounts, provide
global rate limits, guarantee availability under quota abuse, or remove data
already read into a device cache. Email verification is not required, preserving
the current authentication flow. Account deletion does not automatically clean
up membership; a deleted sole-admin account requires trusted administrative repair.

The one-household/admin invariants assume an initially empty database and writes
exclusively through these rules. Privileged console/Admin SDK writes bypass them.
Do not run the optional Functions backend against this schema. Stale-dialog
protection is also a repository transaction check; deliberate self-leave by a
modified authenticated client remains an allowed operation.

Transactions require connectivity. Listeners, writes, retained tombstones and
rule-dependent reads consume [Firestore quotas](https://firebase.google.com/docs/firestore/quotas).
Spark removes the need for Functions deployment, not quota limits or operating
abuse protection. App Check is not configured in this change. No scheduled cleanup,
server counters, automatic last-admin departure, or guaranteed email-ownership
verification is claimed.

## Reproduce the security tests

Use Node 22, Java and the locked npm development dependencies. These commands
start only local demo-project emulators and create disposable emulator accounts:

```powershell
cd functions
npm.cmd ci --ignore-scripts
$env:FIREBASE_EMULATORS_PATH = Join-Path (Get-Location).Parent.FullName '.firebase/emulators'
.\node_modules\.bin\firebase.cmd emulators:exec --only auth,firestore --project demo-co-live-spark --config ../firebase.spark.json "npm run test:spark"
cd ..
.\gradlew.bat :app:assembleDebug
```

The Spark suite requires a loopback Firestore emulator; its Auth smoke test also
requires the Auth emulator. It uses unprivileged SDK writes and authenticated rule
contexts, not Admin SDK writes that bypass authorization. There are 37 tests:
valid atomic create/join/leave, real Auth signup/login/logout, invite privacy,
forged UIDs/emails/roles, membership and pointer tampering, duplicate/cross-household
races, multi-household batches, explicit admin transfer with 2/3/5 members, admin
departure restrictions, rotation atomicity, collision attempts, retired-code reuse,
concurrent rotations, transfer/leave races, timestamps, schema and metadata edits,
and fresh listener attachment after membership revocation and rejoin.
Contention may reject competing requests; tests require the resulting membership
and admin state to remain valid rather than requiring every request to succeed.

The preserved optional-backend suite remains separate:

```powershell
cd functions
$env:FUNCTIONS_EMULATOR_HOST = '127.0.0.1:5001'
.\node_modules\.bin\firebase.cmd emulators:exec --only auth,firestore,functions --project demo-co-live --config ../firebase.json "npm test"
```

Emulator tests are regression evidence, not a formal proof or production
IAM/JWT validation. Physical-device UI testing and production configuration review
remain separate. Expected PERMISSION_DENIED output comes from adversarial tests.

## Publish rules only after review

No rules have been published. The app cannot perform Spark household writes until
the reviewed Spark rules are explicitly enabled on the intended Firebase project.

1. Review the test results, schema, bearer risks and sole-admin policy.
2. Confirm the intended Spark project/default Firestore database is empty, back up
   any existing rules, and compare all existing authorized features. This rule set
   permits the present Auth flow but intentionally denies future profile writes.
3. After separate deployment approval, an operator can publish only these rules:

```powershell
# Manual future action; not executed during implementation.
cd functions
.\node_modules\.bin\firebase.cmd deploy --only firestore:rules --config ../firebase.spark.json --project YOUR_FIREBASE_PROJECT_ID
```

4. Verify two-account create/join/transfer/rotate/leave flows on devices.
   Do not deploy Functions, change billing plans, or publish permissive fallback
   rules to work around an authorization error.
