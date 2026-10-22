# CO-LIVE Spark Household test results

Reviewed on 2026-10-21. No Cloud Functions were deployed and no Firestore rules
were published. All database and authentication test activity used local demo
projects.

| Check | Result |
| --- | --- |
| Spark Auth/Firestore emulator suite, Node 22 | **36 passed, 0 failed** |
| Preserved optional Functions/Auth/Firestore suite, Node 22 | **23 passed, 0 failed** |
| Android `./gradlew.bat :app:assembleDebug` | **BUILD SUCCESSFUL** |
| Protected source hash comparison | **17 checked, 0 changed** |
| Cloud Functions references in active Android source/dependencies | **0** |

## Security coverage

The Spark suite uses the unprivileged Firebase client SDK with the real
`firestore.spark.rules`. It covers:

- Valid atomic create, bearer join, non-admin leave, and Android-style transaction
  read/write sequences, including rule document-access budgets.
- Real email/password registration, sign-in, sign-out denial and sign-in recovery
  against the Auth emulator with Spark rules.
- Forged creator/admin UIDs, forged member UIDs/emails, role fields, mismatched
  membership identifiers and user pointers.
- Duplicate joins, concurrent duplicate joins, cross-household joins and races,
  two-household batches, pointer clearing/deletion and same-batch household swaps.
- Private household/member reads, invite-list queries (including document-ID
  filters), guesses and wrong-household invite substitution.
- Explicit admin transfer with 2, 3 and 5 members; denied outsider/member/former-admin
  transfers; denied missing successors; transfer/leave contention; denied
  sole-admin departure, other-member removal and household deletion.
- Atomic invite rotation, denied partial rotations, collisions, denied overwrites,
  denied retired-code reactivation/reuse, concurrent rotations and join/rotation
  races.
- Denied member/profile/schema/timestamp/counter/status/household-metadata tampering.

Race tests require a valid resulting state. Firestore may deny competing writes;
the UI must refresh/retry rather than assume every concurrent request succeeds.
Expected permission-denied messages in logs are successful adversarial checks.

## Preserved files and boundaries

Authentication sources, all eight UML models, the original optional Functions
source/tests and `firestore.rules` match their pre-refactor hashes. The optional
backend is not used by the Android Spark version. Its separate schema, rules and
test configuration remain available for a future deliberate migration.

Exact server-maintained counts/status and automatic admin succession/archive are
not implemented in Spark. Counts/status are derived from the member snapshot;
cached/pending data is marked. A sole admin cannot leave. Invitations remain
transferable bearer credentials; rules cannot prove random generation, prevent
a leaked valid code being used, or throttle every authenticated account globally.

The guarantees assume an empty initial database and exclusive use of the Spark
rules for client writes. Privileged administrative writes bypass these rules.
Physical-device UI behavior, production IAM/JWT configuration, App Check and live
rules have not been validated or changed.

## Reproduction and logs

See [HOUSEHOLD_SETUP.md](HOUSEHOLD_SETUP.md) for commands, schema, deployment review
instructions and detailed security limitations. Spark uses
`firebase.spark.json`/`firestore.spark.rules`; the optional backend uses
`firebase.json`/`firestore.rules`.

Local raw logs are available in the ignored workspace directory:

- `.firebase/spark-tests.log`
- `.firebase/functions-tests.log`

Publishing the Spark rules remains a separate, user-approved action.
