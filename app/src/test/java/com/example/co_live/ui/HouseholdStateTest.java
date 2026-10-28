package com.example.co_live.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.example.co_live.model.Announcement;
import com.example.co_live.model.Chore;
import com.example.co_live.model.GroceryItem;
import com.example.co_live.model.Roommate;
import com.google.firebase.firestore.DocumentSnapshot;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import org.junit.Test;

/** Who may do what in a household, as every tab decides it. Bill math is covered by BillLedgerTest. */
public class HouseholdStateTest {
    private static final Roommate ALICE = roommate("alice", 5);
    private static final Roommate BOB = roommate("bob", 9);

    private static Roommate roommate(String uid, int points) {
        return new Roommate(uid, "H", uid, uid + "@example.com", Roommate.ROLE_MEMBER, new Date(0), points, 0);
    }

    private static Chore chore(String id, String assignee, String createdBy, String status) {
        Chore chore = new Chore(id, "H", assignee, id, "", new Date(), "weekly", 2, status);
        chore.setCreatedBy(createdBy);
        return chore;
    }

    private static GroceryItem item(String id, String status, String claimedBy) {
        GroceryItem item = new GroceryItem(id, "H", id, 1, true, "alice", status);
        item.setClaimedBy(claimedBy);
        return item;
    }

    /** Alice is the admin; Bob is a member. */
    private static HouseholdState state(String me, List<Chore> chores, List<Announcement> posts, List<GroceryItem> items) {
        return new HouseholdState(HouseholdState.Status.READY, me, "H", "Maple House", "1 Maple St", "K7QM3XPA", "alice",
                Arrays.asList(ALICE, BOB), chores, Collections.<DocumentSnapshot>emptyList(), 0, posts, items, false, false);
    }

    private static HouseholdState withChores(String me, Chore... chores) {
        return state(me, Arrays.asList(chores), Collections.<Announcement>emptyList(), Collections.<GroceryItem>emptyList());
    }

    // ---------- Roommates ----------

    @Test
    public void findsRoommatesAndTheAdmin() {
        HouseholdState state = withChores("bob");
        assertSame(BOB, state.me());
        assertSame(ALICE, state.roommate("alice"));
        assertNull(state.roommate("mallory"));
        assertNull(state.roommate(null));
        assertEquals(Arrays.asList("alice", "bob"), state.memberUids());
        assertFalse(state.amAdmin());
        assertTrue(withChores("alice").amAdmin());
        assertEquals(9, state.topPoints());
    }

    @Test
    public void emptyStatesAreSafe() {
        HouseholdState loading = HouseholdState.of(HouseholdState.Status.LOADING, "alice");
        assertFalse(loading.isReady());
        assertFalse(loading.amAdmin());
        assertNull(loading.me());
        assertEquals(0, loading.topPoints());
        assertEquals(0, loading.iOweCents());
        assertEquals(0, loading.owedToMeCents());
        assertTrue(loading.openChores().isEmpty());
        assertFalse(HouseholdState.of(HouseholdState.Status.NO_HOUSEHOLD, null).amAdmin());
    }

    @Test(expected = UnsupportedOperationException.class)
    public void listsCannotBeChangedFromOutside() {
        withChores("alice").roommates.add(roommate("mallory", 0));
    }

    @Test
    public void listsAreCopied() {
        List<Chore> chores = new ArrayList<>();
        HouseholdState state = state("alice", chores, Collections.<Announcement>emptyList(), Collections.<GroceryItem>emptyList());
        chores.add(chore("late", "bob", "bob", Chore.STATUS_PENDING));
        assertTrue(state.chores.isEmpty());
    }

    // ---------- Chores ----------

    @Test
    public void onlyTheAssigneeCompletesTheirChore() {
        Chore bobs = chore("c1", "bob", "alice", Chore.STATUS_PENDING);
        assertTrue(withChores("bob", bobs).canComplete(bobs));
        assertFalse(withChores("alice", bobs).canComplete(bobs));
        assertFalse(withChores("alice", bobs).isUpForGrabs(bobs));
    }

    @Test
    public void unassignedOrLeftChoresAreUpForGrabs() {
        Chore nobody = chore("c1", null, "alice", Chore.STATUS_UNASSIGNED);
        Chore leftBehind = chore("c2", "carol", "alice", Chore.STATUS_PENDING);
        HouseholdState state = withChores("bob", nobody, leftBehind);
        assertTrue(state.isUpForGrabs(nobody));
        assertTrue(state.isUpForGrabs(leftBehind));
        assertTrue(state.canComplete(nobody));
        assertTrue(state.canComplete(leftBehind));
    }

    @Test
    public void finishedChoresAreClosed() {
        Chore done = chore("c1", "bob", "alice", Chore.STATUS_DONE);
        HouseholdState state = withChores("bob", done);
        assertFalse(state.canComplete(done));
        assertFalse(state.isUpForGrabs(done));
    }

