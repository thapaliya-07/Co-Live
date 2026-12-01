# Load test: many roommates at once

`simulate.mjs` pretends to be lots of phones using Co-Live at the same moment. It only ever talks to
the **local Firebase emulators** on your computer. It refuses to start otherwise, so it can never touch
the live project.

Each simulated person:

1. signs up (Auth) and saves a profile,
2. creates a household or joins one with its invite code (3 to 5 people per house),
3. opens the app with the same 10 live feeds as `SessionViewModel`,
4. taps random things in rounds, all at the same moment: chores, groceries (shared buys become a
   Common goods bill), bills, payments, confirming payments and posts on the board,
5. then whole houses clash on purpose: everyone finishes the same chore, buys the same item, pays the
   same bill while it is being confirmed, and someone leaves and rejoins while the admin changes the code,
6. and finally everyone settles up.

Every write is copied from the app's repositories and goes through `firestore.rules`, like a phone.
At the end it reads everything back and checks that money, chore points, groceries and memberships
add up (`check.mjs`, unit tested in `check.test.mjs`).

## Run it on your Mac

You need Node 18 or newer and Java 11 or newer (the emulators need Java). In Terminal:

```bash
cd ~/AndroidStudioProjects/CoLive-new
git pull
cd loadtest
npm install          # first time only
npm test             # the consistency checks' own tests, a few seconds
npm run load         # 1000 people; takes about 15 to 20 minutes
```

For a quicker look, use fewer people: `USERS=100 npm run load` (about a minute).
`ROUNDS=3` changes how many tapping rounds there are (default 6).

## Reading the results

- **ok / failed** for each action, with how long it took (p50 is typical, p95 is the slow end).
- **lost a race ... then: Already bought** means two phones did the same thing at the same instant.
  The rules blocked the late one's out-of-date write and, when tapped again, the app said so politely.
  That is correct behaviour.
- **RULES DENIED** means the rules refused a write twice in a row. Investigate those.
- **Transaction retries** is how often Firestore had to redo a step because another phone changed
  the same document first.
- **Consistency** must say everything adds up. Anything listed there is a real bug.
- **Reads** estimates what the Spark plan counts against its 50,000 reads a day.

The emulator runs on one computer, so its speed is not what real Firestore servers do. Use the timings
to compare runs, not as a promise.
