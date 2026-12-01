// Run from this folder: npm install && npm test   (needs Java 11+ for the emulator)
// Each test repeats a write the app makes in HouseholdRepository, ChoreRepository, BillRepository,
// GroceryRepository and AnnouncementRepository.
import { test, before, beforeEach, after } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { initializeTestEnvironment, assertFails, assertSucceeds } from '@firebase/rules-unit-testing';
import {
  doc, getDoc, getDocs, setDoc, updateDoc, collection, runTransaction, serverTimestamp, Timestamp, deleteDoc, query,
  where, deleteField, writeBatch, onSnapshot,
} from 'firebase/firestore';

let env;
const HID = 'AAAAAAAAAAAAAAAAAAAA';
const CODE = 'K7QM3XPA';

before(async () => {
  env = await initializeTestEnvironment({
    projectId: 'demo-co-live',
    firestore: { rules: readFileSync(new URL('../firestore.rules', import.meta.url), 'utf8') },
  });
});
beforeEach(async () => env.clearFirestore());
after(async () => env.cleanup());

const db = (uid) => env.authenticatedContext(uid, { email: `${uid}@example.com` }).firestore();

function createHousehold(fs, uid, hid = HID, code = CODE) {
  return runTransaction(fs, async (tx) => {
    await tx.get(doc(fs, 'users', uid));
    await tx.get(doc(fs, 'householdInvites', code));
    tx.set(doc(fs, 'households', hid), {
      name: 'Maple House', address: '1 Maple St', creatorUid: uid, adminUid: uid, inviteCode: code,
      createdDate: serverTimestamp(),
    });
    tx.set(doc(fs, 'householdInvites', code), { householdId: hid, active: true, createdDate: serverTimestamp() });
    tx.set(doc(fs, 'households', hid, 'members', uid), {
      uid, email: `${uid}@example.com`, displayName: uid, chorePoints: 0, membershipId: `m-${uid}`,
      inviteCode: code, joinDate: serverTimestamp(),
    });
    tx.set(doc(fs, 'users', uid), { uid, householdId: hid, membershipId: `m-${uid}`, updatedAt: serverTimestamp() },
      { merge: true });
  });
}

function join(fs, uid, code = CODE, hid = HID) {
  return runTransaction(fs, async (tx) => {
    await tx.get(doc(fs, 'users', uid));
    await tx.get(doc(fs, 'householdInvites', code));
    await tx.get(doc(fs, 'households', hid, 'members', uid));
    tx.set(doc(fs, 'households', hid, 'members', uid), {
      uid, email: `${uid}@example.com`, displayName: uid, chorePoints: 0, membershipId: `m-${uid}`,
      inviteCode: code, joinDate: serverTimestamp(),
    });
    tx.set(doc(fs, 'users', uid), { uid, householdId: hid, membershipId: `m-${uid}`, updatedAt: serverTimestamp() },
      { merge: true });
  });
}

function addChore(fs, uid, assignedTo, extra = {}) {
  const ref = doc(collection(fs, 'households', HID, 'chores'));
  return setDoc(ref, {
    title: 'Take out trash', description: '', dueDate: Timestamp.fromDate(new Date()), frequency: 'weekly', points: 3,
    assignedTo, status: assignedTo ? 'pending' : 'unassigned', createdBy: uid, createdAt: serverTimestamp(), ...extra,
  }).then(() => ref.id);
}

function complete(fs, uid, cid, { points = 3, credit = true, next = false, extra = {} } = {}) {
  return runTransaction(fs, async (tx) => {
    const chore = await tx.get(doc(fs, 'households', HID, 'chores', cid));
    const me = await tx.get(doc(fs, 'households', HID, 'members', uid));
    tx.update(chore.ref, { status: 'done', completedBy: uid, completedAt: serverTimestamp(), ...extra });
    if (credit) tx.update(me.ref, { chorePoints: (me.data().chorePoints || 0) + points, lastChoreId: cid });
    if (next) {
      tx.set(doc(collection(fs, 'households', HID, 'chores')), {
        title: 'Take out trash', description: '', dueDate: Timestamp.fromDate(new Date(Date.now() + 7 * 864e5)),
        frequency: 'weekly', points: 3, assignedTo: uid, status: 'pending', createdBy: uid, createdAt: serverTimestamp(),
      });
    }
  });
}

async function houseWithTwo() {
  await assertSucceeds(createHousehold(db('alice'), 'alice'));
  await assertSucceeds(join(db('bob'), 'bob'));
}

test('sign-up saves your name, only for yourself', async () => {
  await assertSucceeds(setDoc(doc(db('alice'), 'users', 'alice'),
    { uid: 'alice', displayName: 'Alice Doe', updatedAt: serverTimestamp() }, { merge: true }));
  await assertFails(setDoc(doc(db('mallory'), 'users', 'alice'), { displayName: 'Hacked' }, { merge: true }));
  await assertFails(setDoc(doc(db('alice'), 'users', 'alice'), { householdId: HID, membershipId: 'x' }, { merge: true }));
});

