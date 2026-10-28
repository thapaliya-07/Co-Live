// Run from this folder: npm install && npm test   (needs Java 11+ for the emulator)
// Each test repeats a write the app makes in HouseholdRepository / ChoreRepository.
import { test, before, beforeEach, after } from 'node:test';
import { readFileSync } from 'node:fs';
import { initializeTestEnvironment, assertFails, assertSucceeds } from '@firebase/rules-unit-testing';
import {
  doc, getDoc, getDocs, setDoc, collection, runTransaction, serverTimestamp, Timestamp, deleteDoc, query, where,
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
