package com.example.co_live.data;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreException;
import java.util.HashMap;
import java.util.Map;

/**
 * House board writes (UML Announcement sequence diagram). Anyone in the household can post;
 * the author edits; the author or the admin pins and deletes. firestore.rules enforces the same.
 *
 * households/{hid}/announcements/{id}: message, pinned, postedBy, createdAt, editedAt
 */
public class AnnouncementRepository {
    private final FirebaseFirestore db = FirebaseFirestore.getInstance();
    private final FirebaseAuth auth = FirebaseAuth.getInstance();

    /** UML postAnnouncement(msg, isPinned) -> createAnnouncement -> insert. */
    public Task<Void> post(String hid, String message, boolean pinned) {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) return signedOut();
        Map<String, Object> data = new HashMap<>();
        data.put("message", message);
        data.put("pinned", pinned);
        data.put("postedBy", user.getUid());
        data.put("createdAt", FieldValue.serverTimestamp());
        return board(hid).document().set(data);
    }

    /** UML editAnnouncement(id): author only. */
    public Task<Void> edit(String hid, String id, String message, boolean pinned) {
        if (auth.getCurrentUser() == null) return signedOut();
        Map<String, Object> changes = new HashMap<>();
        changes.put("message", message);
        changes.put("pinned", pinned);
        changes.put("editedAt", FieldValue.serverTimestamp());
        return board(hid).document(id).update(changes);
    }

    public Task<Void> setPinned(String hid, String id, boolean pinned) {
        if (auth.getCurrentUser() == null) return signedOut();
        return board(hid).document(id).update("pinned", pinned);
    }

    /** UML deleteAnnouncement(id). */
    public Task<Void> delete(String hid, String id) {
        if (auth.getCurrentUser() == null) return signedOut();
        return board(hid).document(id).delete();
    }

    private CollectionReference board(String hid) {
        return db.collection("households").document(hid).collection("announcements");
    }

    private static Task<Void> signedOut() {
        return Tasks.forException(new FirebaseFirestoreException("Sign in again.",
                FirebaseFirestoreException.Code.UNAUTHENTICATED));
    }
}
