// Co-Live load test: many roommates using the app at the same moment, against the LOCAL Firebase
// emulators only (Auth on 9099, Firestore on 8080). Every write below copies what the Android
// repositories do (HouseholdRepository, ChoreRepository, GroceryRepository, BillRepository,
// AnnouncementRepository) and goes through firestore.rules, exactly like a phone would.
// Every user also keeps the same live listeners as SessionViewModel, so we can count reads.
//
// Run: npm run load            (1000 users)
//      USERS=200 npm run load  (smaller)
import { initializeApp, deleteApp } from 'firebase/app';
import { getAuth, connectAuthEmulator, createUserWithEmailAndPassword, updateProfile } from 'firebase/auth';
import {
  initializeFirestore, connectFirestoreEmulator, doc, collection, setDoc, updateDoc, deleteDoc,
  runTransaction, serverTimestamp, Timestamp, query, where, orderBy, limit, onSnapshot, getDocs, terminate,
} from 'firebase/firestore';
import { initializeApp as adminApp } from 'firebase-admin/app';
import { getFirestore as adminFirestore } from 'firebase-admin/firestore';
import { randomUUID } from 'node:crypto';
import { checkHousehold } from './check.mjs';

if (!process.env.FIRESTORE_EMULATOR_HOST || !process.env.FIREBASE_AUTH_EMULATOR_HOST) {
  console.error('Refusing to run: start it with "npm run load" so it only ever talks to the local emulators.');
  process.exit(1);
}

const PROJECT = 'demo-co-live';
const USERS = Number(process.env.USERS ?? 1000);
const ROUNDS = Number(process.env.ROUNDS ?? 6);
const [FS_HOST, FS_PORT] = process.env.FIRESTORE_EMULATOR_HOST.split(':');
const AUTH_URL = `http://${process.env.FIREBASE_AUTH_EMULATOR_HOST}`;

// ---------- metrics ----------

const stats = new Map(); // op -> { ok, latencies[], errors: Map(kind -> n), attempts }
const reads = { listenerDocs: 0, queryDocs: 0, txReads: 0 };

function stat(op) {
  if (!stats.has(op)) stats.set(op, { ok: 0, latencies: [], errors: new Map() });
  return stats.get(op);
}

class AppError extends Error {
  constructor(message, kind = 'expected') {
    super(message);
    this.kind = kind;
  }
}

function errorKind(e) {
  if (e instanceof AppError) return `${e.kind}: ${e.message}`;
  // Under heavy load the emulator's rules can fail to read a document another transaction holds.
  // That is the emulator running out of room, not the rules saying no.
  if (e?.code === 'permission-denied' && String(e.message).includes('Service call error')) return 'BUSY: rules could not read a locked document';
  if (e?.code === 'permission-denied') return 'RULES DENIED';
  if (e?.code === 'aborted') return 'BUSY: gave up after retries (app says "Something changed on another phone")';
  return `${e?.code ?? 'error'}: ${String(e?.message ?? e).slice(0, 90)}`;
}

const denials = [];

// A write the rules refuse is tried once more, the way the person would tap again. If the second
// try is refused politely by the app (e.g. "already bought"), the first one simply lost a race to
// another phone and the rules blocked its out-of-date write. Only refusals that repeat are real.
async function measure(op, fn) {
  const s = stat(op);
  const start = performance.now();
  const fail = (kind) => {
    s.errors.set(kind, (s.errors.get(kind) ?? 0) + 1);
    return undefined;
  };
  try {
    const result = await fn();
    s.ok++;
    return result ?? true;
  } catch (e) {
    if (e?.code !== 'permission-denied') return fail(errorKind(e));
    try {
      await sleep(500 + Math.random() * 1000);
      await fn();
      return fail('denied once, worked when tapped again');
    } catch (again) {
      if (again instanceof AppError) return fail(`lost a race (rules blocked the stale write), then: ${again.message}`);
      const kind = errorKind(again);
      if (kind === 'RULES DENIED' && denials.length < 20) denials.push(`${op}: ${again.message}`);
      return fail(kind);
    }
  } finally {
    s.latencies.push(performance.now() - start);
  }
}

// Wraps runTransaction to count how often the SDK had to retry because of contention.
const txStats = new Map(); // transaction -> { calls, attempts }

