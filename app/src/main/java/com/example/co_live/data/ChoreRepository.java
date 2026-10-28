package com.example.co_live.data;

import com.example.co_live.chore.ChoreScheduler;
import com.example.co_live.model.Chore;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.Timestamp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreException;
import com.google.firebase.firestore.QueryDocumentSnapshot;
import com.google.firebase.firestore.QuerySnapshot;
import com.google.firebase.firestore.Transaction;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Chore writes. Assignment and points run in transactions so two phones adding or finishing
 * chores at the same moment still rotate fairly. firestore.rules checks the same invariants.
 */
public class ChoreRepository {
    public static final int MAX_TITLE = 80;
    public static final int MAX_DESCRIPTION = 500;

    private final FirebaseFirestore db = FirebaseFirestore.getInstance();
    private final FirebaseAuth auth = FirebaseAuth.getInstance();

    /** Adds a chore and gives it to the roommate with the fewest points (UML: assignChore). */
    public Task<Void> add(String hid, String title, String description, Date dueDate, String frequency,
            int points, List<String> memberUids) {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) return signedOut();
        DocumentReference chore = chores(hid).document();
        return db.runTransaction(tx -> {
            String assignee = ChoreScheduler.pickAssignee(candidates(tx, hid, memberUids, null, 0));
            tx.set(chore, choreData(user.getUid(), assignee, title, description, dueDate, frequency, points));
            return null;
        });
    }

    /**
     * Marks a chore done, credits its points to the person who did it and, for a recurring chore,
     * creates the next one for whoever now has the fewest points (UML: markComplete + rotateChore).
     */
    public Task<Void> complete(String hid, String choreId, List<String> memberUids) {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) return signedOut();
        String uid = user.getUid();
        DocumentReference choreRef = chores(hid).document(choreId);
        DocumentReference mine = member(hid, uid);
        DocumentReference next = chores(hid).document();
        return db.runTransaction(tx -> {
            DocumentSnapshot chore = tx.get(choreRef);
            DocumentSnapshot me = tx.get(mine);
            if (!chore.exists() || Chore.STATUS_DONE.equals(chore.getString("status"))) {
                throw error("This chore is already done.", FirebaseFirestoreException.Code.FAILED_PRECONDITION);
            }
            if (!me.exists()) {
                throw error("You are no longer in this household.", FirebaseFirestoreException.Code.PERMISSION_DENIED);
            }
            String assignee = chore.getString("assignedTo");
            if (assignee != null && !assignee.equals(uid) && tx.get(member(hid, assignee)).exists()) {
                throw error("This chore belongs to another roommate.", FirebaseFirestoreException.Code.PERMISSION_DENIED);
            }
            long points = number(chore, "points");
            String frequency = chore.getString("frequency");
            List<ChoreScheduler.Candidate> rotation = ChoreScheduler.isRecurring(frequency)
                    ? candidates(tx, hid, memberUids, uid, points) : null;

            Map<String, Object> done = new HashMap<>();
            done.put("status", Chore.STATUS_DONE);
            done.put("completedBy", uid);
            done.put("completedAt", FieldValue.serverTimestamp());
            tx.update(choreRef, done);
            Map<String, Object> credit = new HashMap<>();
            credit.put("chorePoints", number(me, "chorePoints") + points);
            credit.put("lastChoreId", choreId);
            tx.update(mine, credit);
            if (rotation != null) {
                Timestamp due = chore.getTimestamp("dueDate");
                Date nextDue = ChoreScheduler.nextDueDate(due == null ? null : due.toDate(), frequency, new Date());
                tx.set(next, choreData(uid, ChoreScheduler.pickAssignee(rotation), chore.getString("title"),
                        chore.getString("description"), nextDue, frequency, (int) points));
            }
            return null;
        });
    }

    /** Takes an unassigned chore, or one whose roommate has left. */
    public Task<Void> claim(String hid, String choreId) {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) return signedOut();
        DocumentReference choreRef = chores(hid).document(choreId);
        return db.runTransaction(tx -> {
            DocumentSnapshot chore = tx.get(choreRef);
            if (!chore.exists() || Chore.STATUS_DONE.equals(chore.getString("status"))) {
                throw error("This chore is already done.", FirebaseFirestoreException.Code.FAILED_PRECONDITION);
            }
            String assignee = chore.getString("assignedTo");
            if (assignee != null && !assignee.equals(user.getUid()) && tx.get(member(hid, assignee)).exists()) {
                throw error("This chore belongs to another roommate.", FirebaseFirestoreException.Code.FAILED_PRECONDITION);
            }
            Map<String, Object> update = new HashMap<>();
            update.put("assignedTo", user.getUid());
            update.put("status", Chore.STATUS_PENDING);
            tx.update(choreRef, update);
            return null;
        });
    }

    public Task<Void> delete(String hid, String choreId) {
        if (auth.getCurrentUser() == null) return signedOut();
        return chores(hid).document(choreId).delete();
    }

    /**
     * Hands a leaving roommate's open chores to the others, fewest points first
     * (activity diagram: "Member joins / leaves household" -> rebalance).
     */
    public Task<Void> releaseChoresOf(String hid, String uid, List<String> remainingUids) {
        if (auth.getCurrentUser() == null) return signedOut();
        return chores(hid).whereEqualTo("assignedTo", uid).whereEqualTo("status", Chore.STATUS_PENDING).get()
                .onSuccessTask(open -> rebalance(hid, open, remainingUids));
    }

    private Task<Void> rebalance(String hid, QuerySnapshot open, List<String> remainingUids) {
        if (open == null || open.isEmpty()) return Tasks.forResult(null);
        return db.runTransaction(tx -> {
            List<ChoreScheduler.Candidate> pool = candidates(tx, hid, remainingUids, null, 0);
            List<DocumentSnapshot> fresh = new ArrayList<>();
            for (QueryDocumentSnapshot doc : open) fresh.add(tx.get(doc.getReference()));
            for (DocumentSnapshot chore : fresh) {
                if (!chore.exists() || !Chore.STATUS_PENDING.equals(chore.getString("status"))) continue;
                String assignee = ChoreScheduler.pickAssignee(pool);
                Map<String, Object> update = new HashMap<>();
                update.put("assignedTo", assignee);
                update.put("status", assignee == null ? Chore.STATUS_UNASSIGNED : Chore.STATUS_PENDING);
                tx.update(chore.getReference(), update);
                // Count the handed-over chore so the next one goes to someone else.
                pool = credit(pool, assignee, number(chore, "points"));
            }
            return null;
        });
    }

    /** Reads each listed member inside the transaction; anyone who already left is skipped. */
    private List<ChoreScheduler.Candidate> candidates(Transaction tx, String hid, List<String> uids,
            String bonusUid, long bonus) throws FirebaseFirestoreException {
        List<ChoreScheduler.Candidate> result = new ArrayList<>();
        for (String uid : uids) {
            DocumentSnapshot member = tx.get(member(hid, uid));
            if (!member.exists()) continue;
            Timestamp joined = member.getTimestamp("joinDate");
            long points = number(member, "chorePoints") + (uid.equals(bonusUid) ? bonus : 0);
            result.add(new ChoreScheduler.Candidate(uid, points, joined == null ? Long.MAX_VALUE : joined.toDate().getTime()));
        }
        return result;
    }

    private static List<ChoreScheduler.Candidate> credit(List<ChoreScheduler.Candidate> pool, String uid, long points) {
        List<ChoreScheduler.Candidate> result = new ArrayList<>();
        for (ChoreScheduler.Candidate c : pool) {
            result.add(c.uid.equals(uid) ? new ChoreScheduler.Candidate(c.uid, c.points + points, c.joinedAtMillis) : c);
        }
        return result;
    }

    private static Map<String, Object> choreData(String createdBy, String assignee, String title, String description,
            Date dueDate, String frequency, int points) {
        Map<String, Object> data = new HashMap<>();
        data.put("title", title);
        data.put("description", description == null ? "" : description);
        data.put("dueDate", new Timestamp(dueDate));
        data.put("frequency", frequency);
        data.put("points", points);
        data.put("assignedTo", assignee);
        data.put("status", assignee == null ? Chore.STATUS_UNASSIGNED : Chore.STATUS_PENDING);
        data.put("createdBy", createdBy);
        data.put("createdAt", FieldValue.serverTimestamp());
        return data;
    }

    private DocumentReference member(String hid, String uid) {
        return db.collection("households").document(hid).collection("members").document(uid);
    }

    private CollectionReference chores(String hid) {
        return db.collection("households").document(hid).collection("chores");
    }

    private static long number(DocumentSnapshot doc, String field) {
        Long value = doc.getLong(field);
        return value == null ? 0 : value;
    }

    private static Task<Void> signedOut() {
        return Tasks.forException(error("Sign in again.", FirebaseFirestoreException.Code.UNAUTHENTICATED));
    }

    private static FirebaseFirestoreException error(String message, FirebaseFirestoreException.Code code) {
        return new FirebaseFirestoreException(message, code);
    }
}
