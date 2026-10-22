# CO-LIVE Team Integration

Integration review: 2026-10-21. Application package: `com.yatrasetu.demo1`.
Java 11 source, XML/Material layouts, Firebase Email/Password Auth and Firestore
Spark. User and Household are the implemented components in this checkout.
The other six components have model classes here; their feature screens and
repositories are not present, so their end-to-end compatibility is not certified.

## Identity and household context

| Value | Canonical source | Type / meaning |
| --- | --- | --- |
| Auth UID | `FirebaseAuth.getInstance().getCurrentUser().getUid()` | Opaque string; canonical account identity |
| Household document ID | Own `users/{uid}.householdId` | Firestore-generated 20-character string |
| Membership ID | Own `users/{uid}.membershipId`, matching own member document | New UUID for each create/join; changes after rejoin |
| Admin UID | `households/{householdId}.adminUid` | One current admin; compare with Auth UID |
| Creator UID | `households/{householdId}.creatorUid` | Historical creator; does not grant current admin authority |
| Invite code | Household `inviteCode` | 64-character uppercase hex bearer invitation, not a household ID |

Never parse a UID/document ID as an integer, use its hash as an authorization
identifier, identify users by email, or trust an Intent extra as proof of membership.
One household is allowed per Auth UID, not per physical person or email address.

Resolve context in this order:

1. Require a non-null FirebaseUser; use the existing LoginActivity when signed out.
2. Read/listen to `users/{currentUid}`. Registration alone does not create that
   document. Missing document or a null householdId means no current household.
3. Wait for a server-confirmed pointer before starting new protected queries.
   Pending local writes and cache misses do not prove membership or absence.
4. Retain both householdId and membershipId for the screen's lifetime. On pointer,
   membership ID or Auth UID change, cancel old listeners and clear the old context.
5. Fetch the household/member records; let Security Rules independently authorize
   every read and write. Handle permission loss after another device changes membership.

Example context resolution (read-only):

```java
FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
if (user == null) {
    // Redirect using the existing authentication navigation.
    return;
}
String uid = user.getUid();
FirebaseFirestore db = FirebaseFirestore.getInstance();
db.collection("users").document(uid).get(Source.SERVER)
        .addOnSuccessListener(pointer -> {
            String householdId = pointer.exists() ? pointer.getString("householdId") : null;
            String membershipId = pointer.exists() ? pointer.getString("membershipId") : null;
            if (householdId == null || membershipId == null) {
                // Open HouseholdDashboardActivity; it offers Create/Join.
                return;
            }
            // Pass these STRING identifiers to your feature repository.
            // Revalidate context on resume and detach subscriptions on stop.
        })
        .addOnFailureListener(error -> {
            // Show a recoverable connection/access state; do not grant access.
        });
```

Use lifecycle-safe listeners/task callbacks in actual Activities. When a task's
result affects navigation, check the active UID and subscription generation again.
Source.SERVER does not make an unacknowledged local write authoritative: also check
snapshot metadata where a read can overlap pending mutations.

## Existing Firestore contract

| Path | Stored fields | Ownership / access |
| --- | --- | --- |
| `users/{uid}` | uid, householdId, membershipId, updatedAt | Own point read; repository-controlled atomic membership transitions |
| `households/{hid}` | name, address, creatorUid, adminUid, inviteCode, createdDate | Members read; only the current admin can transfer adminUid or rotate inviteCode |
| `households/{hid}/members/{uid}` | uid, email, membershipId, inviteCode, joinDate | Members may read the household list; self create/delete only as a validated atomic transition |
| `householdInvites/{code}` | householdId, active, createdDate | Authenticated point lookup only; never list/query the collection |

Dates in Firestore are server timestamps; read them with getTimestamp/getDate.
Member inviteCode is historical proof from joining and does not change when the
admin rotates the current code. Retired invite documents have active=false and
cannot be deleted or reactivated.