function tx(user, op, body) {
  if (!txStats.has(op)) txStats.set(op, { calls: 0, attempts: 0 });
  const s = txStats.get(op);
  s.calls++;
  return runTransaction(user.db, async (t) => {
    s.attempts++;
    const get = async (ref) => {
      reads.txReads++;
      return t.get(ref);
    };
    return body(t, get);
  });
}

// ---------- helpers copied from the app ----------

const ALPHABET = '23456789ABCDEFGHJKMNPQRSTUVWXYZ';
const newCode = () => Array.from({ length: 8 }, () => ALPHABET[Math.floor(Math.random() * ALPHABET.length)]).join('');
const pick = (list) => list[Math.floor(Math.random() * list.length)];
const chance = (p) => Math.random() < p;
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

function equalSplit(total, n) {
  const base = Math.floor(total / n);
  const rest = total % n;
  return Array.from({ length: n }, (_, i) => base + (i < rest ? 1 : 0));
}

function newBill(user, title, category, totalCents, members) {
  const amounts = equalSplit(totalCents, members.length);
  const shares = {};
  members.forEach((m, i) => {
    const payer = m.uid === user.uid;
    shares[m.uid] = { email: m.email, amountCents: amounts[i], paidCents: payer ? amounts[i] : 0, pendingCents: 0 };
  });
  if (!shares[user.uid]) throw new AppError('You must be part of the split.');
  const paid = Object.values(shares).reduce((t, s) => t + s.paidCents, 0);
  return {
    title, category, totalCents, dueDate: Timestamp.fromDate(new Date(Date.now() + 7 * 864e5)), splitType: 'EQUAL',
    paidBy: user.uid, paidByEmail: user.email, amountPaidCents: paid, status: paid >= totalCents ? 'SETTLED' : 'OPEN',
    shares, createdAt: serverTimestamp(),
  };
}

function pickAssignee(candidates) {
  let best = null;
  for (const c of candidates) {
    if (!best || c.points < best.points || (c.points === best.points && c.joined < best.joined)
        || (c.points === best.points && c.joined === best.joined && c.uid < best.uid)) best = c;
  }
  return best?.uid ?? null;
}

// ---------- one simulated phone ----------

async function makeUser(i) {
  const app = initializeApp({ apiKey: 'demo-key', projectId: PROJECT, authDomain: 'localhost' }, `u${i}`);
  const auth = getAuth(app);
  connectAuthEmulator(auth, AUTH_URL, { disableWarnings: true });
  const db = initializeFirestore(app, {});
  connectFirestoreEmulator(db, FS_HOST, Number(FS_PORT));
  return { i, app, auth, db, uid: null, email: `roommate${i}@colive.test`, hid: null, mid: null, feeds: {}, unsubs: [] };
}

const H = (u, ...path) => doc(u.db, 'households', u.hid, ...path);
const C = (u, name) => collection(u.db, 'households', u.hid, name);

async function signUp(u) {
  const cred = await createUserWithEmailAndPassword(u.auth, u.email, 'correct-horse-9');
  u.uid = cred.user.uid;
  await Promise.all([
    updateProfile(cred.user, { displayName: `Roommate ${u.i}` }),
    setDoc(doc(u.db, 'users', u.uid), { uid: u.uid, displayName: `Roommate ${u.i}`, phone: '555-0100', updatedAt: serverTimestamp() }, { merge: true }),
  ]);
}

function memberData(u, mid, code) {
  return { uid: u.uid, email: u.email, displayName: `Roommate ${u.i}`, chorePoints: 0, membershipId: mid, inviteCode: code, joinDate: serverTimestamp() };
}

async function createHousehold(u) {
  for (let attempt = 0; attempt < 5; attempt++) {
    const code = newCode();
    const mid = randomUUID();
    const house = doc(collection(u.db, 'households'));
    try {
      await tx(u, 'create household', async (t, get) => {
        const pointer = await get(doc(u.db, 'users', u.uid));
        const candidate = await get(doc(u.db, 'householdInvites', code));
        if (pointer.exists() && pointer.get('householdId') != null) throw new AppError('Already in a household.');
        if (candidate.exists()) throw new AppError('collision');
        t.set(house, { name: `House ${u.i}`, address: `${u.i} Calm Street`, creatorUid: u.uid, adminUid: u.uid, inviteCode: code, createdDate: serverTimestamp() });
        t.set(doc(u.db, 'householdInvites', code), { householdId: house.id, active: true, createdDate: serverTimestamp() });
        t.set(doc(house, 'members', u.uid), memberData(u, mid, code));
        t.set(doc(u.db, 'users', u.uid), { uid: u.uid, householdId: house.id, membershipId: mid, updatedAt: serverTimestamp() }, { merge: true });
      });
      u.hid = house.id;
      u.mid = mid;
      return code;
    } catch (e) {
      if (e?.message !== 'collision') throw e;
    }
  }
  throw new AppError('invite collisions');
}

