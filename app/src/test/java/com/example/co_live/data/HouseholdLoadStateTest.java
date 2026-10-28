package com.example.co_live.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.example.co_live.data.HouseholdLoadState.PointerAction;
import com.example.co_live.data.HouseholdLoadState.SnapshotAction;
import com.example.co_live.data.HouseholdLoadState.Stream;
import org.junit.Before;
import org.junit.Test;

/** The household screen loads three streams that arrive in any order; these are the tricky orders. */
public class HouseholdLoadStateTest {
    private HouseholdLoadState<String, String> state;

    @Before
    public void setUp() {
        state = new HouseholdLoadState<>();
    }

    private long attached() {
        state.start();
        assertEquals(PointerAction.ATTACH, state.pointer("H1", "M1", false, false));
        return state.householdToken();
    }

    @Test
    public void waitsForTheServerBeforeDecidingAnything() {
        assertEquals("not started", PointerAction.WAIT, state.pointer("H1", "M1", false, false));
        state.start();
        assertEquals(PointerAction.WAIT, state.pointer("H1", "M1", true, false));
        assertEquals(PointerAction.WAIT, state.pointer("H1", "M1", false, true));
    }

    @Test
    public void noHouseholdOrBrokenPointer() {
        state.start();
        assertEquals(PointerAction.EMPTY, state.pointer(null, null, false, false));
        assertEquals(PointerAction.INVALID, state.pointer("H1", null, false, false));
    }

    @Test
    public void samePointerKeepsListeners() {
        attached();
        assertEquals(PointerAction.KEEP, state.pointer("H1", "M1", false, false));
        assertEquals(PointerAction.ATTACH, state.pointer("H2", "M2", false, false));
    }

    @Test
    public void readyOnceBothStreamsArrive() {
        long token = attached();
        assertFalse(state.ready());
        assertEquals(SnapshotAction.ACCEPTED, state.household(token, "house", true, false));
        assertFalse(state.ready());
        assertEquals(SnapshotAction.ACCEPTED, state.members(token, "members", false, false));
        assertTrue(state.ready());
        assertEquals("house", state.household());
        assertEquals("members", state.members());
    }

    @Test
    public void lateSnapshotsFromAnOldHouseholdAreIgnored() {
        long old = attached();
        state.pointer("H2", "M2", false, false);
        assertEquals(SnapshotAction.STALE, state.household(old, "old house", true, false));
        assertEquals(SnapshotAction.STALE, state.members(old, "old members", false, false));
        assertNull(state.household());
    }

    @Test
    public void emptyCacheIsNotTheFinalAnswer() {
        long token = attached();
        assertEquals(SnapshotAction.WAIT, state.household(token, null, false, true));
        assertEquals(SnapshotAction.MISSING, state.household(token, null, false, false));
        assertEquals(SnapshotAction.WAIT, state.members(token, null, true, true));
        assertEquals(SnapshotAction.ACCEPTED, state.members(token, "", true, false));
    }

    @Test
    public void recoveryIsTriedOncePerMembership() {
        long token = attached();
        assertTrue(state.beginRecovery(token));
        assertFalse("old token is invalid after recovery", state.beginRecovery(token));
        assertFalse(state.beginRecovery(state.householdToken()));
        // A fresh membership gets its own single retry.
        state.pointer("H2", "M2", false, false);
        assertTrue(state.beginRecovery(state.householdToken()));
    }

    @Test
    public void oneFailedStreamKeepsTheOther() {
        long token = attached();
        state.household(token, "house", true, false);
        state.members(token, "members", false, false);
        state.failed(Stream.MEMBERS);
        assertEquals("house", state.household());
        assertNull(state.members());
        assertFalse(state.ready());
        state.failed(Stream.HOUSEHOLD);
        assertNull(state.household());
    }

    @Test
    public void stopForgetsEverythingAndOldSessionsGoStale() {
        long session = state.start();
        state.pointer("H1", "M1", false, false);
        long token = state.householdToken();
        state.stop();
        assertFalse(state.currentSession(session));
        assertFalse(state.currentHousehold(token));
        assertEquals(SnapshotAction.STALE, state.household(token, "house", true, false));
        long next = state.start();
        assertTrue(state.currentSession(next));
        assertFalse(state.currentSession(session));
    }

    @Test
    public void leavingClearsTheHousehold() {
        long token = attached();
        state.household(token, "house", true, false);
        assertEquals(PointerAction.EMPTY, state.pointer(null, null, false, false));
        assertNull(state.household());
        assertFalse(state.currentHousehold(state.householdToken()));
    }
}