// Sign-up also stores the birth date (13+), the email and which Community Guidelines version was accepted, and when.
function isoYearsAgo(years, days = 0) {
  const d = new Date();
  d.setUTCFullYear(d.getUTCFullYear() - years);
  d.setUTCDate(d.getUTCDate() + days);
  return d.toISOString().slice(0, 10);
}

function fullProfile(uid, extra = {}) {
  return {
    uid, displayName: 'Alice Doe', email: `${uid}@example.com`, dateOfBirth: '2003-05-07',
    guidelinesVersion: 1, guidelinesAcceptedAt: serverTimestamp(), createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(), ...extra,
  };
}

test('sign-up saves birth date, email and the guidelines agreement', async () => {
  await assertSucceeds(setDoc(doc(db('alice'), 'users', 'alice'), fullProfile('alice'), { merge: true }));
  const saved = (await getDoc(doc(db('alice'), 'users', 'alice'))).data();
  if (saved.dateOfBirth !== '2003-05-07' || saved.guidelinesVersion !== 1 || !saved.guidelinesAcceptedAt) {
    throw new Error('profile fields were not stored');
  }
});

test('sign-up needs no phone number; accounts made earlier may still keep one', async () => {
  await assertSucceeds(setDoc(doc(db('alice'), 'users', 'alice'), fullProfile('alice')));
  const saved = (await getDoc(doc(db('alice'), 'users', 'alice'))).data();
  if ('phone' in saved) throw new Error('a phone number was stored');
  await assertSucceeds(setDoc(doc(db('bob'), 'users', 'bob'), fullProfile('bob', { phone: '+1 555 0100' })));
});

test('nobody under 13 can sign up, and birth dates must be real dates', async () => {
  await assertSucceeds(setDoc(doc(db('a'), 'users', 'a'), fullProfile('a', { dateOfBirth: isoYearsAgo(13, -2) })));
  await assertFails(setDoc(doc(db('b'), 'users', 'b'), fullProfile('b', { dateOfBirth: isoYearsAgo(12) })));
  await assertFails(setDoc(doc(db('b'), 'users', 'b'), fullProfile('b', { dateOfBirth: isoYearsAgo(13, 3) })));
  await assertFails(setDoc(doc(db('b'), 'users', 'b'), fullProfile('b', { dateOfBirth: isoYearsAgo(-1) })));
  await assertFails(setDoc(doc(db('b'), 'users', 'b'), fullProfile('b', { dateOfBirth: isoYearsAgo(125) })));
  for (const bad of ['2003-5-7', '2003-13-01', '2003-00-10', '2003-05-32', '07/05/2003', 20030507]) {
    await assertFails(setDoc(doc(db('b'), 'users', 'b'), fullProfile('b', { dateOfBirth: bad })));
  }
});

test('the agreement time comes from the server and versions only move forward', async () => {
  await assertFails(setDoc(doc(db('a'), 'users', 'a'),
    fullProfile('a', { guidelinesAcceptedAt: Timestamp.fromDate(new Date('2020-01-01')) })));
  await assertFails(setDoc(doc(db('a'), 'users', 'a'), fullProfile('a', { guidelinesVersion: 0 })));
  await assertFails(setDoc(doc(db('a'), 'users', 'a'), fullProfile('a', { guidelinesVersion: '1' })));
  await assertFails(setDoc(doc(db('a'), 'users', 'a'), fullProfile('a', { guidelinesAcceptedAt: null })));
  await assertSucceeds(setDoc(doc(db('a'), 'users', 'a'), fullProfile('a', { guidelinesVersion: 2 })));
  await assertFails(updateDoc(doc(db('a'), 'users', 'a'),
    { guidelinesVersion: 1, guidelinesAcceptedAt: serverTimestamp() }));
  await assertSucceeds(updateDoc(doc(db('a'), 'users', 'a'),
    { guidelinesVersion: 3, guidelinesAcceptedAt: serverTimestamp() }));
});

test('birth date and email cannot be changed or faked later', async () => {
  await assertSucceeds(setDoc(doc(db('a'), 'users', 'a'), fullProfile('a')));
  await assertFails(updateDoc(doc(db('a'), 'users', 'a'), { dateOfBirth: '1990-01-01' }));
  await assertFails(updateDoc(doc(db('a'), 'users', 'a'), { email: 'someone@else.com' }));
  await assertFails(updateDoc(doc(db('a'), 'users', 'a'), { createdAt: serverTimestamp() }));
  await assertFails(setDoc(doc(db('b'), 'users', 'b'), fullProfile('b', { email: 'not-me@example.com' })));
  await assertFails(setDoc(doc(db('b'), 'users', 'b'), fullProfile('b', { isAdmin: true })));
  await assertSucceeds(updateDoc(doc(db('a'), 'users', 'a'), { displayName: 'Alice D', updatedAt: serverTimestamp() }));
});

