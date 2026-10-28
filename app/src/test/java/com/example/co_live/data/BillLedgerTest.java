package com.example.co_live.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.example.co_live.data.BillLedger.PaymentCheck;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;

/** Bill.splitBill(), Payment.makePayment() and confirmPayment(), and Roommate.viewBalance(). */
public class BillLedgerTest {
    private static Map<String, Object> share(long amount, long paid, long pending) {
        Map<String, Object> share = new HashMap<>();
        share.put("email", "x@example.com");
        share.put("amountCents", amount);
        share.put("paidCents", paid);
        share.put("pendingCents", pending);
        return share;
    }

    /** Alice paid a $30.00 bill split three ways; Bob and Carol owe her $10.00 each. */
    private static Map<String, Object> bill() {
        Map<String, Object> shares = new HashMap<>();
        shares.put("alice", share(1000, 1000, 0));
        shares.put("bob", share(1000, 0, 0));
        shares.put("carol", share(1000, 0, 0));
        Map<String, Object> bill = new HashMap<>();
        bill.put("paidBy", "alice");
        bill.put("status", BillRepository.OPEN);
        bill.put("totalCents", 3000L);
        bill.put("amountPaidCents", 1000L);
        bill.put("shares", shares);
        return bill;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> shareOf(Map<String, Object> bill, String uid) {
        return (Map<String, Object>) ((Map<String, Object>) bill.get("shares")).get(uid);
    }

    private static List<BillRepository.Member> members(String... uids) {
        BillRepository.Member[] list = new BillRepository.Member[uids.length];
        for (int i = 0; i < uids.length; i++) list[i] = new BillRepository.Member(uids[i], uids[i] + "@example.com");
        return Arrays.asList(list);
    }

    // ---------- Reading amounts safely ----------

    @Test
    public void cents_readsAnyNumberAndDefaultsToZero() {
        Map<String, Object> data = new HashMap<>();
        data.put("long", 1250L);
        data.put("int", 7);
        data.put("text", "12");
        assertEquals(1250, BillLedger.cents(data, "long"));
        assertEquals(7, BillLedger.cents(data, "int"));
        assertEquals(0, BillLedger.cents(data, "text"));
        assertEquals(0, BillLedger.cents(data, "missing"));
        assertEquals(0, BillLedger.cents(null, "long"));
    }

    @Test
    public void shares_handlesMissingOrBrokenData() {
        assertTrue(BillLedger.shares(null).isEmpty());
        assertTrue(BillLedger.shares(new HashMap<>()).isEmpty());
        Map<String, Object> broken = new HashMap<>();
        broken.put("shares", "not a map");
        assertTrue(BillLedger.shares(broken).isEmpty());
        assertNull(BillLedger.share(bill(), "mallory"));
        assertNull(BillLedger.share(bill(), null));
        assertNull(BillLedger.asMap(42));
    }

    @Test
    public void remaining_ignoresPendingButPayableDoesNot() {
        Map<String, Object> share = share(1000, 200, 300);
        assertEquals(800, BillLedger.remaining(share));
        assertEquals(500, BillLedger.payable(share));
        assertEquals(0, BillLedger.remaining(null));
        assertEquals(0, BillLedger.payable(null));
    }

    @Test
    public void remaining_neverGoesNegative() {
        assertEquals(0, BillLedger.remaining(share(1000, 1200, 0)));
        assertEquals(0, BillLedger.payable(share(1000, 900, 300)));
    }

    // ---------- Adding a bill ----------

    @Test
    public void newShares_payersShareStartsPaid() {
        Map<String, Object> shares = BillLedger.newShares("alice", members("alice", "bob"), new long[] {1500, 1500});
        assertEquals(2, shares.size());
        Map<String, Object> alice = BillLedger.asMap(shares.get("alice"));
        Map<String, Object> bob = BillLedger.asMap(shares.get("bob"));
        assertEquals(1500, BillLedger.cents(alice, "paidCents"));
        assertEquals(0, BillLedger.cents(bob, "paidCents"));
        assertEquals(0, BillLedger.cents(bob, "pendingCents"));
        assertEquals("bob@example.com", bob.get("email"));
        assertEquals(1500, BillLedger.paidCents(shares));
    }

    @Test(expected = IllegalArgumentException.class)
    public void newShares_payerMustBeInTheSplit() {
        BillLedger.newShares("alice", members("bob", "carol"), new long[] {500, 500});
    }

    @Test(expected = IllegalArgumentException.class)
    public void newShares_needsOneAmountPerMember() {
        BillLedger.newShares("alice", members("alice", "bob"), new long[] {1000});
    }

    @Test
    public void statusFor_settledOnlyWhenEverythingIsPaid() {
        assertEquals(BillRepository.OPEN, BillLedger.statusFor(3000, 1000));
        assertEquals(BillRepository.SETTLED, BillLedger.statusFor(3000, 3000));
        // A bill only the payer shares in is settled the moment it is added.
        Map<String, Object> solo = BillLedger.newShares("alice", members("alice"), new long[] {3000});
        assertEquals(BillRepository.SETTLED, BillLedger.statusFor(3000, BillLedger.paidCents(solo)));
    }

    // ---------- Making a payment ----------

    @Test
    public void checkPayment_acceptsUpToWhatIsOwed() {
        assertEquals(PaymentCheck.OK, BillLedger.checkPayment(bill(), "bob", 1));
        assertEquals(PaymentCheck.OK, BillLedger.checkPayment(bill(), "bob", 1000));
    }

    @Test
    public void checkPayment_rejectsZeroNegativeAndOverpaying() {
        assertEquals(PaymentCheck.BAD_AMOUNT, BillLedger.checkPayment(bill(), "bob", 0));
        assertEquals(PaymentCheck.BAD_AMOUNT, BillLedger.checkPayment(bill(), "bob", -100));
        assertEquals(PaymentCheck.BAD_AMOUNT, BillLedger.checkPayment(bill(), "bob", 1001));
    }

    @Test
    public void checkPayment_pendingMoneyCannotBePaidTwice() {
        Map<String, Object> bill = bill();
        shareOf(bill, "bob").put("pendingCents", 600L);
        assertEquals(PaymentCheck.OK, BillLedger.checkPayment(bill, "bob", 400));
        assertEquals(PaymentCheck.BAD_AMOUNT, BillLedger.checkPayment(bill, "bob", 401));
    }

    @Test
    public void checkPayment_payerAndOutsidersOweNothing() {
        assertEquals(PaymentCheck.NOTHING_OWED, BillLedger.checkPayment(bill(), "alice", 100));
        assertEquals(PaymentCheck.NOTHING_OWED, BillLedger.checkPayment(bill(), "mallory", 100));
    }

    @Test
    public void checkPayment_settledBillsTakeNoMoney() {
        Map<String, Object> bill = bill();
        bill.put("status", BillRepository.SETTLED);
        assertEquals(PaymentCheck.SETTLED, BillLedger.checkPayment(bill, "bob", 100));
    }

    // ---------- Confirming or rejecting ----------

    @Test
    public void resolve_confirmMovesPendingToPaid() {
        Map<String, Object> bill = bill();
        shareOf(bill, "bob").put("pendingCents", 600L);
        Map<String, Object> changes = BillLedger.resolve(bill, "bob", 600, true);
        assertEquals(0L, changes.get("shares.bob.pendingCents"));
        assertEquals(600L, changes.get("shares.bob.paidCents"));
        assertEquals(1600L, changes.get("amountPaidCents"));
        assertFalse("Carol still owes, so the bill stays open", changes.containsKey("status"));
    }

    @Test
    public void resolve_rejectOnlyClearsPending() {
        Map<String, Object> bill = bill();
        shareOf(bill, "bob").put("pendingCents", 600L);
        Map<String, Object> changes = BillLedger.resolve(bill, "bob", 600, false);
        assertEquals(Collections.<String, Object>singletonMap("shares.bob.pendingCents", 0L), changes);
    }

    @Test
    public void resolve_lastShareSettlesTheBill() {
        Map<String, Object> bill = bill();
        shareOf(bill, "carol").put("paidCents", 1000L);
        bill.put("amountPaidCents", 2000L);
        shareOf(bill, "bob").put("pendingCents", 1000L);
        Map<String, Object> changes = BillLedger.resolve(bill, "bob", 1000, true);
        assertEquals(BillRepository.SETTLED, changes.get("status"));
        assertEquals(3000L, changes.get("amountPaidCents"));
    }

    @Test
    public void resolve_partialPaymentDoesNotSettle() {
        Map<String, Object> bill = bill();
        shareOf(bill, "carol").put("paidCents", 1000L);
        shareOf(bill, "bob").put("pendingCents", 999L);
        assertFalse(BillLedger.resolve(bill, "bob", 999, true).containsKey("status"));
    }

    @Test
    public void resolve_pendingNeverGoesBelowZero() {
        Map<String, Object> changes = BillLedger.resolve(bill(), "bob", 500, false);
        assertEquals(0L, changes.get("shares.bob.pendingCents"));
    }

    @Test
    public void allSharesPaid_countsTheUpdatedShare() {
        Map<String, Object> shares = BillLedger.shares(bill());
        assertFalse(BillLedger.allSharesPaid(shares, "bob", 1000));
        BillLedger.asMap(shares.get("carol")).put("paidCents", 1000L);
        assertTrue(BillLedger.allSharesPaid(shares, "bob", 1000));
        assertFalse(BillLedger.allSharesPaid(shares, "bob", 999));
    }

    // ---------- Balances ----------

    @Test
    public void owedBy_and_owedToPayer() {
        Map<String, Object> bill = bill();
        shareOf(bill, "bob").put("paidCents", 400L);
        assertEquals(600, BillLedger.owedBy(bill, "bob"));
        assertEquals(1000, BillLedger.owedBy(bill, "carol"));
        assertEquals(0, BillLedger.owedBy(bill, "alice"));
        assertEquals(0, BillLedger.owedBy(bill, "mallory"));
        assertEquals(0, BillLedger.owedBy(bill, null));
        assertEquals(1600, BillLedger.owedToPayer(bill));
        assertEquals(0, BillLedger.owedToPayer(null));
    }

    @Test
    public void position_isNegativeWhenIOweAndPositiveWhenOwed() {
        assertEquals(2000, BillLedger.position(bill(), "alice"));
        assertEquals(-1000, BillLedger.position(bill(), "bob"));
        assertEquals(0, BillLedger.position(bill(), "mallory"));
        assertEquals(0, BillLedger.position(bill(), null));
    }

    @Test
    public void pendingPaymentsStillCountAsOwedUntilConfirmed() {
        Map<String, Object> bill = bill();
        shareOf(bill, "bob").put("pendingCents", 1000L);
        assertEquals(-1000, BillLedger.position(bill, "bob"));
    }

    @Test
    public void balances_netAcrossOpenBills() {
        Map<String, Object> fromAlice = bill();
        // Bob paid $20.00 for internet, split with Alice.
        Map<String, Object> fromBob = new HashMap<>();
        Map<String, Object> shares = new HashMap<>();
        shares.put("bob", share(1000, 1000, 0));
        shares.put("alice", share(1000, 0, 0));
        fromBob.put("paidBy", "bob");
        fromBob.put("status", BillRepository.OPEN);
        fromBob.put("shares", shares);
        Map<String, Long> balances = BillLedger.balances(Arrays.asList(fromAlice, fromBob));
        assertEquals(Long.valueOf(2000 - 1000), balances.get("alice"));
        assertEquals(Long.valueOf(-1000 + 1000), balances.get("bob"));
        assertEquals(Long.valueOf(-1000), balances.get("carol"));
        long sum = 0;
        for (long value : balances.values()) sum += value;
        assertEquals("money owed and money due always cancel out", 0, sum);
    }

    @Test
    public void balances_skipSettledBills() {
        Map<String, Object> settled = bill();
        settled.put("status", BillRepository.SETTLED);
        assertTrue(BillLedger.balances(Collections.singletonList(settled)).isEmpty());
        assertFalse(BillLedger.isOpen(settled));
        assertFalse(BillLedger.isOpen(null));
    }
}