async function join(u, code) {
  const mid = randomUUID();
  let hid;
  await tx(u, 'join household', async (t, get) => {
    const pointer = await get(doc(u.db, 'users', u.uid));
    const invite = await get(doc(u.db, 'householdInvites', code));
    if (pointer.exists() && pointer.get('householdId') != null) throw new AppError('Already in a household.');
    hid = invite.exists() && invite.get('active') === true ? invite.get('householdId') : null;
    if (!hid) throw new AppError('Invite is invalid or revoked.');
    const member = doc(u.db, 'households', hid, 'members', u.uid);
    if ((await get(member)).exists()) throw new AppError('Already a member.');
    t.set(member, memberData(u, mid, code));
    t.set(doc(u.db, 'users', u.uid), { uid: u.uid, householdId: hid, membershipId: mid, updatedAt: serverTimestamp() }, { merge: true });
  });
  u.hid = hid;
  u.mid = mid;
}

// The same listeners SessionViewModel keeps while the app is open.
function listen(u) {
  const feeds = {
    house: H(u),
    members: query(C(u, 'members'), orderBy('joinDate')),
    openChores: query(C(u, 'chores'), where('status', 'in', ['pending', 'unassigned'])),
    doneChores: query(C(u, 'chores'), orderBy('completedAt', 'desc'), limit(30)),
    openBills: query(C(u, 'bills'), where('status', '==', 'OPEN')),
    recentBills: query(C(u, 'bills'), orderBy('createdAt', 'desc'), limit(40)),
    toConfirm: query(C(u, 'payments'), where('payeeId', '==', u.uid), where('status', '==', 'PENDING')),
    board: query(C(u, 'announcements'), orderBy('createdAt', 'desc'), limit(50)),
    openGroceries: query(C(u, 'groceries'), where('status', 'in', ['needed', 'claimed'])),
    bought: query(C(u, 'groceries'), orderBy('purchasedAt', 'desc'), limit(30)),
  };
  const ready = [];
  for (const [key, ref] of Object.entries(feeds)) {
    ready.push(new Promise((resolve) => {
      let first = true;
      u.unsubs.push(onSnapshot(ref, (snap) => {
        if (key === 'house') {
          reads.listenerDocs += 1;
          u.feeds.house = snap.data();
        } else {
          // Firestore bills a listener for every document it sends: all of them first, then each change.
          reads.listenerDocs += first ? Math.max(1, snap.size) : snap.docChanges().length;
          u.feeds[key] = snap.docs.map((d) => ({ id: d.id, ...d.data() }));
        }
        if (first) {
          first = false;
          resolve();
        }
      }, (error) => {
        const s = stat('listener');
        const kind = errorKind(error);
        s.errors.set(kind, (s.errors.get(kind) ?? 0) + 1);
        if (first) {
          first = false;
          resolve();
        }
      }));
    }));
  }
  return Promise.all(ready);
}

function stopListening(u) {
  u.unsubs.forEach((stop) => stop());
  u.unsubs = [];
  u.feeds = {};
}

const membersOf = (u) => (u.feeds.members ?? []).map((m) => ({ uid: m.id, email: m.email }));

// ---------- the things people do (copied from the repositories) ----------

async function addChore(u) {
  const uids = membersOf(u).map((m) => m.uid);
  const ref = doc(C(u, 'chores'));
  await tx(u, 'add chore', async (t, get) => {
    const candidates = [];
    for (const uid of uids) {
      const m = await get(H(u, 'members', uid));
      if (m.exists()) candidates.push({ uid, points: m.get('chorePoints') ?? 0, joined: m.get('joinDate')?.toMillis() ?? Infinity });
    }
    const assignee = pickAssignee(candidates);
    t.set(ref, {
      title: pick(['Dishes', 'Trash', 'Vacuum', 'Bathroom', 'Laundry room']), description: '',
      dueDate: Timestamp.fromDate(new Date(Date.now() + 864e5)), frequency: pick(['once', 'daily', 'weekly', 'monthly']),
      points: 1 + Math.floor(Math.random() * 5), assignedTo: assignee, status: assignee ? 'pending' : 'unassigned',
      createdBy: u.uid, createdAt: serverTimestamp(),
    });
  });
}