test('an older account adds its birth date and agreement after joining a house', async () => {
  await assertSucceeds(createHousehold(db('alice'), 'alice'));
  await assertSucceeds(setDoc(doc(db('alice'), 'users', 'alice'), {
    uid: 'alice', dateOfBirth: '1999-12-31', guidelinesVersion: 1, guidelinesAcceptedAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  }, { merge: true }));
  const saved = (await getDoc(doc(db('alice'), 'users', 'alice'))).data();
  if (saved.householdId !== HID || saved.dateOfBirth !== '1999-12-31') throw new Error('household pointer lost');
});

test('creating a household works and outsiders cannot read it', async () => {
  await assertSucceeds(createHousehold(db('alice'), 'alice'));
  await assertSucceeds(getDoc(doc(db('alice'), 'households', HID)));
  await assertFails(getDoc(doc(db('mallory'), 'households', HID)));
  await assertFails(getDocs(collection(db('mallory'), 'households', HID, 'members')));
});

test('cannot create a household on behalf of someone else', async () => {
  const fs = db('mallory');
  await assertFails(runTransaction(fs, async (tx) => {
    tx.set(doc(fs, 'households', HID), { name: 'X', address: 'Y', creatorUid: 'alice', adminUid: 'alice',
      inviteCode: CODE, createdDate: serverTimestamp() });
    tx.set(doc(fs, 'householdInvites', CODE), { householdId: HID, active: true, createdDate: serverTimestamp() });
  }));
});

test('joining needs the live invite code', async () => {
  await assertSucceeds(createHousehold(db('alice'), 'alice'));
  await assertFails(join(db('bob'), 'bob', 'ZZZZ2222'));
  await assertSucceeds(join(db('bob'), 'bob'));
  await assertSucceeds(getDocs(collection(db('bob'), 'households', HID, 'members')));
});

test('invite codes can be looked up one at a time but never listed', async () => {
  await assertSucceeds(createHousehold(db('alice'), 'alice'));
  await assertSucceeds(getDoc(doc(db('bob'), 'householdInvites', CODE)));
  await assertFails(getDocs(collection(db('bob'), 'householdInvites')));
});

test('admin replaces the invite code and the old one stops working', async () => {
  await houseWithTwo();
  const NEW = 'P4RT9WXY';
  const rotate = (fs) => runTransaction(fs, async (tx) => {
    await tx.get(doc(fs, 'households', HID));
    await tx.get(doc(fs, 'householdInvites', NEW));
    tx.set(doc(fs, 'householdInvites', NEW), { householdId: HID, active: true, createdDate: serverTimestamp() });
    tx.update(doc(fs, 'households', HID), { inviteCode: NEW });
    tx.update(doc(fs, 'householdInvites', CODE), { active: false });
  });
  await assertFails(rotate(db('bob')));
  await assertSucceeds(rotate(db('alice')));
  await assertFails(join(db('carol'), 'carol', CODE));
  await assertSucceeds(join(db('carol'), 'carol', NEW));
});

test('admin must hand over before leaving; members can leave', async () => {
  await houseWithTwo();
  const leave = (fs, uid) => runTransaction(fs, async (tx) => {
    await tx.get(doc(fs, 'users', uid));
    await tx.get(doc(fs, 'households', HID, 'members', uid));
    await tx.get(doc(fs, 'households', HID));
    tx.delete(doc(fs, 'households', HID, 'members', uid));
    tx.set(doc(fs, 'users', uid), { uid, householdId: null, membershipId: null, updatedAt: serverTimestamp() }, { merge: true });
  });
  await assertFails(leave(db('alice'), 'alice'));
  await assertSucceeds(leave(db('bob'), 'bob'));
  await assertFails(getDoc(doc(db('bob'), 'households', HID)));
});

test('admin rights go only to an existing member', async () => {
  await houseWithTwo();
  const fs = db('alice');
  await assertFails(runTransaction(fs, async (tx) => { tx.update(doc(fs, 'households', HID), { adminUid: 'mallory' }); }));
  await assertSucceeds(runTransaction(fs, async (tx) => { tx.update(doc(fs, 'households', HID), { adminUid: 'bob' }); }));
});

test('members add chores; outsiders cannot see or add them', async () => {
  await houseWithTwo();
  const cid = await assertSucceeds(addChore(db('alice'), 'alice', 'bob'));
  await assertSucceeds(getDocs(collection(db('bob'), 'households', HID, 'chores')));
  await assertFails(getDocs(collection(db('mallory'), 'households', HID, 'chores')));
  await assertFails(addChore(db('mallory'), 'mallory', 'mallory'));
  await assertFails(addChore(db('alice'), 'alice', 'mallory'));
  await assertFails(addChore(db('alice'), 'alice', 'bob', { points: 50 }));
  return cid;
});

