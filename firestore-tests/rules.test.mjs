// Run from this folder: npm install && npm test   (needs Java 11+ for the emulator)
// Each test repeats a write the app makes in HouseholdRepository, ChoreRepository, BillRepository,
// GroceryRepository and AnnouncementRepository. The last section covers limits, roommates who
// moved out, and writes nobody is allowed to make.
import { test, before, beforeEach, after } from 'node:test';
import { readFileSync } from 'node:fs';
import { initializeTestEnvironment, assertFails, assertSucceeds } from '@firebase/rules-unit-testing';
import {
  doc, getDoc, getDocs, setDoc, updateDoc, collection, runTransaction, serverTimestamp, Timestamp, deleteDoc, query,
  where, deleteField,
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

function complete(fs, uid, cid, { points = 3, credit = true, next = false } = {}) {
  return runTransaction(fs, async (tx) => {
    const chore = await tx.get(doc(fs, 'households', HID, 'chores', cid));
    const me = await tx.get(doc(fs, 'households', HID, 'members', uid));
    tx.update(chore.ref, { status: 'done', completedBy: uid, completedAt: serverTimestamp() });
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

test('sign-up saves name and phone, only for yourself', async () => {
  await assertSucceeds(setDoc(doc(db('alice'), 'users', 'alice'),
    { uid: 'alice', displayName: 'Alice Doe', phone: '+1 555 0100', updatedAt: serverTimestamp() }, { merge: true }));
  await assertFails(setDoc(doc(db('mallory'), 'users', 'alice'), { displayName: 'Hacked' }, { merge: true }));
  await assertFails(setDoc(doc(db('alice'), 'users', 'alice'), { householdId: HID, membershipId: 'x' }, { merge: true }));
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

test('finishing a chore credits exactly its points to the person who did it', async () => {
  await houseWithTwo();
  const cid = await addChore(db('alice'), 'alice', 'bob');
  await assertFails(complete(db('alice'), 'alice', cid));
  await assertFails(complete(db('bob'), 'bob', cid, { credit: false }));
  await assertFails(complete(db('bob'), 'bob', cid, { points: 30 }));
  await assertSucceeds(complete(db('bob'), 'bob', cid, { next: true }));
  const bob = await getDoc(doc(db('bob'), 'households', HID, 'members', 'bob'));
  if (bob.data().chorePoints !== 3) throw new Error(`expected 3 points, got ${bob.data().chorePoints}`);
  await assertFails(complete(db('bob'), 'bob', cid));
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
    const changes = { [`shares.${payerId}.pendingCents`]: Math.max(0, share.pendingCents - amountCents) };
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

// ---------- Edge cases: limits, people who left, and things nobody may do ----------

const HID2 = 'BBBBBBBBBBBBBBBBBBBB';
const CODE2 = 'P4RT9WXY';

// HouseholdRepository.leave
function leaveHouse(fs, uid) {
  return runTransaction(fs, async (tx) => {
    await tx.get(doc(fs, 'users', uid));
    await tx.get(doc(fs, 'households', HID, 'members', uid));
    await tx.get(doc(fs, 'households', HID));
    tx.delete(doc(fs, 'households', HID, 'members', uid));
    tx.set(doc(fs, 'users', uid), { uid, householdId: null, membershipId: null, updatedAt: serverTimestamp() }, { merge: true });
  });
}

test('profiles are private, kept within limits, and never deleted', async () => {
  await assertSucceeds(createHousehold(db('alice'), 'alice'));
  await assertFails(getDoc(doc(db('bob'), 'users', 'alice')));
  await assertFails(setDoc(doc(db('alice'), 'users', 'alice'), { displayName: 'x'.repeat(61) }, { merge: true }));
  await assertFails(setDoc(doc(db('alice'), 'users', 'alice'), { phone: '1'.repeat(31) }, { merge: true }));
  await assertFails(setDoc(doc(db('alice'), 'users', 'alice'), { isAdmin: true }, { merge: true }));
  await assertFails(deleteDoc(doc(db('alice'), 'users', 'alice')));
});

test('only the admin renames the household, within the limits', async () => {
  await houseWithTwo();
  const house = (fs) => doc(fs, 'households', HID);
  await assertSucceeds(updateDoc(house(db('alice')), { name: 'Oak House', address: '2 Oak St' }));
  await assertFails(updateDoc(house(db('bob')), { name: 'Bob House', address: '2 Oak St' }));
  await assertFails(updateDoc(house(db('alice')), { name: '', address: '2 Oak St' }));
  await assertFails(updateDoc(house(db('alice')), { name: 'Oak House', address: 'x'.repeat(301) }));
  await assertFails(updateDoc(house(db('alice')), { creatorUid: 'bob' }));
  await assertFails(deleteDoc(house(db('alice'))));
});

test('you can only be in one household at a time', async () => {
  await houseWithTwo();
  await assertSucceeds(createHousehold(db('carol'), 'carol', HID2, CODE2));
  await assertFails(join(db('bob'), 'bob', CODE2, HID2));
  await assertFails(createHousehold(db('bob'), 'bob', 'CCCCCCCCCCCCCCCCCCCC', 'Q5SU2VZW'));
  await assertSucceeds(leaveHouse(db('bob'), 'bob'));
  await assertSucceeds(join(db('bob'), 'bob', CODE2, HID2));
});

test('new members start at zero points and only join as themselves', async () => {
  await assertSucceeds(createHousehold(db('alice'), 'alice'));
  const fs = db('carol');
  await assertFails(runTransaction(fs, async (tx) => {
    tx.set(doc(fs, 'households', HID, 'members', 'carol'), {
      uid: 'carol', email: 'carol@example.com', displayName: 'carol', chorePoints: 10, membershipId: 'm-carol',
      inviteCode: CODE, joinDate: serverTimestamp(),
    });
    tx.set(doc(fs, 'users', 'carol'), { uid: 'carol', householdId: HID, membershipId: 'm-carol', updatedAt: serverTimestamp() },
      { merge: true });
  }));
  // Mallory cannot sign Carol up.
  const mallory = db('mallory');
  await assertFails(setDoc(doc(mallory, 'households', HID, 'members', 'carol'), {
    uid: 'carol', email: 'carol@example.com', chorePoints: 0, membershipId: 'm-carol', inviteCode: CODE,
    joinDate: serverTimestamp(),
  }));
  await assertSucceeds(join(db('carol'), 'carol'));
});

test('members change their own display name and nothing else about anyone', async () => {
  await houseWithTwo();
  const member = (fs, uid) => doc(fs, 'households', HID, 'members', uid);
  await assertSucceeds(updateDoc(member(db('bob'), 'bob'), { displayName: 'Bobby' }));
  await assertFails(updateDoc(member(db('bob'), 'bob'), { displayName: 'x'.repeat(61) }));
  await assertFails(updateDoc(member(db('bob'), 'bob'), { email: 'admin@example.com' }));
  await assertFails(updateDoc(member(db('bob'), 'alice'), { displayName: 'Not Alice' }));
  await assertFails(deleteDoc(member(db('bob'), 'alice')));
});

test('a chore left behind by someone who moved out can be finished by anyone', async () => {
  await houseWithTwo();
  const cid = await addChore(db('alice'), 'alice', 'bob');
  await assertSucceeds(leaveHouse(db('bob'), 'bob'));
  await assertSucceeds(complete(db('alice'), 'alice', cid));
  const open = await addChore(db('alice'), 'alice', null);
  await join(db('carol'), 'carol');
  await assertSucceeds(complete(db('carol'), 'carol', open));
});

test('outsiders cannot finish, take or delete chores', async () => {
  await houseWithTwo();
  const cid = await addChore(db('alice'), 'alice', null);
  await assertFails(complete(db('mallory'), 'mallory', cid));
  await assertFails(updateDoc(doc(db('mallory'), 'households', HID, 'chores', cid), { assignedTo: 'mallory', status: 'pending' }));
  await assertFails(deleteDoc(doc(db('mallory'), 'households', HID, 'chores', cid)));
});

test('chores need a sensible title, frequency, effort and assignment', async () => {
  await houseWithTwo();
  await assertSucceeds(addChore(db('alice'), 'alice', 'bob', { title: 'x'.repeat(80), points: 10, frequency: 'monthly' }));
  await assertFails(addChore(db('alice'), 'alice', 'bob', { title: '' }));
  await assertFails(addChore(db('alice'), 'alice', 'bob', { title: 'x'.repeat(81) }));
  await assertFails(addChore(db('alice'), 'alice', 'bob', { description: 'x'.repeat(501) }));
  await assertFails(addChore(db('alice'), 'alice', 'bob', { frequency: 'hourly' }));
  await assertFails(addChore(db('alice'), 'alice', 'bob', { points: 0 }));
  await assertFails(addChore(db('alice'), 'alice', null, { status: 'pending' }));
  await assertFails(addChore(db('alice'), 'alice', 'bob', { status: 'done' }));
  await assertFails(addChore(db('alice'), 'alice', 'bob', { createdBy: 'bob' }));
  const cid = await addChore(db('alice'), 'alice', 'bob');
  await assertFails(updateDoc(doc(db('alice'), 'households', HID, 'chores', cid), { title: 'x'.repeat(81) }));
  await assertSucceeds(updateDoc(doc(db('alice'), 'households', HID, 'chores', cid), { title: 'Recycling', points: 2 }));
});

test('finished chores stay finished', async () => {
  await houseWithTwo();
  const cid = await addChore(db('alice'), 'alice', 'bob');
  await assertSucceeds(complete(db('bob'), 'bob', cid));
  await assertFails(updateDoc(doc(db('bob'), 'households', HID, 'chores', cid), { status: 'pending', assignedTo: 'bob' }));
});

test('bills need a title, a category and a real split type', async () => {
  await houseWithTwo();
  await assertFails(addBill(db('alice'), 'alice', { extra: { title: '' } }));
  await assertFails(addBill(db('alice'), 'alice', { extra: { title: 'x'.repeat(101) } }));
  await assertFails(addBill(db('alice'), 'alice', { category: '' }));
  await assertFails(addBill(db('alice'), 'alice', { category: 'x'.repeat(51) }));
  await assertFails(addBill(db('alice'), 'alice', { extra: { splitType: 'RANDOM' } }));
  await assertFails(addBill(db('alice'), 'alice', { extra: { status: 'SETTLED' } }));
  await assertFails(addBill(db('alice'), 'alice', { total: 1000000001, shares: { alice: 500000001, bob: 500000000 } }));
  await assertFails(addBill(db('alice'), 'alice', { shares: { bob: 3000 } }));
  // A bill only the payer shares in is settled straight away.
  await assertSucceeds(addBill(db('alice'), 'alice', { shares: { alice: 3000 } }));
});

test('only the roommate being paid confirms, and payments are never deleted', async () => {
  await houseWithTwo();
  await join(db('carol'), 'carol');
  const bid = await addBill(db('alice'), 'alice', { total: 3000, shares: { alice: 1000, bob: 1000, carol: 1000 } });
  await assertFails(pay(db('bob'), 'bob', bid, 0));
  await assertSucceeds(pay(db('bob'), 'bob', bid, 1000));
  const pid = await onlyPayment(db('bob'));
  await assertFails(resolve(db('carol'), pid, true));
  await assertFails(deleteDoc(doc(db('bob'), 'households', HID, 'payments', pid)));
  await assertFails(getDocs(collection(db('mallory'), 'households', HID, 'payments')));
  // Bob's share is pending, so he cannot pay it a second time before Alice answers.
  await assertFails(pay(db('bob'), 'bob', bid, 1000));
  await assertSucceeds(resolve(db('alice'), pid, true));
  const bill = await getDoc(doc(db('alice'), 'households', HID, 'bills', bid));
  if (bill.data().status !== 'OPEN') throw new Error('Carol still owes, so the bill should stay open');
});

test('if the buyer moved out, anyone can unclaim or buy the item', async () => {
  await houseWithTwo();
  const milk = await addItem(db('alice'), 'alice', { name: 'Milk', shared: false });
  const eggs = await addItem(db('alice'), 'alice', { name: 'Eggs', shared: false });
  for (const id of [milk, eggs]) {
    await updateDoc(doc(db('bob'), 'households', HID, 'groceries', id), { status: 'claimed', claimedBy: 'bob' });
  }
  await assertSucceeds(leaveHouse(db('bob'), 'bob'));
  await assertSucceeds(updateDoc(doc(db('alice'), 'households', HID, 'groceries', milk), { status: 'needed', claimedBy: null }));
  await assertSucceeds(checkout(db('alice'), 'alice', [{ id: eggs, price: 350 }]));
});

test('grocery names and quantities have limits', async () => {
  await houseWithTwo();
  await assertSucceeds(addItem(db('bob'), 'bob', { name: 'x'.repeat(60), quantity: 99 }));
  await assertFails(addItem(db('bob'), 'bob', { name: '' }));
  await assertFails(addItem(db('bob'), 'bob', { name: 'x'.repeat(61) }));
  await assertFails(addItem(db('bob'), 'bob', { quantity: 100 }));
  await assertFails(addItem(db('bob'), 'bob', { quantity: 1.5 }));
  await assertFails(addItem(db('bob'), 'bob', { shared: 'yes' }));
  const gid = await addItem(db('bob'), 'bob');
  await assertFails(updateDoc(doc(db('alice'), 'households', HID, 'groceries', gid), { name: 'Soap', quantity: 100, shared: true }));
});

test('a price cannot be negative and purchases are made in your own name', async () => {
  await houseWithTwo();
  const gid = await addItem(db('alice'), 'alice', { shared: false });
  const ref = doc(db('bob'), 'households', HID, 'groceries', gid);
  await assertFails(updateDoc(ref, { status: 'purchased', purchasedBy: 'bob', purchasedAt: serverTimestamp(), priceCents: -100,
    claimedBy: null, billId: null }));
  await assertFails(updateDoc(ref, { status: 'purchased', purchasedBy: 'alice', purchasedAt: serverTimestamp(), priceCents: 100,
    claimedBy: null, billId: null }));
  await assertSucceeds(updateDoc(ref, { status: 'purchased', purchasedBy: 'bob', purchasedAt: serverTimestamp(), priceCents: 100,
    claimedBy: null, billId: null }));
});

test('posts cannot be backdated and pins are true or false', async () => {
  await houseWithTwo();
  await assertFails(post(db('bob'), 'bob', { createdAt: Timestamp.fromDate(new Date(2020, 0, 1)) }));
  await assertFails(post(db('bob'), 'bob', { pinned: 'yes' }));
  await assertSucceeds(post(db('bob'), 'bob', { message: 'x'.repeat(500) }));
  const aid = await post(db('bob'), 'bob');
  await assertFails(updateDoc(doc(db('bob'), 'households', HID, 'announcements', aid), { message: '', editedAt: serverTimestamp() }));
});

test('invite codes: bad formats are refused and the live code stays on', async () => {
  await houseWithTwo();
  await assertFails(getDoc(doc(db('carol'), 'householdInvites', 'abc')));
  await assertFails(getDoc(doc(db('carol'), 'householdInvites', 'K7QM3XP0')));
  await assertFails(updateDoc(doc(db('bob'), 'householdInvites', CODE), { active: false }));
  // Even the admin can only switch a code off by replacing it.
  await assertFails(updateDoc(doc(db('alice'), 'householdInvites', CODE), { active: false }));
  await assertFails(updateDoc(doc(db('alice'), 'householdInvites', CODE), { householdId: HID2 }));
  await assertFails(deleteDoc(doc(db('alice'), 'householdInvites', CODE)));
});