    @Test
    public void creatorOrAdminDeletesAChore() {
        Chore bobMade = chore("c1", "alice", "bob", Chore.STATUS_PENDING);
        Chore aliceMade = chore("c2", "bob", "alice", Chore.STATUS_PENDING);
        assertTrue(withChores("bob").canDelete(bobMade));
        assertFalse(withChores("bob").canDelete(aliceMade));
        assertTrue("admin", withChores("alice").canDelete(bobMade));
    }

    @Test
    public void splitsOpenAndDoneChores() {
        Chore open = chore("open", "bob", "alice", Chore.STATUS_PENDING);
        Chore mine = chore("mine", "alice", "alice", Chore.STATUS_PENDING);
        Chore old = chore("old", "bob", "alice", Chore.STATUS_DONE);
        old.setCompletedAt(new Date(100));
        Chore recent = chore("recent", "bob", "alice", Chore.STATUS_DONE);
        recent.setCompletedAt(new Date(200));
        HouseholdState state = withChores("alice", open, old, mine, recent);
        assertEquals(Arrays.asList(open, mine), state.openChores());
        assertEquals(Collections.singletonList(mine), state.openChoresFor("alice"));
        assertEquals(Collections.singletonList(open), state.openChoresFor("bob"));
        assertTrue(state.openChoresFor(null).isEmpty());
        assertEquals("most recently finished first", Arrays.asList(recent, old), state.doneChores());
    }

    // ---------- House board ----------

    @Test
    public void authorEditsAndAdminModerates() {
        Announcement bobsPost = new Announcement("p1", "H", "bob", "Party Friday", new Date(), false);
        List<Announcement> posts = Collections.singletonList(bobsPost);
        HouseholdState asBob = state("bob", Collections.<Chore>emptyList(), posts, Collections.<GroceryItem>emptyList());
        HouseholdState asAlice = state("alice", Collections.<Chore>emptyList(), posts, Collections.<GroceryItem>emptyList());
        assertTrue(asBob.canEdit(bobsPost));
        assertTrue(asBob.canModerate(bobsPost));
        assertFalse("the admin pins and deletes but never rewrites", asAlice.canEdit(bobsPost));
        assertTrue(asAlice.canModerate(bobsPost));
        assertSame(bobsPost, asAlice.announcement("p1"));
        assertNull(asAlice.announcement("missing"));
    }

    @Test
    public void membersWhoAreNotTheAuthorCannotModerate() {
        Announcement alicesPost = new Announcement("p1", "H", "alice", "Rent is due", new Date(), true);
        HouseholdState asBob = state("bob", Collections.<Chore>emptyList(), Collections.singletonList(alicesPost),
                Collections.<GroceryItem>emptyList());
        assertFalse(asBob.canEdit(alicesPost));
        assertFalse(asBob.canModerate(alicesPost));
    }

    // ---------- Groceries ----------

    @Test
    public void groceryListsByState() {
        GroceryItem needed = item("milk", GroceryItem.STATUS_NEEDED, null);
        GroceryItem mine = item("eggs", GroceryItem.STATUS_CLAIMED, "bob");
        GroceryItem alices = item("soap", GroceryItem.STATUS_CLAIMED, "alice");
        GroceryItem bought = item("foil", GroceryItem.STATUS_PURCHASED, null);
        HouseholdState state = state("bob", Collections.<Chore>emptyList(), Collections.<Announcement>emptyList(),
                Arrays.asList(needed, mine, alices, bought));
        assertEquals(Arrays.asList(needed, mine, alices), state.toBuy());
        assertEquals(Collections.singletonList(mine), state.myCart());
        assertEquals(Collections.singletonList(bought), state.bought());
        assertSame(mine, state.grocery("eggs"));
        assertNull(state.grocery("missing"));
    }

    @Test
    public void claimedByOther_onlyWhileTheyStillLiveHere() {
        GroceryItem alices = item("soap", GroceryItem.STATUS_CLAIMED, "alice");
        GroceryItem carols = item("foil", GroceryItem.STATUS_CLAIMED, "carol");
        GroceryItem mine = item("eggs", GroceryItem.STATUS_CLAIMED, "bob");
        GroceryItem open = item("milk", GroceryItem.STATUS_NEEDED, null);
        HouseholdState state = state("bob", Collections.<Chore>emptyList(), Collections.<Announcement>emptyList(),
                Arrays.asList(alices, carols, mine, open));
        assertTrue(state.claimedByOther(alices));
        assertFalse("carol left, so anyone may buy it", state.claimedByOther(carols));
        assertFalse(state.claimedByOther(mine));
        assertFalse(state.claimedByOther(open));
    }
}