test('a joined non-admin can create a chore assigned to the household admin', async () => {
  await houseWithTwo();
  const bob = db('bob');
  const profile = await getDoc(doc(bob, 'users', 'bob'));
  const hid = profile.data().householdId;
  assert.equal(hid, HID);
  const members = await getDocs(collection(bob, 'households', hid, 'members'));
  const ref = doc(collection(bob, 'households', hid, 'chores'));
  await assertSucceeds(runTransaction(bob, async (tx) => {
    // ChoreRepository reads each assignment candidate before writing the new chore.
    const candidates = await Promise.all(members.docs.map((member) => tx.get(member.ref)));
    assert.ok(candidates.every((member) => member.exists()));
    tx.set(ref, {
      title: 'Take out trash', description: '', dueDate: Timestamp.fromDate(new Date()), frequency: 'once',
      points: 2, assignedTo: 'alice', status: 'pending', createdBy: 'bob', createdAt: serverTimestamp(),
    });
  }));
  const created = await getDoc(doc(db('alice'), 'households', hid, 'chores', ref.id));
  assert.equal(created.data().createdBy, 'bob');
  assert.equal(created.data().assignedTo, 'alice');
  await assertFails(addChore(bob, 'alice', 'alice'));
});

test('a household member can finish another member’s assigned chore and gets credit once', { timeout: 15000 }, async (t) => {
  await houseWithTwo();
  const alice = db('alice');
  const cid = await addChore(alice, 'alice', 'alice');
  const ref = doc(alice, 'households', HID, 'chores', cid);
  const original = (await getDoc(ref)).data();
  await assertFails(complete(db('bob'), 'bob', cid, { credit: false }));
  await assertFails(complete(db('bob'), 'bob', cid, { points: 30 }));
  await assertFails(complete(db('bob'), 'bob', cid, { extra: { title: 'Changed title' } }));
  await assertFails(complete(db('bob'), 'bob', cid, { extra: { createdBy: 'bob' } }));
  const observedCompletion = new Promise((resolve, reject) => {
    const unsubscribe = onSnapshot(ref, (snapshot) => {
      if (snapshot.data()?.status === 'done') resolve(snapshot.data());
    }, reject);
    t.after(unsubscribe);
  });
  const [, observed] = await Promise.all([
    assertSucceeds(complete(db('bob'), 'bob', cid, { next: true })),
    observedCompletion,
  ]);
  assert.equal(observed.completedBy, 'bob');
  await assertFails(complete(alice, 'alice', cid, { next: true }));
  await assertFails(complete(db('bob'), 'bob', cid, { next: true }));

  const { status, completedBy, completedAt, ...unchanged } = (await getDoc(ref)).data();
  assert.equal(status, 'done');
  assert.equal(completedBy, 'bob');
  assert.ok(completedAt instanceof Timestamp);
  const { status: originalStatus, ...originalFields } = original;
  assert.equal(originalStatus, 'pending');
  assert.deepEqual(unchanged, originalFields);
  assert.equal((await getDoc(doc(alice, 'households', HID, 'members', 'bob'))).data().chorePoints, 3);
  assert.equal((await getDoc(doc(alice, 'households', HID, 'members', 'alice'))).data().chorePoints, 0);
  assert.equal((await getDocs(collection(alice, 'households', HID, 'chores'))).size, 2);

  const ownChore = await addChore(alice, 'alice', 'bob');
  await assertSucceeds(complete(alice, 'alice', ownChore));
});

test('outsiders cannot read or directly write chore completion fields', async () => {
  await houseWithTwo();
  const outsider = db('mallory');
  await assertSucceeds(createHousehold(outsider, 'mallory', 'BBBBBBBBBBBBBBBBBBBB', 'K7QM3XPB'));
  const cid = await addChore(db('alice'), 'alice', 'alice');
  for (const fs of [outsider, env.unauthenticatedContext().firestore()]) {
    const ref = doc(fs, 'households', HID, 'chores', cid);
    await assertFails(getDoc(ref));
    await assertFails(addChore(fs, 'mallory', null));
    await assertFails(updateDoc(ref, { status: 'done', completedBy: 'mallory', completedAt: serverTimestamp() }));
  }
});

test('points cannot be edited directly', async () => {
  await houseWithTwo();
  await assertFails(setDoc(doc(db('bob'), 'households', HID, 'members', 'bob'), { chorePoints: 999 }, { merge: true }));
  await assertFails(setDoc(doc(db('bob'), 'households', HID, 'members', 'alice'), { chorePoints: 0 }, { merge: true }));
});

