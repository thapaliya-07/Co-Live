package com.example.co_live.data;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreException;
import com.google.firebase.firestore.SetOptions;
import com.google.firebase.firestore.Transaction;
import java.security.SecureRandom;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Spark client. Every write is additionally authorized by firestore.spark.rules. */
public class HouseholdRepository {
    private static final SecureRandom RANDOM = new SecureRandom();
    private final FirebaseFirestore db = FirebaseFirestore.getInstance();
    private final FirebaseAuth auth = FirebaseAuth.getInstance();

    public Task<Void> create(String name, String address) {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) return signedOut();
        return createAttempt(user, name.trim(), address.trim(), 0);
    }

    private Task<Void> createAttempt(FirebaseUser user, String name, String address, int attempt) {
        String code = newCode();
        String membershipId = UUID.randomUUID().toString();
        DocumentReference house = db.collection("households").document();
        DocumentReference profile = db.collection("users").document(user.getUid());
        DocumentReference invite = db.collection("householdInvites").document(code);
        Task<Void> operation = db.runTransaction(tx -> {
            DocumentSnapshot pointer = tx.get(profile);
            DocumentSnapshot candidate = tx.get(invite);
            requireFree(pointer);
            if (candidate.exists()) throw new InviteCollisionException();
            Map<String, Object> data = new HashMap<>();
            data.put("name", name);
            data.put("address", address);
            data.put("creatorUid", user.getUid());
            data.put("adminUid", user.getUid());
            data.put("inviteCode", code);
            data.put("createdDate", FieldValue.serverTimestamp());
            tx.set(house, data);
            tx.set(invite, inviteData(house.getId()));
            tx.set(house.collection("members").document(user.getUid()),
                    memberData(user, membershipId, code));
            tx.set(profile, pointerData(user.getUid(), house.getId(), membershipId), SetOptions.merge());
            return null;
        });
        return operation.continueWithTask(task -> {
            if (!task.isSuccessful() && task.getException() instanceof InviteCollisionException && attempt < 4) {
                return createAttempt(user, name, address, attempt + 1);
            }
            return task;
        });
    }

    public Task<Void> join(String suppliedCode) {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) return signedOut();
        String code = suppliedCode.trim().toUpperCase(Locale.ROOT);
        if (!code.matches("[A-F0-9]{64}")) {
            return Tasks.forException(error("Invalid invite code.", FirebaseFirestoreException.Code.INVALID_ARGUMENT));
        }
        DocumentReference profile = db.collection("users").document(user.getUid());
        DocumentReference invite = db.collection("householdInvites").document(code);
        String membershipId = UUID.randomUUID().toString();
        return db.runTransaction(tx -> {
            DocumentSnapshot pointer = tx.get(profile);
            DocumentSnapshot invitation = tx.get(invite);
            requireFree(pointer);
            String hid = invitation.exists() && Boolean.TRUE.equals(invitation.getBoolean("active"))
                    ? invitation.getString("householdId") : null;
            if (hid == null || !hid.matches("[A-Za-z0-9]{20}")) {
                throw error("Invite is invalid or revoked.", FirebaseFirestoreException.Code.NOT_FOUND);
            }
            DocumentReference member = db.collection("households").document(hid)
                    .collection("members").document(user.getUid());
            if (tx.get(member).exists()) {
                throw error("Already a member.", FirebaseFirestoreException.Code.ALREADY_EXISTS);
            }
            // No private household read before joining. Rules validate this bearer code
            // against both the invite mapping and current household in the atomic write.
            tx.set(member, memberData(user, membershipId, code));
            tx.set(profile, pointerData(user.getUid(), hid, membershipId), SetOptions.merge());
            return null;
        });
    }

    public Task<Void> leave(String hid, String expectedMembershipId) {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) return signedOut();
        return db.runTransaction(tx -> {
            DocumentReference profile = db.collection("users").document(user.getUid());
            DocumentReference house = db.collection("households").document(hid);
            DocumentReference member = house.collection("members").document(user.getUid());
            DocumentSnapshot pointer = tx.get(profile);
            DocumentSnapshot membership = tx.get(member);
            requireCurrent(pointer, membership, hid, expectedMembershipId);
            DocumentSnapshot household = tx.get(house);
            if (user.getUid().equals(household.getString("adminUid"))) {
                throw error("Transfer admin rights to an existing member before leaving.",
                        FirebaseFirestoreException.Code.FAILED_PRECONDITION);
            }
            tx.delete(member);
            tx.set(profile, pointerData(user.getUid(), null, null), SetOptions.merge());
            return null;
        });
    }

    public Task<Void> transferAdmin(String hid, String membershipId, String targetUid) {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) return signedOut();
        return db.runTransaction(tx -> {
            DocumentReference house = db.collection("households").document(hid);
            requireAdmin(tx, user, house, membershipId);
            DocumentSnapshot target = tx.get(house.collection("members").document(targetUid));
            if (!target.exists() || targetUid.equals(user.getUid())) {
                throw error("Select another existing member.", FirebaseFirestoreException.Code.FAILED_PRECONDITION);
            }
            tx.update(house, "adminUid", targetUid);
            return null;
        });
    }

    public Task<Void> rotateInvite(String hid, String membershipId) {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) return signedOut();
        return rotateAttempt(user, hid, membershipId, 0);
    }

    private Task<Void> rotateAttempt(FirebaseUser user, String hid, String membershipId, int attempt) {
        String code = newCode();
        DocumentReference house = db.collection("households").document(hid);
        DocumentReference invite = db.collection("householdInvites").document(code);
        Task<Void> operation = db.runTransaction(tx -> {
            DocumentSnapshot household = requireAdmin(tx, user, house, membershipId);
            String oldCode = household.getString("inviteCode");
            if (tx.get(invite).exists()) throw new InviteCollisionException();
            tx.set(invite, inviteData(hid));
            tx.update(house, "inviteCode", code);
            tx.update(db.collection("householdInvites").document(oldCode), "active", false);
            return null;
        });
        return operation.continueWithTask(task -> {
            if (!task.isSuccessful() && task.getException() instanceof InviteCollisionException && attempt < 4) {
                return rotateAttempt(user, hid, membershipId, attempt + 1);
            }
            return task;
        });
    }

    private DocumentSnapshot requireAdmin(Transaction tx, FirebaseUser user,
            DocumentReference house, String membershipId) throws FirebaseFirestoreException {
        DocumentSnapshot pointer = tx.get(db.collection("users").document(user.getUid()));
        DocumentSnapshot member = tx.get(house.collection("members").document(user.getUid()));
        requireCurrent(pointer, member, house.getId(), membershipId);
        DocumentSnapshot household = tx.get(house);
        if (!user.getUid().equals(household.getString("adminUid"))) {
            throw error("Only the current admin can do this.", FirebaseFirestoreException.Code.PERMISSION_DENIED);
        }
        return household;
    }

    private static void requireCurrent(DocumentSnapshot pointer, DocumentSnapshot member,
            String hid, String expectedId) throws FirebaseFirestoreException {
        if (expectedId == null || !pointer.exists() || !member.exists()
                || !Objects.equals(pointer.getString("householdId"), hid)
                || !Objects.equals(pointer.getString("membershipId"), expectedId)
                || !Objects.equals(member.getString("membershipId"), expectedId)) {
            throw error("Membership changed. Refresh before trying again.",
                    FirebaseFirestoreException.Code.FAILED_PRECONDITION);
        }
    }

    private static void requireFree(DocumentSnapshot pointer) throws FirebaseFirestoreException {
        if (pointer.exists() && pointer.get("householdId") != null) {
            throw error("Already in a household.", FirebaseFirestoreException.Code.ALREADY_EXISTS);
        }
    }

    private static Map<String, Object> pointerData(String uid, String hid, String mid) {
        Map<String, Object> data = new HashMap<>();
        data.put("uid", uid);
        data.put("householdId", hid);
        data.put("membershipId", mid);
        data.put("updatedAt", FieldValue.serverTimestamp());
        return data;
    }

    private static Map<String, Object> memberData(FirebaseUser user, String mid, String code) {
        Map<String, Object> data = new HashMap<>();
        data.put("uid", user.getUid());
        data.put("email", user.getEmail());
        data.put("membershipId", mid);
        data.put("inviteCode", code);
        data.put("joinDate", FieldValue.serverTimestamp());
        return data;
    }

    private static Map<String, Object> inviteData(String hid) {
        Map<String, Object> data = new HashMap<>();
        data.put("householdId", hid);
        data.put("active", true);
        data.put("createdDate", FieldValue.serverTimestamp());
        return data;
    }

    private static String newCode() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        char[] hex = "0123456789ABCDEF".toCharArray();
        StringBuilder result = new StringBuilder(64);
        for (byte value : bytes) {
            result.append(hex[(value & 255) >>> 4]).append(hex[value & 15]);
        }
        return result.toString();
    }

    private static Task<Void> signedOut() {
        return Tasks.forException(error("Sign in again.", FirebaseFirestoreException.Code.UNAUTHENTICATED));
    }

    private static FirebaseFirestoreException error(String message, FirebaseFirestoreException.Code code) {
        return new FirebaseFirestoreException(message, code);
    }

    private static class InviteCollisionException extends FirebaseFirestoreException {
        InviteCollisionException() {
            super("Invite collision. Generate another code.", Code.ALREADY_EXISTS);
        }
    }
}

