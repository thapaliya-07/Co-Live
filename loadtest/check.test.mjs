// Unit tests for the end-of-run consistency checks. Run with: npm test
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { checkHousehold } from './check.mjs';

const t = (ms) => ({ toMillis: () => ms });

function house(overrides = {}) {
  return {
    members: [
      { id: 'a', chorePoints: 3, joinDate: t(0) },
      { id: 'b', chorePoints: 0, joinDate: t(0) },
    ],
    chores: [{ id: 'c1', status: 'done', points: 3, completedBy: 'a', completedAt: t(10) }],
    bills: [{
      id: 'b1', paidBy: 'a', totalCents: 1000, amountPaidCents: 800, status: 'OPEN', category: 'Rent',
      shares: {
        a: { amountCents: 500, paidCents: 500, pendingCents: 0 },
        b: { amountCents: 500, paidCents: 300, pendingCents: 100 },
      },
    }],
    payments: [
      { billId: 'b1', payerId: 'b', amountCents: 300, status: 'CONFIRMED' },
      { billId: 'b1', payerId: 'b', amountCents: 100, status: 'PENDING' },
      { billId: 'b1', payerId: 'b', amountCents: 50, status: 'REJECTED' },
    ],
    groceries: [],
    ...overrides,
  };
}

test('a consistent household has no problems', () => {
  assert.deepEqual(checkHousehold(house()), []);
});

test('chore points that do not match finished chores are flagged', () => {
  const h = house();
  h.members[0].chorePoints = 6;
  assert.match(checkHousehold(h).join('\n'), /points/);
});

test('chores finished before a roommate rejoined do not count toward their new points', () => {
  const h = house();
  h.members[0].joinDate = t(20);
  h.members[0].chorePoints = 0;
  assert.deepEqual(checkHousehold(h), []);
});

test('a bill whose paid total drifts from its shares is flagged', () => {
  const h = house();
  h.bills[0].amountPaidCents = 900;
  assert.match(checkHousehold(h).join('\n'), /amountPaid/);
});

test('a share paid past what it owes is flagged', () => {
  const h = house();
  h.bills[0].shares.b.paidCents = 450;
  h.bills[0].amountPaidCents = 950;
  h.payments[0].amountCents = 450;
  assert.match(checkHousehold(h).join('\n'), /overpaid/);
});

test('pending money must match the pending payments', () => {
  const h = house();
  h.payments[1].status = 'CONFIRMED';
  const problems = checkHousehold(h).join('\n');
  assert.match(problems, /pending/);
  assert.match(problems, /confirmed/);
});

test('a fully paid bill must be settled and a settled bill fully paid', () => {
  const h = house();
  h.bills[0].status = 'SETTLED';
  assert.match(checkHousehold(h).join('\n'), /status/);
});

test('shared purchases must land on a Common goods bill paid by the buyer for the same total', () => {
  const bill = {
    id: 'g1', paidBy: 'a', totalCents: 400, amountPaidCents: 200, status: 'OPEN', category: 'Common goods',
    shares: { a: { amountCents: 200, paidCents: 200, pendingCents: 0 }, b: { amountCents: 200, paidCents: 0, pendingCents: 0 } },
  };
  const items = [
    { id: 'i1', status: 'purchased', shared: true, priceCents: 150, purchasedBy: 'a', billId: 'g1' },
    { id: 'i2', status: 'purchased', shared: true, priceCents: 250, purchasedBy: 'a', billId: 'g1' },
  ];
  assert.deepEqual(checkHousehold(house({ bills: [bill], payments: [], groceries: items })), []);

  const missing = items.map((i) => ({ ...i, billId: i.id === 'i2' ? null : i.billId }));
  assert.match(checkHousehold(house({ bills: [bill], payments: [], groceries: missing })).join('\n'), /no bill|total/);

  const otherBuyer = items.map((i) => ({ ...i, purchasedBy: 'b' }));
  assert.match(checkHousehold(house({ bills: [bill], payments: [], groceries: otherBuyer })).join('\n'), /buyer/);
});