test('unassigned chores can be taken and open chores handed over', async () => {
  await houseWithTwo();
  const cid = await addChore(db('alice'), 'alice', null);
  const fs = db('bob');
  await assertSucceeds(runTransaction(fs, async (tx) => {
    const c = await tx.get(doc(fs, 'households', HID, 'chores', cid));
    tx.update(c.ref, { assignedTo: 'bob', status: 'pending' });
  }));
  // Leaving roommate hands the chore to Alice before going.
  const released = await getDocs(query(collection(fs, 'households', HID, 'chores'),
    where('assignedTo', '==', 'bob'), where('status', '==', 'pending')));
  await assertSucceeds(runTransaction(fs, async (tx) => {
    for (const d of released.docs) tx.update(d.ref, { assignedTo: 'alice', status: 'pending' });
  }));
  await assertFails(runTransaction(fs, async (tx) => {
    tx.update(doc(fs, 'households', HID, 'chores', cid), { assignedTo: 'mallory', status: 'pending' });
  }));
});

test('only the creator or the admin deletes a chore', async () => {
  await houseWithTwo();
  const cid = await addChore(db('alice'), 'alice', 'bob');
  await assertFails(deleteDoc(doc(db('bob'), 'households', HID, 'chores', cid)));
  await assertSucceeds(deleteDoc(doc(db('alice'), 'households', HID, 'chores', cid)));
});

// ---------- Bills and payments (BillRepository) ----------

const billsOf = (fs) => collection(fs, 'households', HID, 'bills');

// BillRepository.addBill: the creator paid, so their share starts paid.
function addBill(fs, uid, { total = 3000, shares = { alice: 1500, bob: 1500 }, category = 'Utilities', extra = {} } = {}) {
  const ref = doc(billsOf(fs));
  const map = {};
  for (const [member, amount] of Object.entries(shares)) {
    map[member] = { email: `${member}@example.com`, amountCents: amount, paidCents: member === uid ? amount : 0, pendingCents: 0 };
  }
  const paid = shares[uid] || 0;
  return setDoc(ref, {
    title: 'Power', category, totalCents: total, dueDate: Timestamp.fromDate(new Date()), splitType: 'EQUAL',
    paidBy: uid, paidByEmail: `${uid}@example.com`, amountPaidCents: paid, status: paid >= total ? 'SETTLED' : 'OPEN',
    shares: map, createdAt: serverTimestamp(), ...extra,
  }).then(() => ref.id);
}

// BillRepository.makePayment
function pay(fs, uid, bid, amount, { pendingDelta = amount, payee } = {}) {
  return runTransaction(fs, async (tx) => {
    const bill = await tx.get(doc(fs, 'households', HID, 'bills', bid));
    const share = bill.data().shares[uid];
    tx.update(bill.ref, `shares.${uid}.pendingCents`, share.pendingCents + pendingDelta);
    tx.set(doc(collection(fs, 'households', HID, 'payments')), {
      billId: bid, billTitle: bill.data().title, payerId: uid, payerEmail: `${uid}@example.com`,
      payeeId: payee || bill.data().paidBy, payeeEmail: bill.data().paidByEmail, amountCents: amount, status: 'PENDING',
      paymentDate: serverTimestamp(),
    });
  });
}

// BillRepository.confirmPayment / rejectPayment
function resolve(fs, pid, confirm) {
  return runTransaction(fs, async (tx) => {
    const payment = await tx.get(doc(fs, 'households', HID, 'payments', pid));
    const { payerId, amountCents, billId } = payment.data();
    const bill = await tx.get(doc(fs, 'households', HID, 'bills', billId));
    const share = bill.data().shares[payerId];
    const changes = {
      resolvedPayer: payerId,
      [`shares.${payerId}.pendingCents`]: Math.max(0, share.pendingCents - amountCents),
    };
    if (confirm) {
      changes[`shares.${payerId}.paidCents`] = share.paidCents + amountCents;
      changes.amountPaidCents = bill.data().amountPaidCents + amountCents;
      const settled = Object.entries(bill.data().shares)
        .every(([u, s]) => (u === payerId ? share.paidCents + amountCents : s.paidCents) >= s.amountCents);
      if (settled) { changes.status = 'SETTLED'; changes.settledAt = serverTimestamp(); }
    }
    tx.update(bill.ref, changes);
    tx.update(payment.ref, { status: confirm ? 'CONFIRMED' : 'REJECTED', resolvedAt: serverTimestamp() });
  });
}

async function onlyPayment(fs) {
  const all = await getDocs(collection(fs, 'households', HID, 'payments'));
  return all.docs[0].id;
}

test('members add bills they paid; nobody adds one in someone else\'s name', async () => {
  await houseWithTwo();
  await assertSucceeds(addBill(db('alice'), 'alice'));
  await assertFails(addBill(db('mallory'), 'mallory', { shares: { mallory: 3000 } }));
  // Claiming Alice paid, or that Bob's share is already paid.
  const fs = db('bob');
  await assertFails(setDoc(doc(billsOf(fs)), {
    title: 'Fake', category: 'Other', totalCents: 1000, dueDate: Timestamp.now(), splitType: 'EQUAL', paidBy: 'alice',
    paidByEmail: 'a', amountPaidCents: 500, status: 'OPEN', createdAt: serverTimestamp(),
    shares: { alice: { email: 'a', amountCents: 500, paidCents: 500, pendingCents: 0 },
      bob: { email: 'b', amountCents: 500, paidCents: 0, pendingCents: 0 } },
  }));
  await assertFails(addBill(db('bob'), 'bob', { extra: { amountPaidCents: 3000 } }));
  await assertFails(addBill(db('alice'), 'alice', { total: 0 }));
});

