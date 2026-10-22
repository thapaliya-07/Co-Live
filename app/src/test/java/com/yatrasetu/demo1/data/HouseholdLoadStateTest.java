package com.yatrasetu.demo1.data;

import org.junit.Test;
import static org.junit.Assert.*;

public class HouseholdLoadStateTest {
    private HouseholdLoadState<String, String> attached() {
        HouseholdLoadState<String, String> state = new HouseholdLoadState<>();
        state.start();
        assertEquals(HouseholdLoadState.PointerAction.ATTACH, state.pointer("home", "membership", false, false));
        return state;
    }

    @Test
    public void cachedOrPendingPointerDoesNotStartProtectedQueries() {
        HouseholdLoadState<String, String> state = new HouseholdLoadState<>();
        state.start();
        assertEquals(HouseholdLoadState.PointerAction.WAIT, state.pointer("home", "membership", true, false));
        assertFalse(state.currentHousehold(state.householdToken()));
        assertEquals(HouseholdLoadState.PointerAction.WAIT, state.pointer("home", "membership", false, true));
        assertFalse(state.currentHousehold(state.householdToken()));
        assertEquals(HouseholdLoadState.PointerAction.ATTACH, state.pointer("home", "membership", false, false));
    }

    @Test
    public void cacheMissThenServerHouseholdKeepsAlreadyLoadedMembers() {
        HouseholdLoadState<String, String> state = attached();
        long token = state.householdToken();
        state.members(token, "members", false, false);
        assertEquals(HouseholdLoadState.SnapshotAction.WAIT, state.household(token, null, false, true));
        assertEquals("members", state.members());
        assertFalse(state.ready());
        state.household(token, "home", true, false);
        assertTrue(state.ready());
    }

    @Test
    public void emptyCachedMembersWaitForServerWithoutDiscardingHousehold() {
        HouseholdLoadState<String, String> state = attached();
        long token = state.householdToken();
        state.household(token, "home", true, false);
        assertEquals(HouseholdLoadState.SnapshotAction.WAIT, state.members(token, "empty", true, true));
        assertFalse(state.ready());
        state.members(token, "members", false, false);
        assertTrue(state.ready());
    }

    @Test
    public void independentlyArrivingSnapshotsWorkInEitherOrder() {
        HouseholdLoadState<String, String> state = attached();
        long token = state.householdToken();
        state.household(token, "home", true, false);
        assertFalse(state.ready());
        state.members(token, "members", false, false);
        assertTrue(state.ready());
    }

    @Test
    public void realServerMissingHouseholdIsStillAnError() {
        HouseholdLoadState<String, String> state = attached();
        assertEquals(HouseholdLoadState.SnapshotAction.MISSING,
                state.household(state.householdToken(), null, false, false));
        assertFalse(state.ready());
    }

    @Test
    public void aFailedStreamDoesNotEraseItsHealthyCompanion() {
        HouseholdLoadState<String, String> state = attached();
        long token = state.householdToken();
        state.household(token, "home", true, false);
        state.members(token, "members", false, false);
        state.failed(HouseholdLoadState.Stream.HOUSEHOLD);
        assertEquals("members", state.members());
        state.household(token, "recovered home", true, false);
        assertTrue(state.ready());
        state.failed(HouseholdLoadState.Stream.MEMBERS);
        assertEquals("recovered home", state.household());
    }

    @Test
    public void sameHouseholdRejoinInvalidatesOldCallbacksByMembershipGeneration() {
        HouseholdLoadState<String, String> state = attached();
        long oldToken = state.householdToken();
        state.pointer("home", "new membership", false, false);
        assertEquals(HouseholdLoadState.SnapshotAction.STALE,
                state.household(oldToken, "old home", true, false));
        assertEquals(HouseholdLoadState.SnapshotAction.STALE,
                state.members(oldToken, "old members", false, false));
        assertFalse(state.beginRecovery(oldToken));
    }

    @Test
    public void householdChangeAndLeaveInvalidateOldStreams() {
        HouseholdLoadState<String, String> state = attached();
        long old = state.householdToken();
        state.pointer("another home", "another membership", false, false);
        assertFalse(state.currentHousehold(old));
        long current = state.householdToken();
        assertEquals(HouseholdLoadState.PointerAction.EMPTY, state.pointer(null, null, false, false));
        assertFalse(state.currentHousehold(current));
    }

    @Test
    public void stopOrRefreshRejectsBothOldPointerAndHouseholdCallbacks() {
        HouseholdLoadState<String, String> state = new HouseholdLoadState<>();
        long session = state.start();
        state.pointer("home", "membership", false, false);
        long household = state.householdToken();
        state.stop();
        assertFalse(state.currentSession(session));
        assertFalse(state.currentHousehold(household));
        state.start();
        assertFalse(state.currentSession(session));
    }

    @Test
    public void terminalListenerRecoveryInvalidatesCallbacksAndIsBounded() {
        HouseholdLoadState<String, String> state = attached();
        long oldToken = state.householdToken();
        assertTrue(state.beginRecovery(oldToken));
        assertFalse(state.currentHousehold(oldToken));
        assertEquals(HouseholdLoadState.PointerAction.KEEP, state.pointer("home", "membership", false, false));
        long newToken = state.householdToken();
        assertTrue(state.currentHousehold(newToken));
        assertFalse(state.beginRecovery(newToken));
        state.household(newToken, "home", true, false);
        state.members(newToken, "members", false, false);
        assertTrue(state.ready());
    }

    @Test
    public void confirmedChangedMembershipGetsItsOwnRecoveryBudget() {
        HouseholdLoadState<String, String> state = attached();
        assertTrue(state.beginRecovery(state.householdToken()));
        state.pointer("home", "new membership", false, false);
        assertTrue(state.beginRecovery(state.householdToken()));
    }

    @Test
    public void authoritativeEmptyAndInvalidPointersAreDifferentFromUnconfirmedCache() {
        HouseholdLoadState<String, String> state = attached();
        assertEquals(HouseholdLoadState.PointerAction.WAIT, state.pointer(null, null, true, false));
        assertTrue(state.currentHousehold(state.householdToken()));
        assertEquals(HouseholdLoadState.PointerAction.INVALID, state.pointer("home", null, false, false));
        assertFalse(state.currentHousehold(state.householdToken()));
        assertEquals(HouseholdLoadState.PointerAction.EMPTY, state.pointer(null, null, false, false));
    }
}
