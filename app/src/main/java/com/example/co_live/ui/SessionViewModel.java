package com.example.co_live.ui;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;
import com.example.co_live.model.Chore;
import com.example.co_live.model.Roommate;
import com.google.firebase.Timestamp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.QuerySnapshot;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Objects;

/**
 * Live view of the user's household for the tabs in MainActivity: one set of Firestore listeners,
 * kept across rotation and paused while the app is in the background. Writes go through the
 * repositories; Firestore rules decide what is allowed.
 */
public class SessionViewModel extends ViewModel {
    private static final int DONE_LIMIT = 30;

    private final FirebaseFirestore db = FirebaseFirestore.getInstance();
    private final FirebaseAuth auth = FirebaseAuth.getInstance();
    private final MutableLiveData<HouseholdState> state = new MutableLiveData<>();

    private ListenerRegistration pointerListener;
    private ListenerRegistration houseListener;
    private ListenerRegistration membersListener;
    private ListenerRegistration openChoresListener;
    private ListenerRegistration doneChoresListener;
    private String uid;
    private String householdId;
    private DocumentSnapshot house;
    private QuerySnapshot members;
    private QuerySnapshot openChores;
    private QuerySnapshot doneChores;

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
        membersListener = db.collection("households").document(hid).collection("members")
                .orderBy("joinDate").addSnapshotListener((snapshot, error) -> {
                    if (!hid.equals(householdId)) return;
                    if (error != null) {
                        publishError();
                        return;
                    }
                    members = snapshot;
                    publish();
                });
        // Open chores in full, plus only the most recent finished ones, so history never
        // crowds out today's work. Both queries use Firestore's automatic indexes.
        openChoresListener = db.collection("households").document(hid).collection("chores")
                .whereIn("status", Arrays.asList(Chore.STATUS_PENDING, Chore.STATUS_UNASSIGNED))
                .addSnapshotListener((snapshot, error) -> {
                    if (!hid.equals(householdId)) return;
                    if (error != null) {
                        publishError();
                        return;
                    }
                    openChores = snapshot;
                    publish();
                });
        doneChoresListener = db.collection("households").document(hid).collection("chores")
                .orderBy("completedAt", Query.Direction.DESCENDING).limit(DONE_LIMIT)
                .addSnapshotListener((snapshot, error) -> {
                    if (!hid.equals(householdId)) return;
                    if (error != null) {
                        publishError();
                        return;
                    }
                    doneChores = snapshot;
                    publish();
                });
    }

    private void detachHousehold() {
        if (houseListener != null) houseListener.remove();
        if (membersListener != null) membersListener.remove();
        if (openChoresListener != null) openChoresListener.remove();
        if (doneChoresListener != null) doneChoresListener.remove();
        houseListener = null;
        membersListener = null;
        openChoresListener = null;
        doneChoresListener = null;
        house = null;
        members = null;
        openChores = null;
        doneChores = null;
    }

    private void publishError() {
        // A just-left household denies reads before the pointer update arrives; the pointer
        // listener then moves us to NO_HOUSEHOLD. Anything else shows a retry state.
        state.setValue(HouseholdState.of(HouseholdState.Status.ERROR, uid));
    }

    private void publish() {
        if (house == null || members == null || openChores == null || doneChores == null) return;
        if (!house.exists()) {
            state.setValue(HouseholdState.of(HouseholdState.Status.ERROR, uid));
            return;
        }
        String adminUid = house.getString("adminUid");
        List<Roommate> roommates = new ArrayList<>();
        for (DocumentSnapshot m : members.getDocuments()) {
            roommates.add(new Roommate(m.getId(), householdId, m.getString("displayName"), m.getString("email"),
                    m.getId().equals(adminUid) ? Roommate.ROLE_ADMIN : Roommate.ROLE_MEMBER,
                    date(m.getTimestamp("joinDate")), (int) number(m, "chorePoints"), decimal(m, "balance")));
        }
        List<Chore> list = new ArrayList<>();
        for (DocumentSnapshot c : openChores.getDocuments()) list.add(chore(c));
        // Soonest first; the query itself is unordered so it needs no composite index.
        Collections.sort(list, (a, b) -> {
            long x = a.getDueDate() == null ? Long.MAX_VALUE : a.getDueDate().getTime();
            long y = b.getDueDate() == null ? Long.MAX_VALUE : b.getDueDate().getTime();
            return Long.compare(x, y);
        });
        for (DocumentSnapshot c : doneChores.getDocuments()) {
            // A just-finished chore can briefly appear in both snapshots.
            Chore done = chore(c);
            if (done.isDone()) {
                list.removeIf(open -> open.getChoreId().equals(done.getChoreId()));
                list.add(done);
            }
        }
        boolean offline = house.getMetadata().isFromCache() || members.getMetadata().isFromCache()
                || openChores.getMetadata().isFromCache() || doneChores.getMetadata().isFromCache();
        state.setValue(new HouseholdState(HouseholdState.Status.READY, uid, householdId, house.getString("name"),
                house.getString("address"), house.getString("inviteCode"), adminUid, roommates, list, offline));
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

    private static Date date(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toDate();
    }

    private static long number(DocumentSnapshot doc, String field) {
        Long value = doc.getLong(field);
        return value == null ? 0 : value;
    }

    private static double decimal(DocumentSnapshot doc, String field) {
        Double value = doc.getDouble(field);
        return value == null ? 0 : value;
    }

    @Override
    protected void onCleared() {
        stop();
    }
}
