package com.example.co_live.ui;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;
import com.example.co_live.data.BillRepository;
import com.example.co_live.model.Announcement;
import com.example.co_live.model.Chore;
import com.example.co_live.model.GroceryItem;
import com.example.co_live.model.Roommate;
import com.google.firebase.Timestamp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.QuerySnapshot;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Live view of the user's household for the tabs in MainActivity: one set of Firestore listeners,
 * kept across rotation and paused while the app is in the background. Writes go through the
 * repositories; Firestore rules decide what is allowed.
 *
 * Household, members and chores are required: if one fails the whole state is an error. Bills,
 * payments, groceries and the board are extras: if one fails it shows as empty and the state is
 * marked partial, so one feature's problem never blanks the rest of the app.
 */
public class SessionViewModel extends ViewModel {
    private static final int DONE_LIMIT = 30;
    private static final int RECENT_BILLS = 40;
    private static final int BOARD_LIMIT = 50;
    private static final int BOUGHT_LIMIT = 30;

    private static final String MEMBERS = "members";
    private static final String OPEN_CHORES = "openChores";
    private static final String DONE_CHORES = "doneChores";
    private static final String OPEN_BILLS = "openBills";
    private static final String RECENT = "recentBills";
    private static final String TO_CONFIRM = "paymentsToConfirm";
    private static final String BOARD = "board";
    private static final String OPEN_GROCERIES = "openGroceries";
    private static final String BOUGHT = "boughtGroceries";
    private static final List<String> CORE = Arrays.asList(MEMBERS, OPEN_CHORES, DONE_CHORES);

    private final FirebaseFirestore db = FirebaseFirestore.getInstance();
    private final FirebaseAuth auth = FirebaseAuth.getInstance();
    private final MutableLiveData<HouseholdState> state = new MutableLiveData<>();

    private ListenerRegistration pointerListener;
    private ListenerRegistration houseListener;
    private final List<ListenerRegistration> feedListeners = new ArrayList<>();
    private final Map<String, QuerySnapshot> feeds = new HashMap<>();
    private final Set<String> failedFeeds = new HashSet<>();
    private int expectedFeeds;
    private String uid;
    private String householdId;
    private DocumentSnapshot house;

    public LiveData<HouseholdState> state() {
        return state;
    }

    public HouseholdState current() {
        HouseholdState value = state.getValue();
        return value != null ? value : HouseholdState.of(HouseholdState.Status.LOADING, uid);
    }

