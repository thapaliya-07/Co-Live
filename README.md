# Co-Live

Android app for people who share a home: households, roommates, chores, bills and payments, a shared
grocery list and a house board.
Java, Activities + Fragments, Material 3, Firebase Auth and Cloud Firestore.

## Run the app

1. Open the project in a current Android Studio (AGP 9.4, compile SDK 37, JDK 25 toolchain).
2. Run the `app` configuration. `app/google-services.json` points at the team Firebase project.

## Tests

Unit tests live in `app/src/test` and run on your computer, no phone or emulator needed. They cover the
app's rules: bill splits and settling (`BillSplitter`, `BillLedger`), chore assignment and rotation
(`ChoreScheduler`), invite codes, the grocery-to-bill title, list order (`ui/Feeds`), who may do what
(`ui/HouseholdState`), form limits (`Validation`) and household loading (`HouseholdLoadState`).

- Android Studio: in the Project panel (Android view), right-click `com.example.co_live (test)` and choose
  **Run 'Tests in 'co_live''**.
- Terminal: `./gradlew testDebugUnitTest` (report in `app/build/reports/tests/testDebugUnitTest/index.html`).

Keep screen code thin: put a new rule in one of those plain Java classes and add a test next to it.
`Validation` limits must match `firestore.rules`.

### Integration tests (whole app, on the Android emulator)

`app/src/androidTest` runs the real app on a phone or emulator against local Firebase emulators, so it never
touches the team's real data. 38 tests:

| Test | What it proves |
| --- | --- |
| `integration/HouseholdFlowTest` | Create a home, join with the invite code (typed any way), bad codes, one home at a time, new code kills the old one, admin hand-over, leaving |
| `integration/ChoreFlowTest` | Fair assignment, points credited once, weekly chores come back for the other roommate, claiming, deleting, a leaving roommate's chores handed over |
| `integration/GroceryBillFlowTest` | A shopping trip becomes one Common goods bill, a roommate pays, the buyer confirms until settled, rejected payments, double-buying blocked |
| `integration/BoardFlowTest` | Posting, author-only edits, admin pins and removes, limits |
| `integration/LiveHouseholdTest` | Every tab's live feed passes the security rules and updates without a refresh |
| `AppJourneyTest` | Taps real screens: sign up, create a home, every tab, add a chore, log out, log in, error messages |

Outsiders being refused is checked in each area too.

1. Start the emulators and leave this window open (needs Java 11+ and Node 18+):
   ```
   cd firestore-tests
   npm install
   npm run emulators
   ```
2. Start the Pixel emulator in Android Studio. Then, in a second terminal at the project root:
   ```
   ./gradlew connectedDebugAndroidTest
   ```
   Or in Android Studio: right-click `com.example.co_live (androidTest)` and choose **Run 'Tests in 'co_live''**.
3. The report is at `app/build/reports/androidTests/connected/debug/index.html`.

The tests wipe the emulator data when they start, and sign the app out on the device. If the emulators are
not running, each test fails straight away with a message saying so. On a real phone, run
`adb reverse tcp:8080 tcp:8080 && adb reverse tcp:9099 tcp:9099` first and add
`-Pandroid.testInstrumentationRunnerArguments.emulatorHost=127.0.0.1` to the Gradle command.
Debug builds allow plain HTTP to the emulator host only (`app/src/debug`); release builds are unchanged.

## Security rules

All data access is checked by [`firestore.rules`](firestore.rules). Deploy them whenever they change:

```
npm install -g firebase-tools
firebase login
firebase deploy --only firestore:rules --project co-live-9cf7d
```

Rules tests replay the app's own writes against the emulator (needs Java 11+):

```
cd firestore-tests && npm install && npm test
```

## Where things live

| Area | Code |
| --- | --- |
| Sign-up, login | `AuthActivity`, `LoginActivity`, `RegisterActivity` |
| Household (create, join, leave, admin) | `HouseholdRepository`, `Household*Activity` |
| App shell and tabs | `MainActivity`, `ui/SessionViewModel` (one live view of the household for every tab) |
| Roommates | `ui/RoommatesFragment`, `ui/RoommateSheet`, `model/Roommate` |
| Chores | `ui/ChoresFragment`, `ui/AddChoreSheet`, `data/ChoreRepository`, `chore/ChoreScheduler` |
| Bills and payments | `ui/BillsFragment`, `AddBillActivity`, `BillDetailActivity`, `PaymentsActivity`, `data/BillRepository`, `data/BillSplitter`, `data/BillLedger` |
| Groceries | `ui/GroceryFragment`, `ui/GrocerySheet`, `ui/CheckoutSheet`, `data/GroceryRepository`, `model/GroceryItem` |
| House board (Announcements) | `ui/BoardSheet`, `ui/PostSheet`, board section of `ui/HomeFragment`, `data/AnnouncementRepository` |

Firestore layout: `users/{uid}`, `households/{hid}`, `householdInvites/{code}`, and under each household
`members/{uid}` (a Roommate), `chores/{id}`, `bills/{id}`, `payments/{id}`, `groceries/{id}`, `announcements/{id}`.

Buying shared grocery items creates one "Common goods" bill, split equally and paid by the buyer, in the
same transaction that marks the items bought. The rules only accept that link when the bill is new and
belongs to the buyer.

Colors, type and shapes come from the theme (`values/themes.xml`, `values/styles.xml`, `values*/colors.xml`).
Use `?attr/textAppearance…` and `?attr/color…` in layouts rather than fixed styles or hex colors.