async function completeChore(u, choreId) {
  const uids = membersOf(u).map((m) => m.uid);
  const choreRef = H(u, 'chores', choreId);
  const mine = H(u, 'members', u.uid);
  const next = doc(C(u, 'chores'));
  await tx(u, 'complete chore', async (t, get) => {
    const chore = await get(choreRef);
    const me = await get(mine);
    if (!chore.exists() || chore.get('status') === 'done') throw new AppError('This chore is already done.');
    if (!me.exists()) throw new AppError('You are no longer in this household.');
    const assignee = chore.get('assignedTo');
    if (assignee && assignee !== u.uid && (await get(H(u, 'members', assignee))).exists()) {
      throw new AppError('This chore belongs to another roommate.');
    }
    const points = chore.get('points');
    const frequency = chore.get('frequency');
    let rotation = null;
    if (frequency !== 'once') {
      rotation = [];
      for (const uid of uids) {
        const m = await get(H(u, 'members', uid));
        if (m.exists()) rotation.push({ uid, points: (m.get('chorePoints') ?? 0) + (uid === u.uid ? points : 0), joined: m.get('joinDate')?.toMillis() ?? Infinity });
      }
    }
    t.update(choreRef, { status: 'done', completedBy: u.uid, completedAt: serverTimestamp() });
    t.update(mine, { chorePoints: (me.get('chorePoints') ?? 0) + points, lastChoreId: choreId });
    if (rotation) {
      const assigneeNext = pickAssignee(rotation);
      t.set(next, {
        title: chore.get('title'), description: chore.get('description') ?? '',
        dueDate: Timestamp.fromDate(new Date(Date.now() + 7 * 864e5)), frequency, points,
        assignedTo: assigneeNext, status: assigneeNext ? 'pending' : 'unassigned', createdBy: u.uid, createdAt: serverTimestamp(),
      });
    }
  });
}

async function claimChore(u, choreId) {
  const ref = H(u, 'chores', choreId);
  await tx(u, 'claim chore', async (t, get) => {
    const chore = await get(ref);
    if (!chore.exists() || chore.get('status') === 'done') throw new AppError('This chore is already done.');
    const assignee = chore.get('assignedTo');
    if (assignee && assignee !== u.uid && (await get(H(u, 'members', assignee))).exists()) {
      throw new AppError('This chore belongs to another roommate.');
    }
    t.update(ref, { assignedTo: u.uid, status: 'pending' });
  });
}

async function addGrocery(u) {
  await setDoc(doc(C(u, 'groceries')), {
    name: pick(['Milk', 'Eggs', 'Rice', 'Dish soap', 'Toilet paper', 'Bread', 'Coffee']),
    quantity: 1 + Math.floor(Math.random() * 3), shared: chance(0.7), addedBy: u.uid, status: 'needed', createdAt: serverTimestamp(),
  });
}

async function claimGrocery(u, itemId) {
  const ref = H(u, 'groceries', itemId);
  await tx(u, 'claim grocery', async (t, get) => {
    const item = await get(ref);
    if (item.get('status') !== 'needed') throw new AppError('Someone is already getting this.');
    t.update(ref, { status: 'claimed', claimedBy: u.uid });
  });
}

async function purchase(u, itemIds) {
  const members = membersOf(u);
  const prices = itemIds.map(() => 100 + Math.floor(Math.random() * 1500));
  const bill = doc(C(u, 'bills'));
  await tx(u, 'buy groceries (+Common goods bill)', async (t, get) => {
    const items = [];
    for (const id of itemIds) items.push(await get(H(u, 'groceries', id)));
    let sharedTotal = 0;
    for (let i = 0; i < items.length; i++) {
      const item = items[i];
      if (!item.exists()) throw new AppError('This item was removed.');
      if (item.get('status') === 'purchased') throw new AppError('Already bought.');
      const claimer = item.get('claimedBy');
      if (item.get('status') === 'claimed' && claimer !== u.uid && (await get(H(u, 'members', claimer ?? '_'))).exists()) {
        throw new AppError('A roommate is already getting it.');
      }
      if (item.get('shared') === true) sharedTotal += prices[i];
    }
    let billId = null;
    if (sharedTotal > 0) {
      t.set(bill, newBill(u, 'Groceries', 'Common goods', sharedTotal, members));
      billId = bill.id;
    }
    items.forEach((item, i) => {
      const onBill = item.get('shared') === true && prices[i] > 0;
      t.update(item.ref, {
        status: 'purchased', purchasedBy: u.uid, purchasedAt: serverTimestamp(), priceCents: prices[i], claimedBy: null, billId: onBill ? billId : null,
      });
    });
  });
}