test('paying a share: pending first, then the payee confirms and the bill settles', async () => {
  await houseWithTwo();
  const bid = await addBill(db('alice'), 'alice');
  await assertSucceeds(pay(db('bob'), 'bob', bid, 1500));
  const pid = await onlyPayment(db('bob'));
  await assertFails(resolve(db('bob'), pid, true));
  await assertSucceeds(resolve(db('alice'), pid, true));
  const bill = await getDoc(doc(db('alice'), 'households', HID, 'bills', bid));
  if (bill.data().status !== 'SETTLED') throw new Error(`expected SETTLED, got ${bill.data().status}`);
  await assertFails(resolve(db('alice'), pid, false));
});

test('a rejected payment can be paid again', async () => {
  await houseWithTwo();
  const bid = await addBill(db('alice'), 'alice');
  await assertSucceeds(pay(db('bob'), 'bob', bid, 1000));
  await assertSucceeds(resolve(db('alice'), await onlyPayment(db('bob')), false));
  await assertSucceeds(pay(db('bob'), 'bob', bid, 1500));
});

test('payers cannot mark their own share paid, overpay, or pay someone else', async () => {
  await houseWithTwo();
  const bid = await addBill(db('alice'), 'alice');
  const fs = db('bob');
  await assertFails(updateDoc(doc(fs, 'households', HID, 'bills', bid), { 'shares.bob.paidCents': 1500 }));
  await assertFails(updateDoc(doc(fs, 'households', HID, 'bills', bid), { status: 'SETTLED' }));
  await assertFails(updateDoc(doc(fs, 'households', HID, 'bills', bid), { title: 'Mine now' }));
  await assertFails(pay(fs, 'bob', bid, 1600));
  await assertFails(pay(fs, 'bob', bid, 1500, { pendingDelta: 100 }));
  await assertFails(pay(fs, 'bob', bid, 1500, { payee: 'bob' }));
  await assertFails(pay(db('alice'), 'alice', bid, 100));
});

test('only the payer edits a bill\'s details, and never the amount', async () => {
  await houseWithTwo();
  const bid = await addBill(db('alice'), 'alice');
  await assertSucceeds(updateDoc(doc(db('alice'), 'households', HID, 'bills', bid), { title: 'Electricity', category: 'Utilities' }));
  await assertFails(updateDoc(doc(db('alice'), 'households', HID, 'bills', bid), { totalCents: 1 }));
  await assertFails(deleteDoc(doc(db('alice'), 'households', HID, 'bills', bid)));
  await assertFails(getDocs(billsOf(db('mallory'))));
});

// A bill's agreed split is fixed once it is created. When the payee (the roommate who paid the bill)
// confirms or rejects a payment, only that one payer's settlement moves; the owed amounts cannot be
// rewritten, the payee's own share cannot change, and no unrelated share can be touched.
test('the payee resolving a payment cannot rewrite the agreed split', async () => {
  await houseWithTwo();
  const bid = await addBill(db('alice'), 'alice');       // 3000, split 1500/1500, Alice is payee
  await assertSucceeds(pay(db('bob'), 'bob', bid, 1500));
  const bill = (fs) => doc(fs, 'households', HID, 'bills', bid);
  const alice = db('alice');

  // Inflating Bob's owed amount under the cover of a resolve.
  await assertFails(updateDoc(bill(alice), { 'shares.bob.amountCents': 999999999 }));
  // Crediting Bob paid without any pending payment behind it.
  await assertFails(updateDoc(bill(alice), { 'shares.bob.paidCents': 1500, amountPaidCents: 3000 }));
  // Touching the payee's own share.
  await assertFails(updateDoc(bill(alice), { 'shares.alice.amountCents': 0, resolvedPayer: 'alice' }));
  // Changing a field other than paid/pending on the payer's share.
  await assertFails(updateDoc(bill(alice), { 'shares.bob.email': 'evil@x', resolvedPayer: 'bob' }));

  // The legitimate confirm still settles the bill.
  await assertSucceeds(resolve(alice, await onlyPayment(db('bob')), true));
});

