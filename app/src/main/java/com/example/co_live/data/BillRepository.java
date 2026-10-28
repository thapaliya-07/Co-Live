package com.example.co_live.data;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.Timestamp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldPath;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreException;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Bills and payments for a household.
 *
 * households/{hid}/bills/{billId}
 *   title, category, totalCents, dueDate, splitType, paidBy, paidByEmail,
 *   amountPaidCents, status (OPEN | SETTLED), createdAt,
 *   shares: { uid: { email, amountCents, paidCents, pendingCents } }
 * households/{hid}/payments/{paymentId}
 *   billId, billTitle, payerId, payerEmail, payeeId, payeeEmail, amountCents,
 *   status (PENDING | CONFIRMED | REJECTED), paymentDate, resolvedAt
 *
 * The roommate who adds a bill is the one who paid it, so their own share starts
 * paid and every other roommate pays them back.
 */
public class BillRepository {
    public static final String OPEN = "OPEN";
    public static final String SETTLED = "SETTLED";
    public static final String PENDING = "PENDING";
    public static final String CONFIRMED = "CONFIRMED";
    public static final String REJECTED = "REJECTED";
    /** Category for bills made from shared grocery purchases (UML: Grocery Item -> Added to Bill). */
    public static final String COMMON_GOODS = "Common goods";

    private final FirebaseFirestore db = FirebaseFirestore.getInstance();
    private final FirebaseAuth auth = FirebaseAuth.getInstance();

    /** A roommate taking part in a split. */
    public static class Member {
        public final String uid;
        public final String email;

        public Member(String uid, String email) {
            this.uid = uid;
            this.email = email;
        }
    }

    public CollectionReference bills(String hid) {
        return db.collection("households").document(hid).collection("bills");
    }

    public CollectionReference payments(String hid) {
        return db.collection("households").document(hid).collection("payments");
    }

    public CollectionReference members(String hid) {
        return db.collection("households").document(hid).collection("members");
    }