async function addBill(u) {
  const members = membersOf(u);
  await setDoc(doc(C(u, 'bills')), newBill(u, pick(['Rent', 'Internet', 'Power', 'Water']), 'Utilities', 2000 + Math.floor(Math.random() * 100000), members));
}

const payable = (s) => (s ? Math.max(0, s.amountCents - s.paidCents - s.pendingCents) : 0);

async function makePayment(u, billId, full) {
  const bill = H(u, 'bills', billId);
  const payment = doc(C(u, 'payments'));
  await tx(u, 'make payment', async (t, get) => {
    const snap = await get(bill);
    if (!snap.exists()) throw new AppError('Bill not found.');
    const data = snap.data();
    const share = data.shares?.[u.uid];
    if (data.status !== 'OPEN') throw new AppError('This bill is already settled.');
    if (!share || data.paidBy === u.uid) throw new AppError('You do not owe anything on this bill.');
    const left = payable(share);
    if (left <= 0) throw new AppError('Nothing left to pay (already pending).');
    const amount = full ? left : Math.max(1, Math.floor(left / 2));
    t.update(bill, { [`shares.${u.uid}.pendingCents`]: share.pendingCents + amount });
    t.set(payment, {
      billId, billTitle: data.title, payerId: u.uid, payerEmail: u.email, payeeId: data.paidBy, payeeEmail: data.paidByEmail,
      amountCents: amount, status: 'PENDING', paymentDate: serverTimestamp(),
    });
  });
}

async function resolvePayment(u, paymentId, confirm) {
  const payment = H(u, 'payments', paymentId);
  await tx(u, confirm ? 'confirm payment' : 'reject payment', async (t, get) => {
    const p = await get(payment);
    if (!p.exists()) throw new AppError('Payment not found.');
    if (p.get('status') !== 'PENDING') throw new AppError('This payment was already handled.');
    if (p.get('payeeId') !== u.uid) throw new AppError('Only the roommate being paid can confirm this payment.');
    const payer = p.get('payerId');
    const amount = p.get('amountCents');
    const billRef = H(u, 'bills', p.get('billId'));
    const bill = await get(billRef);
    const data = bill.data();
    const share = data?.shares?.[payer];
    if (!share) throw new AppError('Bill not found.');
    const changes = { [`shares.${payer}.pendingCents`]: Math.max(0, share.pendingCents - amount), resolvedPayer: payer };
    if (confirm) {
      const paid = share.paidCents + amount;
      changes[`shares.${payer}.paidCents`] = paid;
      changes.amountPaidCents = data.amountPaidCents + amount;
      const allPaid = Object.entries(data.shares).every(([uid, s]) => (uid === payer ? paid : s.paidCents) >= s.amountCents);
      if (allPaid) {
        changes.status = 'SETTLED';
        changes.settledAt = serverTimestamp();
      }
    }
    t.update(billRef, changes);
    t.update(payment, { status: confirm ? 'CONFIRMED' : 'REJECTED', resolvedAt: serverTimestamp() });
  });
}

async function post(u) {
  await setDoc(doc(C(u, 'announcements')), {
    message: pick(['Plumber comes Friday', 'Quiet hours tonight please', 'Who took my oat milk?', 'House dinner Sunday!']),
    pinned: chance(0.1), postedBy: u.uid, createdAt: serverTimestamp(),
  });
}

async function rotateInvite(u) {
  const code = newCode();
  await tx(u, 'new invite code', async (t, get) => {
    const pointer = await get(doc(u.db, 'users', u.uid));
    const member = await get(H(u, 'members', u.uid));
    if (!pointer.exists() || !member.exists() || pointer.get('membershipId') !== u.mid) throw new AppError('Membership changed.');
    const house = await get(H(u));
    if (house.get('adminUid') !== u.uid) throw new AppError('Only the admin can do this.');
    if ((await get(doc(u.db, 'householdInvites', code))).exists()) throw new AppError('collision');
    t.set(doc(u.db, 'householdInvites', code), { householdId: u.hid, active: true, createdDate: serverTimestamp() });
    t.update(H(u), { inviteCode: code });
    t.update(doc(u.db, 'householdInvites', house.get('inviteCode')), { active: false });
  });
  return code;
}