test('a resolve moves only the one payer named, not several shares at once', async () => {
  await assertSucceeds(createHousehold(db('alice'), 'alice'));
  await assertSucceeds(join(db('bob'), 'bob'));
  await assertSucceeds(join(db('carol'), 'carol'));
  const bid = await addBill(db('alice'), 'alice',
    { total: 3000, shares: { alice: 1000, bob: 1000, carol: 1000 } });
  await assertSucceeds(pay(db('bob'), 'bob', bid, 1000));
  await assertSucceeds(pay(db('carol'), 'carol', bid, 1000));
  // Alice tries to clear both Bob and Carol in a single resolve write.
  await assertFails(updateDoc(doc(db('alice'), 'households', HID, 'bills', bid), {
    'shares.bob.pendingCents': 0, 'shares.bob.paidCents': 1000,
    'shares.carol.pendingCents': 0, 'shares.carol.paidCents': 1000,
    amountPaidCents: 3000,
  }));
});

// ---------- Groceries (GroceryRepository) ----------

const groceriesOf = (fs) => collection(fs, 'households', HID, 'groceries');

function addItem(fs, uid, extra = {}) {
  const ref = doc(groceriesOf(fs));
  return setDoc(ref, { name: 'Dish soap', quantity: 1, shared: true, addedBy: uid, status: 'needed',
    createdAt: serverTimestamp(), ...extra }).then(() => ref.id);
}

// GroceryRepository.purchase: items bought, shared ones on one Common goods bill.
function checkout(fs, uid, items, { category = 'Common goods', billPaidBy = uid, linkBill = true } = {}) {
  return runTransaction(fs, async (tx) => {
    const snaps = [];
    for (const { id } of items) snaps.push(await tx.get(doc(fs, 'households', HID, 'groceries', id)));
    const shared = items.filter((it, i) => snaps[i].data().shared).reduce((sum, it) => sum + it.price, 0);
    const billRef = doc(billsOf(fs));
    if (shared > 0) {
      const half = shared / 2;
      tx.set(billRef, {
        title: 'Dish soap', category, totalCents: shared, dueDate: Timestamp.now(), splitType: 'EQUAL',
        paidBy: billPaidBy, paidByEmail: `${uid}@example.com`, amountPaidCents: half, status: 'OPEN', createdAt: serverTimestamp(),
        shares: { alice: { email: 'a', amountCents: half, paidCents: uid === 'alice' ? half : 0, pendingCents: 0 },
          bob: { email: 'b', amountCents: half, paidCents: uid === 'bob' ? half : 0, pendingCents: 0 } },
      });
    }
    items.forEach((it, i) => {
      const onBill = snaps[i].data().shared && it.price > 0 && linkBill;
      tx.update(snaps[i].ref, { status: 'purchased', purchasedBy: uid, purchasedAt: serverTimestamp(), priceCents: it.price,
        claimedBy: null, billId: onBill ? billRef.id : null });
    });
  });
}

test('the list is shared within the household only', async () => {
  await houseWithTwo();
  const gid = await assertSucceeds(addItem(db('bob'), 'bob'));
  await assertSucceeds(getDocs(groceriesOf(db('alice'))));
  await assertFails(getDocs(groceriesOf(db('mallory'))));
  await assertFails(addItem(db('mallory'), 'mallory'));
  await assertFails(addItem(db('bob'), 'alice'));
  await assertFails(addItem(db('bob'), 'bob', { status: 'purchased' }));
  await assertFails(addItem(db('bob'), 'bob', { quantity: 0 }));
  await assertSucceeds(updateDoc(doc(db('alice'), 'households', HID, 'groceries', gid), { name: 'Dish soap (lemon)', quantity: 2, shared: true }));
});

test('claim and unclaim: one buyer at a time', async () => {
  await houseWithTwo();
  const gid = await addItem(db('alice'), 'alice');
  const ref = (fs) => doc(fs, 'households', HID, 'groceries', gid);
  await assertFails(updateDoc(ref(db('alice')), { status: 'claimed', claimedBy: 'bob' }));
  await assertSucceeds(updateDoc(ref(db('bob')), { status: 'claimed', claimedBy: 'bob' }));
  await assertFails(updateDoc(ref(db('alice')), { status: 'claimed', claimedBy: 'alice' }));
  await assertFails(updateDoc(ref(db('alice')), { status: 'needed', claimedBy: null }));
  await assertFails(checkout(db('alice'), 'alice', [{ id: gid, price: 400 }]));
  await assertSucceeds(updateDoc(ref(db('bob')), { status: 'needed', claimedBy: null }));
});

test('buying shared items makes one Common goods bill paid by the buyer', async () => {
  await houseWithTwo();
  const soap = await addItem(db('alice'), 'alice');
  const towels = await addItem(db('alice'), 'alice', { name: 'Paper towels' });
  const snack = await addItem(db('bob'), 'bob', { name: 'Chips', shared: false });
  await updateDoc(doc(db('bob'), 'households', HID, 'groceries', soap), { status: 'claimed', claimedBy: 'bob' });
  await assertSucceeds(checkout(db('bob'), 'bob', [{ id: soap, price: 400 }, { id: towels, price: 600 }, { id: snack, price: 250 }]));
  const bills = await getDocs(billsOf(db('alice')));
  if (bills.size !== 1 || bills.docs[0].data().totalCents !== 1000) throw new Error('expected one $10.00 bill');
  // Bought items are history: they cannot be bought or edited again.
  await assertFails(updateDoc(doc(db('alice'), 'households', HID, 'groceries', soap), { name: 'Other' }));
});