Member count and status are **derived**, not stored: use the complete authorized
member query (the current implementation orders by joinDate). One member means
Waiting for Members; two or more means Active. Cache/pending metadata is displayed
as such. Never increment a household memberCount field or write status/role fields.

Do not write extra fields into the four documents above. Rules use strict field
allowlists. Do not serialize a UML User, Household or Roommate over these documents,
even with merge: profile fields, legacy integer IDs, counters, balances and role
fields are not allowed there.

## User and Household APIs

Navigate to HouseholdDashboardActivity from an authenticated feature when a user
needs to create/join/manage their household. It links to CreateHouseholdActivity
and JoinHouseholdActivity. Keep those Activities separate from model classes.

The existing `data.HouseholdRepository` returns `Task<Void>`:

- `create(name, address)`
- `join(inviteCode)`
- `leave(householdId, expectedMembershipId)`
- `transferAdmin(householdId, expectedMembershipId, targetUid)`
- `rotateInvite(householdId, expectedMembershipId)`

Use these APIs for membership changes; do not reproduce individual writes.
The admin must explicitly transfer to another existing member before leaving.
A sole admin cannot leave/archive/delete the household. Regular members cannot
remove other members. Auth signOut does not leave a household or clear its pointer.

Login/register/session navigation/logout are already implemented. Registration
validates name and phone but does **not** persist them. Auth email is available;
displayName and phone are not assumed populated. Profile storage/update, password
reset, email verification and account deletion are outside the implemented feature.
Never add passwords to models, Firestore, logs, saved instance state or preferences.

## UML model compatibility

All eight `com.yatrasetu.demo1.model` classes remain unchanged, with public
no-argument/all-field constructors, private fields and public getters/setters.
Dates use java.util.Date. Classes have no Firebase or Activity behavior.

| Model | Legacy relationship/identifier fields to adapt at the persistence boundary |
| --- | --- |
| User | int userId is not Firebase UID; name/phone are not currently stored |
| Household | int householdId is not the document ID; memberCount is a derived UI value |
| Roommate | int roommateId/userId/householdId are legacy IDs; role is not authorization |
| Chore | int choreId/householdId/assignedTo do not encode canonical Firebase references |
| Bill | int billId/householdId/paidBy are legacy IDs |
| Payment | int paymentId/billId/payerId/payeeId are legacy IDs |
| GroceryItem | int itemId/householdId/addedBy/purchasedBy are legacy IDs |
| Announcement | int announcementId/householdId/postedBy are legacy IDs |

Keep existing constructors and signatures for teammates' Java callers. Add an
explicit DTO/adapter or context wrapper in your own feature package carrying
string uid, household document ID, membership ID and feature document ID. Agree
any persisted legacy integer-to-string mapping with the team; there is no mapping
service in this repository. Do not guess, truncate, hash, or silently use zero.

Automatic Firestore toObject mapping does not inject document IDs, populate
missing profile/counter fields, or translate the integer relationships above.
Persist/read explicit maps or purpose-built DTOs instead of assuming these UML
POJOs are the current wire schema. Timestamp.toDate() supplies a java.util.Date.
Boolean accessors are `Announcement.isPinned()/setPinned()` and
`GroceryItem.isPurchased()/setPurchased()`; agree wire keys explicitly because
Java bean mapping can use pinned/purchased rather than isPinned/isPurchased.
Monetary double fields are unchanged; agree rounding/persistence conventions before
integrating calculations rather than silently changing shared model types.

## Connecting teammates' features

The following are **proposed namespaces**, not implemented collections or granted
permissions. Obtain team agreement before choosing schemas:

| Feature | Suggested household-scoped path |
| --- | --- |
| Chore | `households/{hid}/chores/{choreDocId}` |
| Bill | `households/{hid}/bills/{billDocId}` |
| Payment | `households/{hid}/bills/{billDocId}/payments/{paymentDocId}` |
| GroceryItem | `households/{hid}/groceryItems/{itemDocId}` |
| Announcement | `households/{hid}/announcements/{announcementDocId}` |
| Roommate feature-only fields | `households/{hid}/roommateProfiles/{uid}` |