async function leave(u) {
  const remaining = membersOf(u).map((m) => m.uid).filter((x) => x !== u.uid);
  // releaseChoresOf: a query, then one transaction that hands the chores out.
  const open = await getDocs(query(C(u, 'chores'), where('assignedTo', '==', u.uid), where('status', '==', 'pending')));
  reads.queryDocs += Math.max(1, open.size);
  if (!open.empty) {
    await tx(u, 'hand over chores', async (t, get) => {
      const pool = [];
      for (const uid of remaining) {
        const m = await get(H(u, 'members', uid));
        if (m.exists()) pool.push({ uid, points: m.get('chorePoints') ?? 0, joined: m.get('joinDate')?.toMillis() ?? Infinity });
      }
      const still = [];
      for (const d of open.docs) {
        const c = await get(d.ref);
        if (c.exists() && c.get('status') === 'pending') still.push(c);
      }
      for (const c of still) {
        const a = pickAssignee(pool);
        const p = pool.find((x) => x.uid === a);
        if (p) p.points += c.get('points');
        t.update(c.ref, { assignedTo: a, status: a ? 'pending' : 'unassigned' });
      }
    });
  }
  await tx(u, 'leave household', async (t, get) => {
    const pointer = await get(doc(u.db, 'users', u.uid));
    const member = await get(H(u, 'members', u.uid));
    if (!pointer.exists() || !member.exists() || pointer.get('membershipId') !== u.mid) throw new AppError('Membership changed.');
    const house = await get(H(u));
    if (house.get('adminUid') === u.uid) throw new AppError('Admin must hand over first.');
    t.delete(H(u, 'members', u.uid));
    t.set(doc(u.db, 'users', u.uid), { uid: u.uid, householdId: null, membershipId: null, updatedAt: serverTimestamp() }, { merge: true });
  });
  u.hid = null;
  u.mid = null;
}

// One random tap, chosen from what the user can see on screen right now.
async function randomAction(u) {
  const f = u.feeds;
  const openChores = f.openChores ?? [];
  const mineOrFree = openChores.filter((c) => c.assignedTo === u.uid || !c.assignedTo);
  const free = openChores.filter((c) => !c.assignedTo);
  const needed = (f.openGroceries ?? []).filter((g) => g.status === 'needed');
  const myCart = (f.openGroceries ?? []).filter((g) => g.status === 'claimed' && g.claimedBy === u.uid);
  const owe = (f.openBills ?? []).filter((b) => b.paidBy !== u.uid && payable(b.shares?.[u.uid]) > 0);
  const toConfirm = f.toConfirm ?? [];
  const r = Math.random();
  if (toConfirm.length && r < 0.25) {
    const confirm = chance(0.85);
    return measure(confirm ? 'confirm payment' : 'reject payment', () => resolvePayment(u, pick(toConfirm).id, confirm));
  }
  if (owe.length && r < 0.4) return measure('make payment', () => makePayment(u, pick(owe).id, chance(0.6)));
  if (mineOrFree.length && r < 0.55) return measure('complete chore', () => completeChore(u, pick(mineOrFree).id));
  if (free.length && r < 0.6) return measure('claim chore', () => claimChore(u, pick(free).id));
  if (myCart.length + needed.length && r < 0.7) {
    const items = [...myCart.map((g) => g.id), ...needed.slice(0, 2).map((g) => g.id)];
    return measure('buy groceries (+Common goods bill)', () => purchase(u, items));
  }
  if (needed.length && r < 0.75) return measure('claim grocery', () => claimGrocery(u, pick(needed).id));
  if (r < 0.82) return measure('add grocery', () => addGrocery(u));
  if (r < 0.9) return measure('add chore', () => addChore(u));
  if (r < 0.95) return measure('post on board', () => post(u));
  return measure('add bill', () => addBill(u));
}

// ---------- the run ----------

function pct(sorted, p) {
  return sorted.length ? sorted[Math.min(sorted.length - 1, Math.floor(sorted.length * p))] : 0;
}

