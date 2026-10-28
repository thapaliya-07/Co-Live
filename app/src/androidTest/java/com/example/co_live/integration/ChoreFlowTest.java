package com.example.co_live.integration;

import static com.example.co_live.testing.Emulators.await;
import static com.example.co_live.testing.Emulators.refused;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import com.example.co_live.chore.ChoreScheduler;
import com.example.co_live.data.ChoreRepository;
import com.example.co_live.data.HouseholdRepository;
import com.example.co_live.model.Chore;
import com.example.co_live.testing.Emulators;
import com.example.co_live.testing.TestHouse;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreException.Code;
import com.google.firebase.firestore.QuerySnapshot;
import com.google.firebase.firestore.Source;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;

/** Roommate and Chore: fair assignment, completing for points, rotation, claiming and moving out. */
@RunWith(AndroidJUnit4.class)
public class ChoreFlowTest {
    private TestHouse house;
    private ChoreRepository chores;

    @BeforeClass
    public static void connect() throws Exception {
        Emulators.connect();
    }

    @Before
    public void setUp() throws Exception {
        house = TestHouse.withTwoRoommates();
        chores = new ChoreRepository();
    }

    @After
    public void signOut() {
        Emulators.signOut();
    }

    @Test
    public void aNewChoreGoesToTheRoommateWithFewestPoints() throws Exception {
        // Both start on 0 points, so the tie goes to whoever joined first: Alex.
        DocumentSnapshot first = add("Take out trash", ChoreScheduler.ONCE, 3);
        assertEquals(house.admin.uid, first.getString("assignedTo"));
        assertEquals(Chore.STATUS_PENDING, first.getString("status"));
        assertEquals(house.admin.uid, first.getString("createdBy"));

        await(chores.complete(house.hid, first.getId(), house.memberUids()));
        // Alex now has 3 points, so the next chore is Blair's.
        DocumentSnapshot second = add("Vacuum", ChoreScheduler.ONCE, 2);
        assertEquals(house.roommate.uid, second.getString("assignedTo"));
    }

    @Test
    public void completingAChoreCreditsItsPointsOnce() throws Exception {
        DocumentSnapshot chore = add("Dishes", ChoreScheduler.ONCE, 4);
        await(chores.complete(house.hid, chore.getId(), house.memberUids()));

        DocumentSnapshot done = house.read("chores/" + chore.getId());
        assertEquals(Chore.STATUS_DONE, done.getString("status"));
        assertEquals(house.admin.uid, done.getString("completedBy"));
        assertEquals(4L, points(house.admin.uid));

        assertEquals(Code.FAILED_PRECONDITION, refused(chores.complete(house.hid, chore.getId(), house.memberUids())));
        assertEquals(4L, points(house.admin.uid));
        // A one-off chore does not come back.
        assertEquals(1, allChores().size());
    }

    @Test
    public void aWeeklyChoreComesBackForTheOtherRoommate() throws Exception {
        DocumentSnapshot chore = add("Clean bathroom", ChoreScheduler.WEEKLY, 5);
        await(chores.complete(house.hid, chore.getId(), house.memberUids()));

        List<DocumentSnapshot> open = openChores();
        assertEquals(1, open.size());
        DocumentSnapshot next = open.get(0);
        assertEquals("Clean bathroom", next.getString("title"));
        assertEquals(ChoreScheduler.WEEKLY, next.getString("frequency"));
        assertEquals(house.roommate.uid, next.getString("assignedTo"));
        assertTrue("next due date is in the future",
                next.getTimestamp("dueDate").toDate().after(chore.getTimestamp("dueDate").toDate()));
    }

    @Test
    public void nobodyCanFinishARoommatesChoreForThePoints() throws Exception {
        DocumentSnapshot alexs = add("Mop floor", ChoreScheduler.ONCE, 3);
        Emulators.signInAs(house.roommate);

        assertEquals(Code.PERMISSION_DENIED, refused(chores.complete(house.hid, alexs.getId(), house.memberUids())));
        assertEquals(Code.FAILED_PRECONDITION, refused(chores.claim(house.hid, alexs.getId())));
        assertEquals(0L, points(house.roommate.uid));
    }