test('a purchase cannot point at someone else\'s bill or skip the bill', async () => {
  await houseWithTwo();
  const a = await addItem(db('alice'), 'alice');
  await assertFails(checkout(db('bob'), 'bob', [{ id: a, price: 400 }], { category: 'Rent' }));
  await assertFails(checkout(db('bob'), 'bob', [{ id: a, price: 400 }], { linkBill: false }));
  // Personal items and free shared items carry no bill.
  const b = await addItem(db('alice'), 'alice', { shared: false });
  await assertSucceeds(checkout(db('bob'), 'bob', [{ id: b, price: 300 }]));
  const c = await addItem(db('alice'), 'alice');
  await assertSucceeds(checkout(db('bob'), 'bob', [{ id: c, price: 0 }]));
});

test('items come off the list while open; history only by buyer, adder or admin', async () => {
  await houseWithTwo();
  const open = await addItem(db('alice'), 'alice');
  await assertSucceeds(deleteDoc(doc(db('bob'), 'households', HID, 'groceries', open)));
  await join(db('carol'), 'carol');
  const bought = await addItem(db('bob'), 'bob', { shared: false });
  await checkout(db('bob'), 'bob', [{ id: bought, price: 100 }]);
  await assertFails(deleteDoc(doc(db('carol'), 'households', HID, 'groceries', bought)));
  await assertSucceeds(deleteDoc(doc(db('alice'), 'households', HID, 'groceries', bought)));
});

// ---------- House board (AnnouncementRepository) ----------

const boardOf = (fs) => collection(fs, 'households', HID, 'announcements');

function post(fs, uid, extra = {}) {
  const ref = doc(boardOf(fs));
  return setDoc(ref, { message: 'Maintenance coming Friday', pinned: false, postedBy: uid, createdAt: serverTimestamp(), ...extra })
    .then(() => ref.id);
}

test('members post to their own board only', async () => {
  await houseWithTwo();
  await assertSucceeds(post(db('bob'), 'bob'));
  await assertSucceeds(getDocs(boardOf(db('alice'))));
  await assertFails(getDocs(boardOf(db('mallory'))));
  await assertFails(post(db('mallory'), 'mallory'));
  await assertFails(post(db('bob'), 'alice'));
  await assertFails(post(db('bob'), 'bob', { message: '' }));
  await assertFails(post(db('bob'), 'bob', { message: 'x'.repeat(501) }));
});

test('the author edits; the author or admin pins and deletes', async () => {
  await houseWithTwo();
  await join(db('carol'), 'carol');
  const aid = await post(db('bob'), 'bob');
  const ref = (fs) => doc(fs, 'households', HID, 'announcements', aid);
  await assertSucceeds(updateDoc(ref(db('bob')), { message: 'Maintenance moved to Saturday', pinned: true, editedAt: serverTimestamp() }));
  await assertFails(updateDoc(ref(db('alice')), { message: 'Edited by admin', editedAt: serverTimestamp() }));
  await assertFails(updateDoc(ref(db('carol')), { pinned: false }));
  await assertSucceeds(updateDoc(ref(db('alice')), { pinned: false }));
  await assertFails(updateDoc(ref(db('bob')), { postedBy: 'carol' }));
  await assertFails(deleteDoc(ref(db('carol'))));
  await assertSucceeds(deleteDoc(ref(db('alice'))));
});

test('edit profile: you rename yourself on your profile and membership in one write, nobody else', async () => {
  await assertSucceeds(setDoc(doc(db('alice'), 'users', 'alice'), fullProfile('alice')));
  await assertSucceeds(createHousehold(db('alice'), 'alice'));
  const fs = db('alice');
  const batch = writeBatch(fs);
  batch.set(doc(fs, 'users', 'alice'), { displayName: 'Alice Rivera', updatedAt: serverTimestamp() }, { merge: true });
  batch.update(doc(fs, 'households', HID, 'members', 'alice'), { displayName: 'Alice Rivera' });
  await assertSucceeds(batch.commit());
  // Names over 60 characters, other fields on the membership, and other people's names are refused.
  await assertFails(updateDoc(doc(db('alice'), 'households', HID, 'members', 'alice'), { displayName: 'x'.repeat(61) }));
  await assertFails(updateDoc(doc(db('alice'), 'households', HID, 'members', 'alice'),
    { displayName: 'Alice', chorePoints: 99 }));
  await assertFails(setDoc(doc(db('alice'), 'users', 'alice'), { displayName: 'x'.repeat(61) }, { merge: true }));
  await assertFails(updateDoc(doc(db('mallory'), 'households', HID, 'members', 'alice'), { displayName: 'Hacked' }));
});