function report(title) {
  console.log(`\n=== ${title} ===`);
  console.log('operation'.padEnd(38), 'ok'.padStart(6), 'failed'.padStart(7), 'p50ms'.padStart(7), 'p95ms'.padStart(7), 'p99ms'.padStart(7));
  for (const [op, s] of stats) {
    const sorted = [...s.latencies].sort((a, b) => a - b);
    const failed = [...s.errors.values()].reduce((a, b) => a + b, 0);
    console.log(op.padEnd(38), String(s.ok).padStart(6), String(failed).padStart(7),
      pct(sorted, 0.5).toFixed(0).padStart(7), pct(sorted, 0.95).toFixed(0).padStart(7), pct(sorted, 0.99).toFixed(0).padStart(7));
    for (const [kind, n] of s.errors) console.log('    ', `${n} x ${kind}`);
  }
  console.log('\n=== Transaction retries (another phone changed the same documents first) ===');
  for (const [op, s] of txStats) {
    console.log(op.padEnd(38), `${s.calls} transactions, ${s.attempts - s.calls} retries`);
  }
}

async function phase(name, users, fn) {
  const start = performance.now();
  await Promise.all(users.map(fn));
  console.log(`${name}: ${((performance.now() - start) / 1000).toFixed(1)}s for ${users.length} users`);
}

