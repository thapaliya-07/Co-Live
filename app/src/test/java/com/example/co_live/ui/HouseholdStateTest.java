package com.example.co_live.ui;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.example.co_live.model.Chore;
import com.example.co_live.model.Roommate;
import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;

public class HouseholdStateTest {
    private final Roommate alice = roommate("alice");
    private final Roommate bob = roommate("bob");
    private final Chore chore = new Chore("chore", "house", "alice", "Trash", "", null,
            "once", 3, Chore.STATUS_PENDING);

    @Test
    public void bothAssigneeAndOtherCurrentMemberCanComplete() {
        assertTrue(stateFor("alice").canComplete(chore));
        assertTrue(stateFor("bob").canComplete(chore));
        assertFalse(stateFor("bob").isUpForGrabs(chore));
    }

    @Test
    public void completionRequiresMembershipAndAnOpenChore() {
        assertFalse(stateFor("outsider").canComplete(chore));
        assertFalse(HouseholdState.of(HouseholdState.Status.LOADING, "bob").canComplete(chore));
        chore.setStatus(Chore.STATUS_DONE);
        assertFalse(stateFor("bob").canComplete(chore));
    }

    private HouseholdState stateFor(String uid) {
        return new HouseholdState(HouseholdState.Status.READY, uid, "house", "House", null, null,
                "alice", Arrays.asList(alice, bob), Collections.singletonList(chore),
                Collections.emptyList(), 0, Collections.emptyList(), Collections.emptyList(), false, false);
    }

    private static Roommate roommate(String uid) {
        Roommate roommate = new Roommate();
        roommate.setUserId(uid);
        return roommate;
    }
}
