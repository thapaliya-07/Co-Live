# Co-Live

Android app for people who share a home: households, roommates, chores, and (coming) bills.
Java, Activities + Fragments, Material 3, Firebase Auth and Cloud Firestore.

## Run the app

1. Open the project in a current Android Studio (AGP 9.4, compile SDK 37, JDK 25 toolchain).
2. Run the `app` configuration. `app/google-services.json` points at the team Firebase project.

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
| Bills (placeholder) | `ui/BillsFragment` |

Firestore layout: `users/{uid}`, `households/{hid}`, `households/{hid}/members/{uid}` (a Roommate),
`households/{hid}/chores/{choreId}`, `householdInvites/{code}`.

Colors, type and shapes come from the theme (`values/themes.xml`, `values/styles.xml`, `values*/colors.xml`).
Use `?attr/textAppearance…` and `?attr/color…` in layouts rather than fixed styles or hex colors.