async function main() {
  console.log(`Simulating ${USERS} roommates against the local emulators (${process.env.FIRESTORE_EMULATOR_HOST}).`);
  const users = await Promise.all(Array.from({ length: USERS }, (_, i) => makeUser(i)));

  // 1. Everyone signs up at the same moment.
  await phase('1. sign up', users, (u) => measure('sign up (+profile)', () => signUp(u)));
  const ready = users.filter((u) => u.uid);

  // 2. Households of 3 to 5: founders create, then everyone else joins at once.
  const groups = [];
  for (let i = 0; i < ready.length;) {
    const size = Math.min(ready.length - i, 3 + Math.floor(Math.random() * 3));
    groups.push(ready.slice(i, i + size));
    i += size;
  }
  const codes = new Map();
  await phase('2. create households', groups.map((g) => g[0]), async (u) => {
    const code = await measure('create household', () => createHousehold(u));
    if (code) codes.set(u, code);
  });
  await phase('3. join households', groups.flatMap((g) => g.slice(1).map((u) => [u, codes.get(g[0])])), ([u, code]) =>
    code ? measure('join household', () => join(u, code)) : undefined);
  const housed = ready.filter((u) => u.hid);

  // 4. Everyone opens the app: ten live listeners each, like SessionViewModel.
  const before = reads.listenerDocs;
  await phase('4. open app', housed, (u) => measure('open app (all 10 live feeds loaded)', () => listen(u)));
  const coldOpen = reads.listenerDocs - before;

  // 5. Rounds of everyone tapping something at the same time.
  for (let round = 1; round <= ROUNDS; round++) {
    await phase(`5.${round} everyone taps something`, housed, (u) => randomAction(u));
    await sleep(300); // let listeners catch up, like a person looking at the screen
  }

  // 6. Collisions on purpose, in every household at once.
  const houses = groups.filter((g) => g.every((u) => u.hid));
  await phase('6a. whole house finishes the same chore', houses, async (g) => {
    await measure('add chore', () => addChore(g[0]));
    await sleep(500);
    const target = (g[0].feeds.openChores ?? []).find((c) => !c.assignedTo || g.some((u) => u.uid === c.assignedTo));
    if (target) {
      // Everyone taps "done" together: exactly one may win, the rest must be told politely.
      await Promise.all(g.map((u) => measure('race: same chore', () => completeChore(u, target.id))));
    }
  });
  await phase('6b. whole house buys the same item', houses, async (g) => {
    await measure('add grocery', () => addGrocery(g[0]));
    await sleep(500);
    const item = (g[0].feeds.openGroceries ?? []).find((x) => x.status === 'needed');
    if (item) await Promise.all(g.map((u) => measure('race: same grocery', () => purchase(u, [item.id]))));
  });
  await phase('6c. everyone pays the same bill while it is confirmed', houses, async (g) => {
    await measure('add bill', () => addBill(g[0]));
    await sleep(500);
    const bill = (g[0].feeds.openBills ?? []).find((b) => b.paidBy === g[0].uid);
    if (!bill) return;
    await Promise.all(g.slice(1).map((u) => measure('race: pay same bill', () => makePayment(u, bill.id, false))));
    await sleep(500);
    await Promise.all([
      ...(g[0].feeds.toConfirm ?? []).map((p) => measure('race: confirm while paying', () => resolvePayment(g[0], p.id, true))),
      ...g.slice(1).map((u) => measure('race: pay same bill', () => makePayment(u, bill.id, true))),
    ]);
  });
  await phase('6d. admin changes the code while someone leaves and rejoins', houses.filter((g) => g.length >= 3), async (g) => {
    const leaver = g[g.length - 1];
    const left = await measure('leave household', () => leave(leaver));
    stopListening(leaver);
    const [newCodeValue] = await Promise.all([
      measure('new invite code', () => rotateInvite(g[0])),
      left === undefined ? null : measure('rejoin with old code', () => join(leaver, codes.get(g[0]))),
    ]);
    // If the old code lost the race, the friend asks for the new one.
    if (newCodeValue && !leaver.hid) await measure('rejoin with new code', () => join(leaver, newCodeValue));
    if (leaver.hid) await listen(leaver);
  });

  // 7. Everyone settles up: pay everything owed, then payees confirm all.
  await sleep(1000);
  await phase('7a. settle: pay everything', housed, async (u) => {
    for (const b of (u.feeds.openBills ?? []).filter((b) => b.paidBy !== u.uid && payable(b.shares?.[u.uid]) > 0)) {
      await measure('settle: pay', () => makePayment(u, b.id, true));
    }
  });
  await sleep(1500);
  await phase('7b. settle: confirm everything', housed, async (u) => {
    for (const p of u.feeds.toConfirm ?? []) await measure('settle: confirm', () => resolvePayment(u, p.id, true));
  });
  await sleep(1500);

  const totalListenerReads = reads.listenerDocs;
  users.forEach(stopListening);

  report('Results');
  if (denials.length) console.log('\nFirst rules denials:\n  ' + denials.join('\n  '));

  // 8. Check every household's numbers add up, reading directly (admin, no rules).
  adminApp({ projectId: PROJECT });
  const admin = adminFirestore();
  const all = async (hid, name) => (await admin.collection(`households/${hid}/${name}`).get()).docs.map((d) => ({ id: d.id, ...d.data() }));
  const hids = (await admin.collection('households').get()).docs.map((d) => d.id);
  let problems = [];
  let docCount = 0;
  for (const hid of hids) {
    const data = Object.fromEntries(await Promise.all(['members', 'chores', 'bills', 'payments', 'groceries', 'announcements'].map(async (n) => [n, await all(hid, n)])));
    docCount += Object.values(data).reduce((t, l) => t + l.length, 1);
    problems.push(...checkHousehold(data).map((p) => `${hid}: ${p}`));
  }
  const pointers = (await admin.collection('users').get()).docs;
  for (const p of pointers) {
    const { householdId, membershipId } = p.data();
    if (!householdId) continue;
    const m = await admin.doc(`households/${householdId}/members/${p.id}`).get();
    if (!m.exists || m.get('membershipId') !== membershipId) problems.push(`user ${p.id} points at a household they are not in`);
  }
  const openBills = (await admin.collectionGroup('bills').where('status', '==', 'OPEN').get()).size;
  console.log(`\n=== Consistency: ${hids.length} households, ${pointers.length} users, ${docCount} documents, ${openBills} bills still open ===`);
  console.log(problems.length ? `${problems.length} PROBLEMS:\n  ${problems.slice(0, 40).join('\n  ')}` : 'All money, points, groceries and memberships add up.');

  console.log('\n=== Reads (what the Spark plan counts) ===');
  console.log(`Opening the app once, all ${housed.length} users: ${coldOpen} document reads (${(coldOpen / housed.length).toFixed(0)} per user)`);
  console.log(`Listener reads for the whole run: ${totalListenerReads} (${(totalListenerReads / housed.length).toFixed(0)} per user)`);
  console.log(`Transaction reads: ${reads.txReads}, one-off query reads: ${reads.queryDocs}`);

  await Promise.all(users.map(async (u) => { await terminate(u.db); await deleteApp(u.app); }));
  process.exit(problems.length || [...stats.values()].some((s) => s.errors.has('RULES DENIED')) ? 1 : 0);
}

main().catch((e) => {
  console.error(e);
  process.exit(2);
});
