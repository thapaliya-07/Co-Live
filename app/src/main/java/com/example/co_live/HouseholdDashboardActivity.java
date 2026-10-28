package com.example.co_live;

import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.TextView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreException;
import com.google.firebase.firestore.Source;
import com.example.co_live.data.ChoreRepository;
import com.example.co_live.data.HouseholdLoadState;
import com.example.co_live.data.InviteCodes;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.MetadataChanges;
import com.google.firebase.firestore.QuerySnapshot;
import java.util.ArrayList;
import java.util.List;

public class HouseholdDashboardActivity extends HouseholdBaseActivity {
    private final FirebaseFirestore db = FirebaseFirestore.getInstance();
    private final ChoreRepository chores = new ChoreRepository();
    private ListenerRegistration userListener;
    private ListenerRegistration houseListener;
    private ListenerRegistration membersListener;
    private final HouseholdLoadState<DocumentSnapshot, QuerySnapshot> loadState = new HouseholdLoadState<>();
    private String householdId;
    private String membershipId;
    private String inviteCode;
    private boolean admin;
    private String listeningUid;
    private boolean attachWhenConfirmed;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (isFinishing()) return;
        configureWindow(R.layout.activity_household_dashboard);
        findViewById(R.id.createHouseholdButton).setOnClickListener(view ->
                startActivity(new Intent(this, CreateHouseholdActivity.class)));
        findViewById(R.id.joinHouseholdButton).setOnClickListener(view ->
                startActivity(new Intent(this, JoinHouseholdActivity.class)));
        findViewById(R.id.shareInviteButton).setOnClickListener(view -> shareInvite());
        findViewById(R.id.transferAdminButton).setOnClickListener(view -> selectSuccessor());
        findViewById(R.id.rotateInviteButton).setOnClickListener(view -> confirmRotation());
        findViewById(R.id.leaveHouseholdButton).setOnClickListener(view -> confirmLeave());
        findViewById(R.id.householdBack).setOnClickListener(view -> finish());
        findViewById(R.id.householdRetry).setOnClickListener(view -> startListening());
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (!isFinishing() && auth.getCurrentUser() != null) startListening();
    }

    @Override
    protected void onStop() {
        stopListening();
        super.onStop();
    }

    @Override
    protected void onHouseholdChanged() {
        startListening();
    }

    @Override
    protected void onLoadingChanged(boolean loading) {
        updateActions();
    }

    private void startListening() {
        stopListening();
        if (auth.getCurrentUser() == null) return;
        long session = loadState.start();
        listeningUid = auth.getCurrentUser().getUid();
        String uid = listeningUid;
        attachWhenConfirmed = false;
        showWaiting();
        userListener = db.collection("users").document(uid)
                .addSnapshotListener(MetadataChanges.INCLUDE, (user, error) -> {
                    if (!currentSession(session, uid)) return;
                    if (error != null) {
                        stopListening();
                        showReadError(error);
                        return;
                    }
                    if (user != null) acceptPointer(user, session, uid);
                });
    }

    private boolean currentSession(long session, String uid) {
        return loadState.currentSession(session) && auth.getCurrentUser() != null
                && uid.equals(auth.getCurrentUser().getUid()) && uid.equals(listeningUid);
    }

    private void acceptPointer(DocumentSnapshot user, long session, String uid) {
        // Wait for an acknowledged pointer. A local join/leave write is not authorization.
        if (user.getMetadata().isFromCache() || user.getMetadata().hasPendingWrites()) return;
        String id = user.exists() ? user.getString("householdId") : null;
        String mid = user.exists() ? user.getString("membershipId") : null;
        HouseholdLoadState.PointerAction action = loadState.pointer(id, mid, false, false);
        switch (action) {
            case EMPTY:
                detachHouse();
                householdId = null;
                membershipId = null;
                attachWhenConfirmed = false;
                showError("");
                findViewById(R.id.householdLoading).setVisibility(View.GONE);
                showEmpty(true);
                updateActions();
                break;
            case INVALID:
                detachHouse();
                householdId = null;
                membershipId = null;
                attachWhenConfirmed = false;
                showReadError(null);
                showError(getString(R.string.household_integrity_error));
                break;
            case ATTACH:
            case KEEP:
                if (action == HouseholdLoadState.PointerAction.ATTACH || attachWhenConfirmed) {
                    detachHouse();
                    householdId = id;
                    membershipId = mid;
                    attachWhenConfirmed = false;
                    showWaiting();
                    listenToHouse(id, uid, session, loadState.householdToken());
                }
                break;
            default:
                break;
        }
    }

    private void listenToHouse(String id, String uid, long session, long token) {
        houseListener = db.collection("households").document(id)
                .addSnapshotListener(MetadataChanges.INCLUDE, (house, error) -> {
                    if (!currentSession(session, uid) || !loadState.currentHousehold(token)) return;
                    if (error != null) {
                        streamFailed(error, HouseholdLoadState.Stream.HOUSEHOLD, uid, session, token);
                        return;
                    }
                    if (house == null) return;
                    HouseholdLoadState.SnapshotAction action = loadState.household(
                            token, house, house.exists(), house.getMetadata().isFromCache());
                    if (action == HouseholdLoadState.SnapshotAction.MISSING) {
                        streamFailed(new FirebaseFirestoreException("Household is missing.",
                                FirebaseFirestoreException.Code.NOT_FOUND),
                                HouseholdLoadState.Stream.HOUSEHOLD, uid, session, token);
                    } else if (action == HouseholdLoadState.SnapshotAction.ACCEPTED) {
                        renderHouse(uid);
                    }
                    // An initial cache miss is a loading state, not a missing server document.
                });
        membersListener = db.collection("households").document(id).collection("members")
                .orderBy("joinDate").addSnapshotListener(MetadataChanges.INCLUDE, (members, error) -> {
                    if (!currentSession(session, uid) || !loadState.currentHousehold(token)) return;
                    if (error != null) {
                        streamFailed(error, HouseholdLoadState.Stream.MEMBERS, uid, session, token);
                        return;
                    }
                    if (members == null) return;
                    if (loadState.members(token, members, members.isEmpty(), members.getMetadata().isFromCache())
                            == HouseholdLoadState.SnapshotAction.ACCEPTED) {
                        renderHouse(uid);
                    }
                });
    }

    private void streamFailed(FirebaseFirestoreException error, HouseholdLoadState.Stream stream,
            String uid, long session, long token) {
        if (!currentSession(session, uid) || !loadState.currentHousehold(token)) return;
        Log.w("HouseholdDashboard", stream + " stream failed: " + error.getCode());
        boolean recheck = error.getCode() == FirebaseFirestoreException.Code.PERMISSION_DENIED
                || error.getCode() == FirebaseFirestoreException.Code.NOT_FOUND
                || error.getCode() == FirebaseFirestoreException.Code.UNAVAILABLE;
        if (recheck && loadState.beginRecovery(token)) {
            // Error callbacks terminate Firestore listeners. Recheck membership on the
            // server and attach fresh streams even if the pointer values are unchanged.
            detachHouse();
            attachWhenConfirmed = true;
            showWaiting();
            long recoveryToken = loadState.householdToken();
            db.collection("users").document(uid).get(Source.SERVER).addOnCompleteListener(this, task -> {
                if (!currentSession(session, uid) || !loadState.currentHousehold(recoveryToken)) return;
                if (task.isSuccessful()) {
                    acceptPointer(task.getResult(), session, uid);
                } else {
                    attachWhenConfirmed = false;
                    loadState.failed(stream);
                    showReadError(task.getException());
                }
            });
            return;
        }
        loadState.failed(stream);
        if (stream == HouseholdLoadState.Stream.HOUSEHOLD && houseListener != null) {
            houseListener.remove();
            houseListener = null;
        } else if (stream == HouseholdLoadState.Stream.MEMBERS && membersListener != null) {
            membersListener.remove();
            membersListener = null;
        }
        showReadError(error);
    }

    private void showWaiting() {
        showError("");
        showEmpty(false);
        findViewById(R.id.householdDetails).setVisibility(View.GONE);
        ((TextView) findViewById(R.id.householdLoading)).setText(R.string.household_syncing);
        findViewById(R.id.householdLoading).setVisibility(View.VISIBLE);
        updateActions();
    }

    private void renderHouse(String uid) {
        DocumentSnapshot houseSnapshot = loadState.household();
        QuerySnapshot membersSnapshot = loadState.members();
        if (!loadState.ready()) return;
        int count = membersSnapshot.size();
        String status = getString(count >= 2 ? R.string.household_status_active
                : R.string.household_status_waiting);
        ((TextView) findViewById(R.id.householdDetailsText)).setText(
                getString(R.string.household_details, houseSnapshot.getString("name"),
                        houseSnapshot.getString("address"), InviteCodes.format(houseSnapshot.getString("inviteCode")),
                        status, count));
        String adminUid = houseSnapshot.getString("adminUid");
        admin = uid.equals(adminUid);
        inviteCode = houseSnapshot.getString("inviteCode");
        StringBuilder text = new StringBuilder();
        for (DocumentSnapshot member : membersSnapshot.getDocuments()) {
            text.append(memberLabel(member)).append(" — ")
                    .append(getString(member.getId().equals(adminUid)
                            ? R.string.household_role_admin : R.string.household_role_member)).append("\n");
        }
        ((TextView) findViewById(R.id.householdMembers)).setText(text.toString().trim());
        boolean cached = houseSnapshot.getMetadata().isFromCache()
                || membersSnapshot.getMetadata().isFromCache()
                || houseSnapshot.getMetadata().hasPendingWrites()
                || membersSnapshot.getMetadata().hasPendingWrites();
        findViewById(R.id.householdCacheNotice).setVisibility(cached ? View.VISIBLE : View.GONE);
        findViewById(R.id.householdAdminNotice).setVisibility(admin ? View.VISIBLE : View.GONE);
        findViewById(R.id.householdLoading).setVisibility(View.GONE);
        findViewById(R.id.householdDetails).setVisibility(View.VISIBLE);
        showError("");
        updateActions();
    }

    private String memberLabel(DocumentSnapshot member) {
        String name = member.getString("displayName");
        if (name != null && !name.trim().isEmpty()) return name.trim();
        String email = member.getString("email");
        return email == null || email.isEmpty() ? member.getId() : email;
    }

    private void updateActions() {
        if (findViewById(R.id.leaveHouseholdButton) == null) return;
        QuerySnapshot membersSnapshot = loadState.members();
        boolean ready = loadState.ready() && membershipId != null && !busy();
        findViewById(R.id.leaveHouseholdButton).setEnabled(ready && !admin);
        findViewById(R.id.shareInviteButton).setVisibility(admin ? View.VISIBLE : View.GONE);
        findViewById(R.id.rotateInviteButton).setVisibility(admin ? View.VISIBLE : View.GONE);
        findViewById(R.id.transferAdminButton).setVisibility(admin ? View.VISIBLE : View.GONE);
        findViewById(R.id.shareInviteButton).setEnabled(ready && admin);
        findViewById(R.id.rotateInviteButton).setEnabled(ready && admin);
        findViewById(R.id.transferAdminButton).setEnabled(ready && admin && membersSnapshot.size() > 1);
    }

    private void confirmLeave() {
        if (busy() || admin || householdId == null || membershipId == null) return;
        String hid = householdId;
        String mid = membershipId;
        String uid = auth.getCurrentUser() == null ? null : auth.getCurrentUser().getUid();
        if (uid == null) return;
        List<String> remaining = new ArrayList<>();
        QuerySnapshot membersSnapshot = loadState.members();
        if (membersSnapshot != null) {
            for (DocumentSnapshot member : membersSnapshot.getDocuments()) {
                if (!member.getId().equals(uid)) remaining.add(member.getId());
            }
        }
        new MaterialAlertDialogBuilder(this).setTitle(R.string.leave_household)
                .setMessage(R.string.household_leave_confirmation)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.leave_household, (dialog, which) -> {
                    if (busy()) return;
                    // Hand open chores to the others first; leaving still goes ahead if that fails,
                    // and any chore left behind shows as up for grabs.
                    submit(chores.releaseChoresOf(hid, uid, remaining)
                            .continueWithTask(released -> repository.leave(hid, mid)));
                }).show();
    }

    private void selectSuccessor() {
        QuerySnapshot membersSnapshot = loadState.members();
        if (busy() || !admin || membersSnapshot == null || auth.getCurrentUser() == null) return;
        String hid = householdId;
        String mid = membershipId;
        List<DocumentSnapshot> candidates = new ArrayList<>();
        for (DocumentSnapshot member : membersSnapshot.getDocuments()) {
            if (!member.getId().equals(auth.getCurrentUser().getUid())) candidates.add(member);
        }
        if (candidates.isEmpty()) return;
        String[] labels = new String[candidates.size()];
        for (int i = 0; i < labels.length; i++) labels[i] = memberLabel(candidates.get(i));
        new MaterialAlertDialogBuilder(this).setTitle(R.string.transfer_admin)
                .setItems(labels, (dialog, which) -> {
                    DocumentSnapshot selected = candidates.get(which);
                    new MaterialAlertDialogBuilder(this).setTitle(R.string.transfer_admin)
                            .setMessage(getString(R.string.household_transfer_confirmation, memberLabel(selected)))
                            .setNegativeButton(android.R.string.cancel, null)
                            .setPositiveButton(R.string.transfer_admin, (confirmation, button) -> {
                                if (!busy()) submit(repository.transferAdmin(hid, mid, selected.getId()));
                            }).show();
                }).setNegativeButton(android.R.string.cancel, null).show();
    }

    private void confirmRotation() {
        if (busy() || !admin || householdId == null || membershipId == null) return;
        String hid = householdId;
        String mid = membershipId;
        new MaterialAlertDialogBuilder(this).setTitle(R.string.rotate_invite)
                .setMessage(R.string.household_rotate_confirmation)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.rotate_invite, (dialog, which) -> {
                    if (!busy()) submit(repository.rotateInvite(hid, mid));
                }).show();
    }

    private void shareInvite() {
        if (!admin || inviteCode == null || busy()) return;
        Intent share = new Intent(Intent.ACTION_SEND);
        share.setType("text/plain");
        share.putExtra(Intent.EXTRA_TEXT, getString(R.string.household_share_message, InviteCodes.format(inviteCode)));
        startActivity(Intent.createChooser(share, getString(R.string.share_invite)));
    }

    private void showEmpty(boolean empty) {
        findViewById(R.id.noHousehold).setVisibility(empty ? View.VISIBLE : View.GONE);
        if (empty) findViewById(R.id.householdDetails).setVisibility(View.GONE);
    }

    private void showReadError(Exception error) {
        findViewById(R.id.householdLoading).setVisibility(View.GONE);
        findViewById(R.id.householdDetails).setVisibility(View.GONE);
        showEmpty(false);
        int message = R.string.household_read_error;
        if (error instanceof FirebaseFirestoreException) {
            FirebaseFirestoreException.Code code = ((FirebaseFirestoreException) error).getCode();
            if (code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                message = R.string.household_access_denied;
            } else if (code == FirebaseFirestoreException.Code.UNAVAILABLE
                    || code == FirebaseFirestoreException.Code.DEADLINE_EXCEEDED) {
                message = R.string.household_connection_error;
            }
        }
        showError(getString(message));
        updateActions();
    }

    private void detachHouse() {
        if (houseListener != null) houseListener.remove();
        if (membersListener != null) membersListener.remove();
        houseListener = null;
        membersListener = null;
        inviteCode = null;
        admin = false;
    }

    private void stopListening() {
        loadState.stop();
        listeningUid = null;
        attachWhenConfirmed = false;
        if (userListener != null) userListener.remove();
        userListener = null;
        detachHouse();
        householdId = null;
        membershipId = null;
    }
}

