package com.example.co_live.ui;

import com.example.co_live.model.Chore;
import com.example.co_live.model.Roommate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Immutable snapshot of the signed-in user's household, shared by every tab. */
public final class HouseholdState {
    public enum Status { LOADING, NO_HOUSEHOLD, READY, ERROR }

    public final Status status;
    public final String myUid;
    public final String householdId;
    public final String name;
    public final String address;
    public final String inviteCode;
    public final String adminUid;
    public final List<Roommate> roommates;
    public final List<Chore> chores;
    public final boolean offline;

    HouseholdState(Status status, String myUid, String householdId, String name, String address, String inviteCode,
            String adminUid, List<Roommate> roommates, List<Chore> chores, boolean offline) {
        this.status = status;
        this.myUid = myUid;
        this.householdId = householdId;
        this.name = name;
        this.address = address;
        this.inviteCode = inviteCode;
        this.adminUid = adminUid;
        this.roommates = Collections.unmodifiableList(new ArrayList<>(roommates));
        this.chores = Collections.unmodifiableList(new ArrayList<>(chores));
        this.offline = offline;
    }

    static HouseholdState of(Status status, String myUid) {
        return new HouseholdState(status, myUid, null, null, null, null, null,
                Collections.<Roommate>emptyList(), Collections.<Chore>emptyList(), false);
    }

    public boolean isReady() {
        return status == Status.READY;
    }

    public boolean amAdmin() {
        return myUid != null && myUid.equals(adminUid);
    }

    public Roommate me() {
        return roommate(myUid);
    }

    public Roommate roommate(String uid) {
        if (uid == null) return null;
        for (Roommate r : roommates) if (uid.equals(r.getUserId())) return r;
        return null;
    }

    public List<String> memberUids() {
        List<String> uids = new ArrayList<>();
        for (Roommate r : roommates) uids.add(r.getUserId());
        return uids;
    }

    /** True when the chore has nobody, or its roommate has left: anyone may take it. */
    public boolean isUpForGrabs(Chore chore) {
        return !chore.isDone() && roommate(chore.getAssignedTo()) == null;
    }

    public boolean canComplete(Chore chore) {
        return !chore.isDone() && (isUpForGrabs(chore) || (myUid != null && myUid.equals(chore.getAssignedTo())));
    }

    public boolean canDelete(Chore chore) {
        return amAdmin() || (myUid != null && myUid.equals(chore.getCreatedBy()));
    }

    public List<Chore> openChoresFor(String uid) {
        List<Chore> result = new ArrayList<>();
        for (Chore c : chores) if (!c.isDone() && uid != null && uid.equals(c.getAssignedTo())) result.add(c);
        return result;
    }

    public List<Chore> openChores() {
        List<Chore> result = new ArrayList<>();
        for (Chore c : chores) if (!c.isDone()) result.add(c);
        return result;
    }

    public List<Chore> doneChores() {
        List<Chore> result = new ArrayList<>();
        for (Chore c : chores) if (c.isDone()) result.add(c);
        // Most recently finished first.
        Collections.sort(result, (a, b) -> {
            long x = a.getCompletedAt() == null ? Long.MAX_VALUE : a.getCompletedAt().getTime();
            long y = b.getCompletedAt() == null ? Long.MAX_VALUE : b.getCompletedAt().getTime();
            return Long.compare(y, x);
        });
        return result;
    }

    public int topPoints() {
        int top = 0;
        for (Roommate r : roommates) top = Math.max(top, r.getChorePoints());
        return top;
    }
}