The core members collection is the membership authority, not a writable Roommate
feature profile. Display role from adminUid; store feature-owned points/balances
separately only after their own schema/rule review. Resolve author/assignee/payer
references to real household member UIDs and retain membership generations where
historical membership matters.

**Current Spark rules deny all six feature namespaces.** No rules were weakened
to make unimplemented integrations appear ready. Before a teammate enables writes:

1. Extend the shared `firestore.spark.rules` narrowly, preserving the existing
   member(hid) guard (member document AND matching own user pointer/membershipId).
   Parent household access does not grant subcollection access automatically.
2. Define an explicit read/create/update/delete policy for the feature. Derive
   ownership from request.auth.uid, not a submitted UID or Roommate.role.
3. Validate field allowlists, types, immutable owner/household identifiers and
   cross-document references; define special admin actions explicitly.
4. Add adversarial tests for outsiders, cross-household operations, forged owners,
   invalid references, privilege escalation and access after leaving.
5. Rerun the complete Spark suite and Android build. Review merged rules before
   publication; never replace guards with allow read/write: if signedIn().
   Future user profile writes also need their own schema and reviewed rules.

## Listener reliability and the temporary loading error

Confirmed code defects were corrected: cached missing household data previously
raised an error, one stream failure erased both snapshots, errored streams were
not reattached for unchanged membership pointers, and same-household membership
changes did not independently invalidate callbacks.

The Household dashboard now waits for an acknowledged pointer, waits through
initial household/member cache misses, keeps independent snapshots, and uses
session plus membership-generation tokens. It performs at most one server pointer
recheck/fresh attachment for a recoverable stream error per confirmed membership.
Persistent permission errors remain visible; Refresh retries explicitly. No rules
were relaxed. Diagnostics log error codes without emails or invite codes.

This is consistent with [Firestore listener behavior](https://firebase.google.com/docs/firestore/query-data/listen):
initial results can come from cache and an error terminates a listener. The exact
reported device incident cannot be attributed without its logs; the confirmed
failure paths have deterministic regression coverage.

For other feature screens: detach listeners on stop, reject callbacks for old
UID/household/membership contexts, do not call a cache miss a server deletion, and
do not clear a healthy companion stream when another fails. Avoid indefinite
automatic retry loops that hide permission mistakes or exhaust Spark quotas.

## Verification and readiness boundaries

Run from the repository root:

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug
cd functions
npm.cmd ci --ignore-scripts
$env:FIREBASE_EMULATORS_PATH = Join-Path (Get-Location).Parent.FullName '.firebase/emulators'
.\node_modules\.bin\firebase.cmd emulators:exec --only auth,firestore --project demo-co-live-spark --config ../firebase.spark.json "npm run test:spark"
```

Use Node 22 and Java. Spark configuration is firebase.spark.json and the reviewed
rule source is firestore.spark.rules. Default firebase.json/firestore.rules belong
to the preserved optional Functions backend; do not mix configurations/schemas.
No Cloud Functions are called by the active Android app.

Verification completed: all 37 Spark emulator tests passed (including listener
termination/rejoin and real Auth signup/sign-in/sign-out). All 12 new Java
listener-state regressions and the existing example unit test passed, and Android
assembleDebug succeeded. The reported device incident was not freshly reproduced
on a physical device. Emulator tests do not replace device UI tests or prove production
IAM, deployed-rule version, or teammate feature behavior.

Remaining integration risks: missing teammate implementations/rules and agreed ID
adapters; unsaved profile details; bearer-code leakage/forwarding; no global abuse
throttling/App Check enforcement; connectivity/quota limits; and deleted sole-admin
accounts requiring trusted repair. Already cached data cannot be remotely erased.
No household counter, automatic succession, archive or account-cleanup guarantee
is offered. See HOUSEHOLD_SETUP.md for the full Spark policies.

No deployment, live rule publication, project/billing change or teammate feature
implementation is part of this review.