    @Test
    public void anUnassignedChoreCanBeClaimedAndFinished() throws Exception {
        // No roommates passed in, so nobody is picked: it is up for grabs.
        await(chores.add(house.hid, "Water plants", "", new Date(), ChoreScheduler.ONCE, 1,
                Collections.<String>emptyList()));
        DocumentSnapshot chore = openChores().get(0);
        assertNull(chore.getString("assignedTo"));
        assertEquals(Chore.STATUS_UNASSIGNED, chore.getString("status"));

        Emulators.signInAs(house.roommate);
        await(chores.claim(house.hid, chore.getId()));
        assertEquals(house.roommate.uid, house.read("chores/" + chore.getId()).getString("assignedTo"));
        await(chores.complete(house.hid, chore.getId(), house.memberUids()));
        assertEquals(1L, points(house.roommate.uid));
    }

    @Test
    public void onlyTheCreatorOrAdminDeletesAChore() throws Exception {
        DocumentSnapshot alexs = add("Defrost freezer", ChoreScheduler.ONCE, 2);
        Emulators.signInAs(house.roommate);
        assertEquals(Code.PERMISSION_DENIED, refused(chores.delete(house.hid, alexs.getId())));

        Emulators.signInAs(house.admin);
        await(chores.delete(house.hid, alexs.getId()));
        assertFalse(house.read("chores/" + alexs.getId()).exists());
    }

    @Test
    public void aLeavingRoommatesChoresAreHandedOver() throws Exception {
        // Give Alex points so both new chores go to Blair.
        await(chores.complete(house.hid, add("Warm-up", ChoreScheduler.ONCE, 10).getId(), house.memberUids()));
        String a = add("Recycling", ChoreScheduler.WEEKLY, 2).getId();
        String b = add("Laundry", ChoreScheduler.ONCE, 3).getId();
        assertEquals(house.roommate.uid, house.read("chores/" + a).getString("assignedTo"));
        assertEquals(house.roommate.uid, house.read("chores/" + b).getString("assignedTo"));

        // What the Leave button does: hand the chores over, then leave.
        Emulators.signInAs(house.roommate);
        await(chores.releaseChoresOf(house.hid, house.roommate.uid, Collections.singletonList(house.admin.uid)));
        await(new HouseholdRepository().leave(house.hid, TestHouse.membershipIdOf(house.roommate)));

        Emulators.signInAs(house.admin);
        assertEquals(house.admin.uid, house.read("chores/" + a).getString("assignedTo"));
        assertEquals(house.admin.uid, house.read("chores/" + b).getString("assignedTo"));
        assertFalse(house.read("members/" + house.roommate.uid).exists());
    }

    @Test
    public void aChoreLeftBehindIsUpForGrabs() throws Exception {
        await(chores.complete(house.hid, add("Warm-up", ChoreScheduler.ONCE, 10).getId(), house.memberUids()));
        String blairs = add("Sweep porch", ChoreScheduler.ONCE, 2).getId();

        // Blair leaves without handing over (say the hand-over failed on a bad connection).
        Emulators.signInAs(house.roommate);
        await(new HouseholdRepository().leave(house.hid, TestHouse.membershipIdOf(house.roommate)));

        Emulators.signInAs(house.admin);
        await(chores.complete(house.hid, blairs, Collections.singletonList(house.admin.uid)));
        assertEquals(12L, points(house.admin.uid));
    }

    private DocumentSnapshot add(String title, String frequency, int points) throws Exception {
        await(chores.add(house.hid, title, "", new Date(), frequency, points, house.memberUids()));
        for (DocumentSnapshot chore : allChores()) {
            if (title.equals(chore.getString("title")) && !Chore.STATUS_DONE.equals(chore.getString("status"))) {
                return chore;
            }
        }
        throw new AssertionError("Chore " + title + " was not saved");
    }

    private long points(String uid) throws Exception {
        Long points = house.read("members/" + uid).getLong("chorePoints");
        return points == null ? 0 : points;
    }

    private List<DocumentSnapshot> allChores() throws Exception {
        QuerySnapshot snapshot = await(FirebaseFirestore.getInstance()
                .collection("households/" + house.hid + "/chores").get(Source.SERVER));
        return snapshot.getDocuments();
    }

    private List<DocumentSnapshot> openChores() throws Exception {
        QuerySnapshot snapshot = await(FirebaseFirestore.getInstance()
                .collection("households/" + house.hid + "/chores")
                .whereEqualTo("status", Chore.STATUS_PENDING).get(Source.SERVER));
        List<DocumentSnapshot> open = new ArrayList<>(snapshot.getDocuments());
        QuerySnapshot unassigned = await(FirebaseFirestore.getInstance()
                .collection("households/" + house.hid + "/chores")
                .whereEqualTo("status", Chore.STATUS_UNASSIGNED).get(Source.SERVER));
        open.addAll(unassigned.getDocuments());
        return open;
    }
}
