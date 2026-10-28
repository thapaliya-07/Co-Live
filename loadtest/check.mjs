// End-of-run consistency checks for one household, on plain document data (id + fields).
// Each returned string is one thing that should never happen, however many people tapped at once.

const millis = (ts) => (ts && typeof ts.toMillis === 'function' ? ts.toMillis() : 0);
const sum = (list, fn) => list.reduce((total, x) => total + fn(x), 0);

export function checkHousehold({ members, chores, bills, payments, groceries }) {
  const problems = [];

  // Chores: a roommate's points are the points of the chores they finished since they (re)joined.
  for (const m of members) {
    const earned = sum(
      chores.filter((c) => c.status === 'done' && c.completedBy === m.id && millis(c.completedAt) >= millis(m.joinDate)),
      (c) => c.points,
    );
    if ((m.chorePoints ?? 0) !== earned) {
      problems.push(`member ${m.id} has ${m.chorePoints} points but finished chores worth ${earned}`);
    }
  }

  // Bills and payments.
  for (const bill of bills) {
    const shares = Object.entries(bill.shares ?? {});
    const paid = sum(shares, ([, s]) => s.paidCents);
    if (bill.amountPaidCents !== paid) {
      problems.push(`bill ${bill.id} amountPaid ${bill.amountPaidCents} != shares paid ${paid}`);
    }
    if (sum(shares, ([, s]) => s.amountCents) !== bill.totalCents) {
      problems.push(`bill ${bill.id} shares do not add up to its total`);
    }
    const allPaid = shares.every(([, s]) => s.paidCents >= s.amountCents);
    if ((bill.status === 'SETTLED') !== allPaid) {
      problems.push(`bill ${bill.id} status ${bill.status} but all paid = ${allPaid}`);
    }
    for (const [uid, s] of shares) {
      if (s.paidCents + s.pendingCents > s.amountCents) problems.push(`bill ${bill.id} share ${uid} overpaid`);
      if (uid === bill.paidBy) continue;
      const mine = payments.filter((p) => p.billId === bill.id && p.payerId === uid);
      const pending = sum(mine.filter((p) => p.status === 'PENDING'), (p) => p.amountCents);
      const confirmed = sum(mine.filter((p) => p.status === 'CONFIRMED'), (p) => p.amountCents);
      if (s.pendingCents !== pending) {
        problems.push(`bill ${bill.id} share ${uid} pending ${s.pendingCents} != pending payments ${pending}`);
      }
      if (s.paidCents !== confirmed) {
        problems.push(`bill ${bill.id} share ${uid} paid ${s.paidCents} != confirmed payments ${confirmed}`);
      }
    }
  }

  // Groceries: shared priced purchases sit on a Common goods bill the buyer paid, for the same total.
  const byId = new Map(bills.map((b) => [b.id, b]));
  const onBills = new Map();
  for (const item of groceries.filter((g) => g.status === 'purchased' && g.shared && g.priceCents > 0)) {
    const bill = byId.get(item.billId);
    if (!bill) {
      problems.push(`grocery ${item.id} was bought as shared but has no bill`);
      continue;
    }
    if (bill.category !== 'Common goods') problems.push(`grocery ${item.id} is on a ${bill.category} bill`);
    if (bill.paidBy !== item.purchasedBy) problems.push(`grocery ${item.id} buyer is not the bill's payer`);
    onBills.set(bill.id, (onBills.get(bill.id) ?? 0) + item.priceCents);
  }
  for (const bill of bills.filter((b) => b.category === 'Common goods')) {
    if ((onBills.get(bill.id) ?? 0) !== bill.totalCents) {
      problems.push(`Common goods bill ${bill.id} total ${bill.totalCents} != its items ${onBills.get(bill.id) ?? 0}`);
    }
  }
  return problems;
}