    public void start() {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) {
            stop();
            return;
        }
        if (pointerListener != null && user.getUid().equals(uid)) return;
        stop();
        uid = user.getUid();
        if (state.getValue() == null || !Objects.equals(state.getValue().myUid, uid)) {
            state.setValue(HouseholdState.of(HouseholdState.Status.LOADING, uid));
        }
        String listeningUid = uid;
        pointerListener = db.collection("users").document(uid).addSnapshotListener((snapshot, error) -> {
            if (!listeningUid.equals(uid)) return;
            if (error != null) {
                publishError();
                return;
            }
            String hid = snapshot != null && snapshot.exists() ? snapshot.getString("householdId") : null;
            if (!Objects.equals(hid, householdId) || houseListener == null) attach(hid);
        });
    }

    public void retry() {
        stop();
        start();
    }

    /** Removes every listener; call before signing out so no listener outlives the session. */
    public void stop() {
        if (pointerListener != null) pointerListener.remove();
        pointerListener = null;
        detachHousehold();
        householdId = null;
    }

    private void attach(String hid) {
        detachHousehold();
        householdId = hid;
        if (hid == null) {
            state.setValue(HouseholdState.of(HouseholdState.Status.NO_HOUSEHOLD, uid));
            return;
        }
        if (state.getValue() == null || !hid.equals(state.getValue().householdId)) {
            state.setValue(HouseholdState.of(HouseholdState.Status.LOADING, uid));
        }
        houseListener = db.collection("households").document(hid).addSnapshotListener((snapshot, error) -> {
            if (!hid.equals(householdId)) return;
            if (error != null) {
                publishError();
                return;
            }
            house = snapshot;
            publish();
        });
        listen(hid, MEMBERS, sub(hid, "members").orderBy("joinDate"));
        // Open chores in full, plus only the most recent finished ones, so history never
        // crowds out today's work. Every query here uses Firestore's automatic indexes.
        listen(hid, OPEN_CHORES, sub(hid, "chores")
                .whereIn("status", Arrays.asList(Chore.STATUS_PENDING, Chore.STATUS_UNASSIGNED)));
        listen(hid, DONE_CHORES, sub(hid, "chores").orderBy("completedAt", Query.Direction.DESCENDING).limit(DONE_LIMIT));
        // Every open bill (they drive balances), plus recent ones of any status for history.
        listen(hid, OPEN_BILLS, sub(hid, "bills").whereEqualTo("status", BillRepository.OPEN));
        listen(hid, RECENT, sub(hid, "bills").orderBy("createdAt", Query.Direction.DESCENDING).limit(RECENT_BILLS));
        listen(hid, TO_CONFIRM, sub(hid, "payments").whereEqualTo("payeeId", uid)
                .whereEqualTo("status", BillRepository.PENDING));
        listen(hid, BOARD, sub(hid, "announcements").orderBy("createdAt", Query.Direction.DESCENDING).limit(BOARD_LIMIT));
        listen(hid, OPEN_GROCERIES, sub(hid, "groceries")
                .whereIn("status", Arrays.asList(GroceryItem.STATUS_NEEDED, GroceryItem.STATUS_CLAIMED)));
        listen(hid, BOUGHT, sub(hid, "groceries").orderBy("purchasedAt", Query.Direction.DESCENDING).limit(BOUGHT_LIMIT));
    }

    private CollectionReference sub(String hid, String name) {
        return db.collection("households").document(hid).collection(name);
    }

    private void listen(String hid, String key, Query query) {
        expectedFeeds++;
        feedListeners.add(query.addSnapshotListener((snapshot, error) -> {
            if (!hid.equals(householdId)) return;
            if (error != null) {
                if (CORE.contains(key)) {
                    publishError();
                    return;
                }
                feeds.remove(key);
                failedFeeds.add(key);
            } else {
                feeds.put(key, snapshot);
                failedFeeds.remove(key);
            }
            publish();
        }));
    }

    private void detachHousehold() {
        if (houseListener != null) houseListener.remove();
        houseListener = null;
        for (ListenerRegistration listener : feedListeners) listener.remove();
        feedListeners.clear();
        feeds.clear();
        failedFeeds.clear();
        expectedFeeds = 0;
        house = null;
    }

    private void publishError() {
        // A just-left household denies reads before the pointer update arrives; the pointer
        // listener then moves us to NO_HOUSEHOLD. Anything else shows a retry state.
        state.setValue(HouseholdState.of(HouseholdState.Status.ERROR, uid));
    }

    private List<DocumentSnapshot> docs(String key) {
        QuerySnapshot snapshot = feeds.get(key);
        return snapshot == null ? Collections.<DocumentSnapshot>emptyList() : snapshot.getDocuments();
    }

    private void publish() {
        if (house == null || feeds.size() + failedFeeds.size() < expectedFeeds) return;
        for (String key : CORE) if (!feeds.containsKey(key)) return;
        if (!house.exists()) {
            state.setValue(HouseholdState.of(HouseholdState.Status.ERROR, uid));
            return;
        }
        List<DocumentSnapshot> bills = bills();
        Map<String, Long> balances = balances(bills);
        String adminUid = house.getString("adminUid");
        List<Roommate> roommates = new ArrayList<>();
        for (DocumentSnapshot m : docs(MEMBERS)) {
            Long cents = balances.get(m.getId());
            roommates.add(new Roommate(m.getId(), householdId, m.getString("displayName"), m.getString("email"),
                    m.getId().equals(adminUid) ? Roommate.ROLE_ADMIN : Roommate.ROLE_MEMBER,
                    date(m.getTimestamp("joinDate")), (int) number(m, "chorePoints"),
                    cents == null ? 0 : cents / 100.0));
        }
        boolean offline = house.getMetadata().isFromCache();
        for (QuerySnapshot snapshot : feeds.values()) offline |= snapshot.getMetadata().isFromCache();
        state.setValue(new HouseholdState(HouseholdState.Status.READY, uid, householdId, house.getString("name"),
                house.getString("address"), house.getString("inviteCode"), adminUid, roommates, chores(), bills,
                docs(TO_CONFIRM).size(), announcements(), groceries(), offline, !failedFeeds.isEmpty()));
    }

    private List<Chore> chores() {
        List<Chore> list = new ArrayList<>();
        for (DocumentSnapshot c : docs(OPEN_CHORES)) list.add(chore(c));
        // Soonest first; the query itself is unordered so it needs no composite index.
        Collections.sort(list, (a, b) -> Long.compare(millis(a.getDueDate()), millis(b.getDueDate())));
        for (DocumentSnapshot c : docs(DONE_CHORES)) {
            // A just-finished chore can briefly appear in both snapshots.
            Chore done = chore(c);
            if (done.isDone()) {
                list.removeIf(open -> open.getChoreId().equals(done.getChoreId()));
                list.add(done);
            }
        }
        return list;
    }

    /** Open bills and recent bills merged, newest first; the recent copy wins when both have one. */
    private List<DocumentSnapshot> bills() {
        Map<String, DocumentSnapshot> byId = new LinkedHashMap<>();
        for (DocumentSnapshot bill : docs(OPEN_BILLS)) byId.put(bill.getId(), bill);
        for (DocumentSnapshot bill : docs(RECENT)) byId.put(bill.getId(), bill);
        List<DocumentSnapshot> list = new ArrayList<>(byId.values());
        // A bill that was just added has no server time yet; keep it at the top.
        Collections.sort(list, (a, b) -> Long.compare(createdMillis(b), createdMillis(a)));
        return list;
    }

    /** Each roommate's net position on open bills, in cents: positive means they are owed money. */
    private static Map<String, Long> balances(List<DocumentSnapshot> bills) {
        Map<String, Long> result = new HashMap<>();
        for (DocumentSnapshot bill : bills) {
            if (!BillRepository.OPEN.equals(bill.getString("status"))) continue;
            String payer = bill.getString("paidBy");
            for (Map.Entry<String, Object> entry : BillRepository.shares(bill).entrySet()) {
                if (entry.getKey().equals(payer)) continue;
                long owed = BillRepository.remaining(BillRepository.asMap(entry.getValue()));
                result.put(entry.getKey(), result.getOrDefault(entry.getKey(), 0L) - owed);
                if (payer != null) result.put(payer, result.getOrDefault(payer, 0L) + owed);
            }
        }
        return result;
    }

    /** Pinned posts first, then newest first (UML: query(pinned first, newest first)). */
    private List<Announcement> announcements() {
        List<Announcement> list = new ArrayList<>();
        for (DocumentSnapshot a : docs(BOARD)) {
            Announcement post = new Announcement(a.getId(), householdId, a.getString("postedBy"), a.getString("message"),
                    date(a.getTimestamp("createdAt")), Boolean.TRUE.equals(a.getBoolean("pinned")));
            post.setEditedAt(date(a.getTimestamp("editedAt")));
            list.add(post);
        }
        Collections.sort(list, (a, b) -> {
            if (a.isPinned() != b.isPinned()) return a.isPinned() ? -1 : 1;
            return Long.compare(millis(b.getCreatedAt()), millis(a.getCreatedAt()));
        });
        return list;
    }

    /** Items still to buy (oldest first, like a paper list), then recent purchases. */
    private List<GroceryItem> groceries() {
        List<GroceryItem> list = new ArrayList<>();
        for (DocumentSnapshot g : docs(OPEN_GROCERIES)) list.add(grocery(g));
        Collections.sort(list, (a, b) -> Long.compare(millis(a.getCreatedAt()), millis(b.getCreatedAt())));
        for (DocumentSnapshot g : docs(BOUGHT)) {
            GroceryItem bought = grocery(g);
            if (bought.isPurchased()) {
                list.removeIf(open -> open.getItemId().equals(bought.getItemId()));
                list.add(bought);
            }
        }
        return list;
    }

    private GroceryItem grocery(DocumentSnapshot g) {
        GroceryItem item = new GroceryItem(g.getId(), householdId, g.getString("name"), (int) number(g, "quantity"),
                Boolean.TRUE.equals(g.getBoolean("shared")), g.getString("addedBy"), g.getString("status"));
        item.setClaimedBy(g.getString("claimedBy"));
        item.setPurchasedBy(g.getString("purchasedBy"));
        item.setPriceCents(number(g, "priceCents"));
        item.setBillId(g.getString("billId"));
        item.setCreatedAt(date(g.getTimestamp("createdAt")));
        item.setPurchasedAt(date(g.getTimestamp("purchasedAt")));
        return item;
    }

    private Chore chore(DocumentSnapshot c) {
        Chore chore = new Chore(c.getId(), householdId, c.getString("assignedTo"), c.getString("title"),
                c.getString("description"), date(c.getTimestamp("dueDate")), c.getString("frequency"),
                (int) number(c, "points"), c.getString("status"));
        chore.setCreatedBy(c.getString("createdBy"));
        chore.setCompletedBy(c.getString("completedBy"));
        chore.setCompletedAt(date(c.getTimestamp("completedAt")));
        return chore;
    }

    private static long createdMillis(DocumentSnapshot doc) {
        return millis(date(doc.getTimestamp("createdAt")));
    }

    /**
     * A just-written document has no server time yet, so it sorts as "latest": on top of a
     * newest-first list and at the bottom of an oldest-first one.
     */
    private static long millis(Date date) {
        return date == null ? Long.MAX_VALUE : date.getTime();
    }

    private static Date date(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toDate();
    }

    private static long number(DocumentSnapshot doc, String field) {
        Long value = doc.getLong(field);
        return value == null ? 0 : value;
    }

    @Override
    protected void onCleared() {
        stop();
    }
}
