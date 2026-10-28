package com.example.co_live.data;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Who owes what on a bill, worked out from the bill's plain data map
 * ({@code DocumentSnapshot.getData()}). BillRepository, HouseholdState and SessionViewModel all
 * use these rules, and they are plain Java so they can be unit tested without a device.
 *
 * shares: { uid: { email, amountCents, paidCents, pendingCents } }
 */
public final class BillLedger {
    /** Why a payment cannot be made, or OK. */
    public enum PaymentCheck { OK, SETTLED, NOTHING_OWED, BAD_AMOUNT }

    private BillLedger() {
    }

    public static long cents(Map<String, Object> data, String key) {
        Object value = data == null ? null : data.get(key);
        return value instanceof Number ? ((Number) value).longValue() : 0;
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> asMap(Object value) {
        return value instanceof Map ? (Map<String, Object>) value : null;
    }

    /** The bill's shares, or an empty map when the bill has none. */
    public static Map<String, Object> shares(Map<String, Object> bill) {
        Map<String, Object> shares = asMap(bill == null ? null : bill.get("shares"));
        return shares == null ? new HashMap<>() : shares;
    }

    public static Map<String, Object> share(Map<String, Object> bill, String uid) {
        return uid == null ? null : asMap(shares(bill).get(uid));
    }

    /** Roommate.viewBalance(): what is unpaid on a share; pending payments count until confirmed. */
    public static long remaining(Map<String, Object> share) {
        if (share == null) return 0;
        return Math.max(0, cents(share, "amountCents") - cents(share, "paidCents"));
    }

    /** What can still be paid now: unpaid and not already waiting for confirmation. */
    public static long payable(Map<String, Object> share) {
        if (share == null) return 0;
        return Math.max(0, cents(share, "amountCents") - cents(share, "paidCents") - cents(share, "pendingCents"));
    }

    /**
     * The shares map for a new bill. The roommate adding it paid, so their own share starts paid.
     * @throws IllegalArgumentException when shares and members do not line up, or the payer is not in the split.
     */
    public static Map<String, Object> newShares(String payerUid, List<BillRepository.Member> members, long[] shareCents) {
        if (members.size() != shareCents.length) throw new IllegalArgumentException("Shares do not match members.");
        Map<String, Object> shares = new HashMap<>();
        boolean payerIncluded = false;
        for (int i = 0; i < members.size(); i++) {
            BillRepository.Member member = members.get(i);
            boolean payer = member.uid.equals(payerUid);
            payerIncluded |= payer;
            Map<String, Object> share = new HashMap<>();
            share.put("email", member.email);
            share.put("amountCents", shareCents[i]);
            share.put("paidCents", payer ? shareCents[i] : 0L);
            share.put("pendingCents", 0L);
            shares.put(member.uid, share);
        }
        if (!payerIncluded) throw new IllegalArgumentException("You must be part of the split.");
        return shares;
    }

    /** Total already paid across all shares. */
    public static long paidCents(Map<String, Object> shares) {
        long paid = 0;
        for (Object share : shares.values()) paid += cents(asMap(share), "paidCents");
        return paid;
    }

    public static String statusFor(long totalCents, long paidCents) {
        return paidCents >= totalCents ? BillRepository.SETTLED : BillRepository.OPEN;
    }

    /** Payment.makePayment() checks: an open bill, someone else paid it, and the amount fits what is left. */
    public static PaymentCheck checkPayment(Map<String, Object> bill, String payerUid, long amountCents) {
        if (!BillRepository.OPEN.equals(bill.get("status"))) return PaymentCheck.SETTLED;
        Map<String, Object> share = share(bill, payerUid);
        if (share == null || payerUid.equals(bill.get("paidBy"))) return PaymentCheck.NOTHING_OWED;
        if (amountCents <= 0 || amountCents > payable(share)) return PaymentCheck.BAD_AMOUNT;
        return PaymentCheck.OK;
    }

    /**
     * The bill changes when the payee confirms or rejects a pending payment. A confirm moves the
     * money from pending to paid and settles the bill once every share is paid.
     * The caller adds {@code settledAt} when the changes contain {@code status}.
     */
    public static Map<String, Object> resolve(Map<String, Object> bill, String payerUid, long amountCents,
            boolean confirm) {
        Map<String, Object> share = share(bill, payerUid);
        Map<String, Object> changes = new HashMap<>();
        changes.put("shares." + payerUid + ".pendingCents", Math.max(0, cents(share, "pendingCents") - amountCents));
        if (confirm) {
            long paid = cents(share, "paidCents") + amountCents;
            changes.put("shares." + payerUid + ".paidCents", paid);
            changes.put("amountPaidCents", cents(bill, "amountPaidCents") + amountCents);
            if (allSharesPaid(shares(bill), payerUid, paid)) changes.put("status", BillRepository.SETTLED);
        }
        return changes;
    }

    /** True when every share is paid, counting {@code updatedPaid} for {@code updatedUid}. */
    public static boolean allSharesPaid(Map<String, Object> shares, String updatedUid, long updatedPaid) {
        for (Map.Entry<String, Object> entry : shares.entrySet()) {
            Map<String, Object> share = asMap(entry.getValue());
            long paid = entry.getKey().equals(updatedUid) ? updatedPaid : cents(share, "paidCents");
            if (paid < cents(share, "amountCents")) return false;
        }
        return true;
    }

    public static boolean isOpen(Map<String, Object> bill) {
        return bill != null && BillRepository.OPEN.equals(bill.get("status"));
    }

    /** What {@code uid} still owes on one bill; nothing if they paid it. */
    public static long owedBy(Map<String, Object> bill, String uid) {
        if (bill == null || uid == null || uid.equals(bill.get("paidBy"))) return 0;
        return remaining(share(bill, uid));
    }

    /** What everyone else still owes the payer on one bill. */
    public static long owedToPayer(Map<String, Object> bill) {
        if (bill == null) return 0;
        Object payer = bill.get("paidBy");
        long total = 0;
        for (Map.Entry<String, Object> entry : shares(bill).entrySet()) {
            if (!entry.getKey().equals(payer)) total += remaining(asMap(entry.getValue()));
        }
        return total;
    }

    /** {@code uid}'s position on one bill: negative when they owe, positive when they are owed. */
    public static long position(Map<String, Object> bill, String uid) {
        return isPaidBy(bill, uid) ? owedToPayer(bill) : -owedBy(bill, uid);
    }

    public static boolean isPaidBy(Map<String, Object> bill, String uid) {
        return bill != null && uid != null && uid.equals(bill.get("paidBy"));
    }

    /** Each roommate's net position across open bills, in cents: positive means they are owed money. */
    public static Map<String, Long> balances(List<Map<String, Object>> bills) {
        Map<String, Long> result = new HashMap<>();
        for (Map<String, Object> bill : bills) {
            if (!isOpen(bill)) continue;
            Object payer = bill.get("paidBy");
            for (Map.Entry<String, Object> entry : shares(bill).entrySet()) {
                if (entry.getKey().equals(payer)) continue;
                long owed = remaining(asMap(entry.getValue()));
                result.put(entry.getKey(), result.getOrDefault(entry.getKey(), 0L) - owed);
                if (payer instanceof String) result.put((String) payer, result.getOrDefault(payer, 0L) + owed);
            }
        }
        return result;
    }
}
