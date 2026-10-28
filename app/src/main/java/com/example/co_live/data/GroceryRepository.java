package com.example.co_live.data;

import com.example.co_live.model.GroceryItem;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreException;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Shopping list writes (UML Grocery Item), following its state diagram:
 * needed -> claimed (someone is buying it) -> purchased. When shared items are bought, one
 * "Common goods" bill is saved in the same transaction and split equally between everyone,
 * with the buyer as the payer, so it shows up in Bills straight away. firestore.rules checks
 * every one of these steps too.
 *
 * households/{hid}/groceries/{itemId}
 *   name, quantity, shared, addedBy, createdAt, status (needed | claimed | purchased),
 *   claimedBy, purchasedBy, purchasedAt, priceCents, billId
 */
public class GroceryRepository {
    private final FirebaseFirestore db = FirebaseFirestore.getInstance();
    private final FirebaseAuth auth = FirebaseAuth.getInstance();

    /** One item being checked out and what it cost. */
    public static class Purchase {
        public final String itemId;
        public final long priceCents;

        public Purchase(String itemId, long priceCents) {
            this.itemId = itemId;
            this.priceCents = priceCents;
        }
    }

    /** UML addItem(): goes on the list for everyone to see. */
    public Task<Void> add(String hid, String name, int quantity, boolean shared) {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) return signedOut();
        Map<String, Object> data = new HashMap<>();
        data.put("name", name);
        data.put("quantity", quantity);
        data.put("shared", shared);
        data.put("addedBy", user.getUid());
        data.put("status", GroceryItem.STATUS_NEEDED);
        data.put("createdAt", FieldValue.serverTimestamp());
        return groceries(hid).document().set(data);
    }

    /** UML editItem(): name, quantity and shared/personal, while it is still to buy. */
    public Task<Void> edit(String hid, String itemId, String name, int quantity, boolean shared) {
        if (auth.getCurrentUser() == null) return signedOut();
        DocumentReference item = groceries(hid).document(itemId);
        return db.runTransaction(tx -> {
            requireOpen(tx.get(item));
            Map<String, Object> changes = new HashMap<>();
            changes.put("name", name);
            changes.put("quantity", quantity);
            changes.put("shared", shared);
            tx.update(item, changes);
            return null;
        });
    }

    /** UML claim(): "I'll get it". Puts the item in my cart so nobody buys it twice. */
    public Task<Void> claim(String hid, String itemId) {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) return signedOut();
        DocumentReference item = groceries(hid).document(itemId);
        return db.runTransaction(tx -> {
            DocumentSnapshot snapshot = tx.get(item);
            if (!GroceryItem.STATUS_NEEDED.equals(snapshot.getString("status"))) {
                throw error("Someone is already getting this.", FirebaseFirestoreException.Code.FAILED_PRECONDITION);
            }
            tx.update(item, "status", GroceryItem.STATUS_CLAIMED, "claimedBy", user.getUid());
            return null;
        });
    }

    /** UML unclaim(): back on the list for anyone. */
    public Task<Void> unclaim(String hid, String itemId) {
        if (auth.getCurrentUser() == null) return signedOut();
        DocumentReference item = groceries(hid).document(itemId);
        return db.runTransaction(tx -> {
            DocumentSnapshot snapshot = tx.get(item);
            if (!GroceryItem.STATUS_CLAIMED.equals(snapshot.getString("status"))) {
                throw error("This item changed. Have a look and try again.", FirebaseFirestoreException.Code.FAILED_PRECONDITION);
            }
            tx.update(item, "status", GroceryItem.STATUS_NEEDED, "claimedBy", null);
            return null;
        });
    }

    /** UML removeItem(): only while it is still to buy; purchases stay in history. */
    public Task<Void> remove(String hid, String itemId) {
        if (auth.getCurrentUser() == null) return signedOut();
        DocumentReference item = groceries(hid).document(itemId);
        return db.runTransaction(tx -> {
            requireOpen(tx.get(item));
            tx.delete(item);
            return null;
        });
    }

    /**
     * UML markPurchased(price) for one shopping trip. Personal items are archived with their price;
     * shared items with a price become one Common goods bill split equally between members.
     */
    public Task<Void> purchase(String hid, List<Purchase> purchases, List<BillRepository.Member> members,
            String billTitle, Date dueDate) {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) return signedOut();
        if (purchases.isEmpty()) {
            return Tasks.forException(error("Pick something you bought.", FirebaseFirestoreException.Code.INVALID_ARGUMENT));
        }
        DocumentReference bill = db.collection("households").document(hid).collection("bills").document();
        return db.runTransaction(tx -> {
            List<DocumentSnapshot> items = new ArrayList<>();
            for (Purchase purchase : purchases) items.add(tx.get(groceries(hid).document(purchase.itemId)));
            long sharedTotal = 0;
            for (int i = 0; i < items.size(); i++) {
                DocumentSnapshot item = items.get(i);
                requireOpen(item);
                String claimer = item.getString("claimedBy");
                if (GroceryItem.STATUS_CLAIMED.equals(item.getString("status")) && !user.getUid().equals(claimer)
                        && tx.get(member(hid, claimer)).exists()) {
                    throw error("A roommate is already getting " + item.getString("name") + ".",
                            FirebaseFirestoreException.Code.FAILED_PRECONDITION);
                }
                if (Boolean.TRUE.equals(item.getBoolean("shared"))) sharedTotal += purchases.get(i).priceCents;
            }
            String billId = null;
            if (sharedTotal > 0) {
                long[] shares = BillSplitter.split(BillSplitter.SplitType.EQUAL, sharedTotal, members.size(), null);
                tx.set(bill, BillRepository.newBill(user, billTitle, BillRepository.COMMON_GOODS, sharedTotal, dueDate,
                        BillSplitter.SplitType.EQUAL, members, shares));
                billId = bill.getId();
            }
            for (int i = 0; i < items.size(); i++) {
                DocumentSnapshot item = items.get(i);
                long price = purchases.get(i).priceCents;
                Map<String, Object> changes = new HashMap<>();
                changes.put("status", GroceryItem.STATUS_PURCHASED);
                changes.put("purchasedBy", user.getUid());
                changes.put("purchasedAt", FieldValue.serverTimestamp());
                changes.put("priceCents", price);
                changes.put("claimedBy", null);
                boolean onBill = Boolean.TRUE.equals(item.getBoolean("shared")) && price > 0;
                changes.put("billId", onBill ? billId : null);
                tx.update(item.getReference(), changes);
            }
            return null;
        });
    }

    /** UML: a purchased item is archived; its owner or the buyer can clear it from history. */
    public Task<Void> clear(String hid, String itemId) {
        if (auth.getCurrentUser() == null) return signedOut();
        return groceries(hid).document(itemId).delete();
    }

    /**
     * Title for a trip's Common goods bill: the item itself, or the first two names and a count.
     * Plain Java so it is unit tested.
     */
    public static String billTitle(List<String> sharedNames) {
        if (sharedNames.isEmpty()) return BillRepository.COMMON_GOODS;
        String title;
        if (sharedNames.size() == 1) title = sharedNames.get(0);
        else if (sharedNames.size() == 2) title = sharedNames.get(0) + " & " + sharedNames.get(1);
        else title = sharedNames.get(0) + ", " + sharedNames.get(1) + " +" + (sharedNames.size() - 2);
        return title.length() <= 100 ? title : title.substring(0, 99) + "…";
    }

    private static void requireOpen(DocumentSnapshot item) throws FirebaseFirestoreException {
        if (!item.exists()) throw error("This item was removed.", FirebaseFirestoreException.Code.NOT_FOUND);
        if (GroceryItem.STATUS_PURCHASED.equals(item.getString("status"))) {
            throw error(item.getString("name") + " was already bought.", FirebaseFirestoreException.Code.FAILED_PRECONDITION);
        }
    }

    private DocumentReference member(String hid, String uid) {
        return db.collection("households").document(hid).collection("members").document(uid == null ? "_" : uid);
    }

    private CollectionReference groceries(String hid) {
        return db.collection("households").document(hid).collection("groceries");
    }

    private static Task<Void> signedOut() {
        return Tasks.forException(error("Sign in again.", FirebaseFirestoreException.Code.UNAUTHENTICATED));
    }

    private static FirebaseFirestoreException error(String message, FirebaseFirestoreException.Code code) {
        return new FirebaseFirestoreException(message, code);
    }
}