    /** Bill.addBill() + splitBill(): saves the bill with one share per member. */
    public Task<Void> addBill(String hid, String title, String category, long totalCents, Date dueDate,
            BillSplitter.SplitType splitType, List<Member> members, long[] shareCents) {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) return Tasks.forException(signedOut());
        Map<String, Object> data;
        try {
            data = newBill(user, title, category, totalCents, dueDate, splitType, members, shareCents);
        } catch (FirebaseFirestoreException e) {
            return Tasks.forException(e);
        }
        return bills(hid).document().set(data);
    }

    /**
     * The bill document addBill() writes. Also used by GroceryRepository, which saves a
     * common-goods bill in the same transaction as the purchased items.
     */
    static Map<String, Object> newBill(FirebaseUser user, String title, String category, long totalCents,
            Date dueDate, BillSplitter.SplitType splitType, List<Member> members, long[] shareCents)
            throws FirebaseFirestoreException {
        Map<String, Object> shares;
        try {
            shares = BillLedger.newShares(user.getUid(), members, shareCents);
        } catch (IllegalArgumentException e) {
            throw error(e.getMessage(), FirebaseFirestoreException.Code.INVALID_ARGUMENT);
        }
        long paid = BillLedger.paidCents(shares);
        Map<String, Object> data = new HashMap<>();
        data.put("title", title);
        data.put("category", category);
        data.put("totalCents", totalCents);
        data.put("dueDate", new Timestamp(dueDate));
        data.put("splitType", splitType.name());
        data.put("paidBy", user.getUid());
        data.put("paidByEmail", user.getEmail());
        data.put("amountPaidCents", paid);
        data.put("status", BillLedger.statusFor(totalCents, paid));
        data.put("shares", shares);
        data.put("createdAt", FieldValue.serverTimestamp());
        return data;
    }

    /** Bill.editBill(): only the details that do not change who owes what. */
    public Task<Void> editBill(String hid, String billId, String title, String category, Date dueDate) {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) return Tasks.forException(signedOut());
        DocumentReference bill = bills(hid).document(billId);
        return db.runTransaction(tx -> {
            DocumentSnapshot snapshot = tx.get(bill);
            if (!snapshot.exists()) throw error("Bill not found.", FirebaseFirestoreException.Code.NOT_FOUND);
            if (!user.getUid().equals(snapshot.getString("paidBy"))) {
                throw error("Only the roommate who added this bill can edit it.",
                        FirebaseFirestoreException.Code.PERMISSION_DENIED);
            }
            tx.update(bill, "title", title, "category", category, "dueDate", new Timestamp(dueDate));
            return null;
        });
    }

    /** Payment.makePayment(): records a pending payment toward the user's share. */
    public Task<Void> makePayment(String hid, String billId, long amountCents) {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) return Tasks.forException(signedOut());
        DocumentReference bill = bills(hid).document(billId);
        DocumentReference payment = payments(hid).document();
        return db.runTransaction(tx -> {
            DocumentSnapshot snapshot = tx.get(bill);
            if (!snapshot.exists()) throw error("Bill not found.", FirebaseFirestoreException.Code.NOT_FOUND);
            String payee = snapshot.getString("paidBy");
            Map<String, Object> share = share(snapshot, user.getUid());
            switch (BillLedger.checkPayment(snapshot.getData(), user.getUid(), amountCents)) {
                case SETTLED:
                    throw error("This bill is already settled.", FirebaseFirestoreException.Code.FAILED_PRECONDITION);
                case NOTHING_OWED:
                    throw error("You do not owe anything on this bill.",
                            FirebaseFirestoreException.Code.FAILED_PRECONDITION);
                case BAD_AMOUNT:
                    throw error("Enter an amount up to your remaining share.",
                            FirebaseFirestoreException.Code.INVALID_ARGUMENT);
                default:
                    break;
            }
            tx.update(bill, FieldPath.of("shares", user.getUid(), "pendingCents"),
                    cents(share, "pendingCents") + amountCents);
            Map<String, Object> data = new HashMap<>();
            data.put("billId", billId);
            data.put("billTitle", snapshot.getString("title"));
            data.put("payerId", user.getUid());
            data.put("payerEmail", user.getEmail());
            data.put("payeeId", payee);
            data.put("payeeEmail", snapshot.getString("paidByEmail"));
            data.put("amountCents", amountCents);
            data.put("status", PENDING);
            data.put("paymentDate", FieldValue.serverTimestamp());
            tx.set(payment, data);
            return null;
        });
    }

    /**
     * Payment.confirmPayment(): the payee confirms the money arrived. Updates the
     * bill's amountPaid and calls Bill.markSettled() once every share is paid.
     */
    public Task<Void> confirmPayment(String hid, String paymentId) {
        return resolvePayment(hid, paymentId, true);
    }

    /** The payee did not receive the money; the payer can pay again. */
    public Task<Void> rejectPayment(String hid, String paymentId) {
        return resolvePayment(hid, paymentId, false);
    }

    private Task<Void> resolvePayment(String hid, String paymentId, boolean confirm) {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) return Tasks.forException(signedOut());
        DocumentReference payment = payments(hid).document(paymentId);
        return db.runTransaction(tx -> {
            DocumentSnapshot paymentSnapshot = tx.get(payment);
            if (!paymentSnapshot.exists()) {
                throw error("Payment not found.", FirebaseFirestoreException.Code.NOT_FOUND);
            }
            if (!PENDING.equals(paymentSnapshot.getString("status"))) {
                throw error("This payment was already handled.", FirebaseFirestoreException.Code.FAILED_PRECONDITION);
            }
            if (!user.getUid().equals(paymentSnapshot.getString("payeeId"))) {
                throw error("Only the roommate being paid can confirm this payment.",
                        FirebaseFirestoreException.Code.PERMISSION_DENIED);
            }
            String payer = paymentSnapshot.getString("payerId");
            long amount = cents(paymentSnapshot.getData(), "amountCents");
            DocumentReference bill = bills(hid).document(paymentSnapshot.getString("billId"));
            DocumentSnapshot billSnapshot = tx.get(bill);
            Map<String, Object> share = billSnapshot.exists() ? share(billSnapshot, payer) : null;
            if (share == null) throw error("Bill not found.", FirebaseFirestoreException.Code.NOT_FOUND);

            Map<String, Object> changes = BillLedger.resolve(billSnapshot.getData(), payer, amount, confirm);
            if (changes.containsKey("status")) changes.put("settledAt", FieldValue.serverTimestamp());
            tx.update(bill, changes);
            tx.update(payment, "status", confirm ? CONFIRMED : REJECTED,
                    "resolvedAt", FieldValue.serverTimestamp());
            return null;
        });
    }

    public static Map<String, Object> shares(DocumentSnapshot bill) {
        return BillLedger.shares(bill.getData());
    }

    public static Map<String, Object> share(DocumentSnapshot bill, String uid) {
        return BillLedger.share(bill.getData(), uid);
    }

    /** Roommate.viewBalance(): what is unpaid on a share; pending payments count until confirmed. */
    public static long remaining(Map<String, Object> share) {
        return BillLedger.remaining(share);
    }

    public static Map<String, Object> asMap(Object value) {
        return BillLedger.asMap(value);
    }

    public static long cents(Map<String, Object> data, String key) {
        return BillLedger.cents(data, key);
    }

    private static FirebaseFirestoreException signedOut() {
        return error("Sign in again.", FirebaseFirestoreException.Code.UNAUTHENTICATED);
    }

    private static FirebaseFirestoreException error(String message, FirebaseFirestoreException.Code code) {
        return new FirebaseFirestoreException(message, code);
    }
}
