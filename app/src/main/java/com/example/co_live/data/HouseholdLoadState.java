package com.example.co_live.data;

import java.util.Objects;

/**
 * Coordinates independently arriving pointer/household/member snapshots.
 * Plain Java so cache, lifecycle and retry sequences can be regression-tested.
 */
public final class HouseholdLoadState<H, M> {
    public enum PointerAction { WAIT, EMPTY, INVALID, ATTACH, KEEP }
    public enum SnapshotAction { STALE, WAIT, ACCEPTED, MISSING }
    public enum Stream { HOUSEHOLD, MEMBERS }

    private long sessionToken;
    private long householdToken;
    private boolean active;
    private boolean recoveryUsed;
    private String householdId;
    private String membershipId;
    private H household;
    private M members;

    public long start() {
        stop();
        active = true;
        return sessionToken;
    }

    public void stop() {
        active = false;
        sessionToken++;
        householdToken++;
        householdId = null;
        membershipId = null;
        household = null;
        members = null;
        recoveryUsed = false;
    }

    public boolean currentSession(long token) {
        return active && token == sessionToken;
    }

    public boolean currentHousehold(long token) {
        return active && householdId != null && token == householdToken;
    }

    public PointerAction pointer(String hid, String mid, boolean fromCache, boolean pendingWrites) {
        if (!active || fromCache || pendingWrites) return PointerAction.WAIT;
        if (hid == null || mid == null) {
            invalidateHousehold();
            householdId = null;
            membershipId = null;
            recoveryUsed = false;
            return hid == null ? PointerAction.EMPTY : PointerAction.INVALID;
        }
        if (!Objects.equals(hid, householdId) || !Objects.equals(mid, membershipId)) {
            invalidateHousehold();
            householdId = hid;
            membershipId = mid;
            recoveryUsed = false;
            return PointerAction.ATTACH;
        }
        return PointerAction.KEEP;
    }

    public long householdToken() {
        return householdToken;
    }

    public SnapshotAction household(long token, H snapshot, boolean exists, boolean fromCache) {
        if (!currentHousehold(token)) return SnapshotAction.STALE;
        if (!exists && fromCache) return SnapshotAction.WAIT;
        household = exists ? snapshot : null;
        return exists ? SnapshotAction.ACCEPTED : SnapshotAction.MISSING;
    }

    public SnapshotAction members(long token, M snapshot, boolean empty, boolean fromCache) {
        if (!currentHousehold(token)) return SnapshotAction.STALE;
        if (empty && fromCache) return SnapshotAction.WAIT;
        members = snapshot;
        return SnapshotAction.ACCEPTED;
    }

    /** One server membership recheck per confirmed membership, not an unbounded loop. */
    public boolean beginRecovery(long token) {
        if (!currentHousehold(token) || recoveryUsed) return false;
        recoveryUsed = true;
        invalidateHousehold();
        return true;
    }

    public void failed(Stream stream) {
        // Do not erase the independent stream; its next event may not repeat.
        if (stream == Stream.HOUSEHOLD) household = null;
        else members = null;
    }

    public H household() { return household; }
    public M members() { return members; }
    public boolean ready() { return household != null && members != null; }

    private void invalidateHousehold() {
        householdToken++;
        household = null;
        members = null;
    }
}

