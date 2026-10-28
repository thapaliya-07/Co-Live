package com.example.co_live.integration;

import static com.example.co_live.testing.Emulators.await;
import static com.example.co_live.testing.Emulators.refused;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import com.example.co_live.data.HouseholdRepository;
import com.example.co_live.data.InviteCodes;
import com.example.co_live.testing.Emulators;
import com.example.co_live.testing.TestHouse;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreException.Code;
import com.google.firebase.firestore.Source;
import org.junit.After;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;

/** User and Household: create, invite, join, admin hand-over and leaving, against the emulators. */
@RunWith(AndroidJUnit4.class)
public class HouseholdFlowTest {
    @BeforeClass
    public static void connect() throws Exception {
        Emulators.connect();
    }

    @After
    public void signOut() {
        Emulators.signOut();
    }

    @Test
    public void creatingAHouseholdMakesTheCreatorItsAdminWithALiveInvite() throws Exception {
        Emulators.Account alex = Emulators.signUp("Alex Admin");
        await(new HouseholdRepository().create("  Maple House ", " 1 Maple St "));

        String hid = TestHouse.householdIdOf(alex);
        DocumentSnapshot house = Emulators.read("households/" + hid);
        assertEquals("Maple House", house.getString("name"));
        assertEquals("1 Maple St", house.getString("address"));
        assertEquals(alex.uid, house.getString("adminUid"));
        String code = house.getString("inviteCode");
        assertTrue("invite code " + code, InviteCodes.isValid(code));
        assertEquals(InviteCodes.LENGTH, code.length());

        DocumentSnapshot invite = Emulators.read("householdInvites/" + code);
        assertEquals(hid, invite.getString("householdId"));
        assertEquals(Boolean.TRUE, invite.getBoolean("active"));

        DocumentSnapshot me = Emulators.read("households/" + hid + "/members/" + alex.uid);
        assertEquals("Alex Admin", me.getString("displayName"));
        assertEquals(0L, (long) me.getLong("chorePoints"));
        assertEquals(TestHouse.membershipIdOf(alex), me.getString("membershipId"));
    }

    @Test
    public void aRoommateJoinsWithTheCodeTypedAnyWay() throws Exception {
        TestHouse house = TestHouse.withTwoRoommates();
        Emulators.Account casey = Emulators.signUp("Casey Newcomer");
        // Lower case with the dash the app shows ("ABCD-EFGH") still works.
        String typed = InviteCodes.format(house.inviteCode).toLowerCase();
        await(new HouseholdRepository().join(typed));

        assertEquals(house.hid, TestHouse.householdIdOf(casey));
        assertTrue(house.read("members/" + casey.uid).exists());
        assertEquals("Maple House", house.read("").getString("name"));
    }

    @Test
    public void wrongOrMadeUpCodesAreTurnedAway() throws Exception {
        TestHouse.withTwoRoommates();
        Emulators.Account casey = Emulators.signUp("Casey Newcomer");
        HouseholdRepository households = new HouseholdRepository();

        assertEquals(Code.INVALID_ARGUMENT, refused(households.join("abc")));
        assertEquals(Code.NOT_FOUND, refused(households.join("ZZZZZZZZ")));
        assertNull(TestHouse.householdIdOf(casey));
    }

    @Test
    public void someoneAlreadyInAHouseholdCannotJoinAnother() throws Exception {
        TestHouse first = TestHouse.withTwoRoommates();
        Emulators.Account other = Emulators.signUp("Other Admin");
        await(new HouseholdRepository().create("Oak House", "2 Oak St"));
        String otherCode = Emulators.read("households/" + TestHouse.householdIdOf(other)).getString("inviteCode");

        Emulators.signInAs(first.roommate);
        assertEquals(Code.ALREADY_EXISTS, refused(new HouseholdRepository().join(otherCode)));
        assertEquals(first.hid, TestHouse.householdIdOf(first.roommate));
    }

    @Test
    public void outsidersCannotSeeAHousehold() throws Exception {
        TestHouse house = TestHouse.withTwoRoommates();
        Emulators.signUp("Nosy Neighbour");

        assertEquals(Code.PERMISSION_DENIED, refused(
                FirebaseFirestore.getInstance()
                        .document("households/" + house.hid).get(Source.SERVER)));
        assertEquals(Code.PERMISSION_DENIED, refused(
                FirebaseFirestore.getInstance()
                        .collection("households/" + house.hid + "/members").get(Source.SERVER)));
    }

    @Test
    public void newInviteCodeSwitchesTheOldOneOff() throws Exception {
        TestHouse house = TestHouse.withTwoRoommates();
        HouseholdRepository households = new HouseholdRepository();
        await(households.rotateInvite(house.hid, TestHouse.membershipIdOf(house.admin)));

        String newCode = house.read("").getString("inviteCode");
        assertNotEquals(house.inviteCode, newCode);
        assertEquals(Boolean.FALSE, Emulators.read("householdInvites/" + house.inviteCode).getBoolean("active"));

        Emulators.Account casey = Emulators.signUp("Casey Newcomer");
        assertEquals(Code.NOT_FOUND, refused(households.join(house.inviteCode)));
        await(households.join(newCode));
        assertEquals(house.hid, TestHouse.householdIdOf(casey));
    }

    @Test
    public void onlyTheAdminCanChangeTheInviteCode() throws Exception {
        TestHouse house = TestHouse.withTwoRoommates();
        Emulators.signInAs(house.roommate);
        assertEquals(Code.PERMISSION_DENIED, refused(new HouseholdRepository()
                .rotateInvite(house.hid, TestHouse.membershipIdOf(house.roommate))));
    }

    @Test
    public void theAdminHandsOverBeforeLeaving() throws Exception {
        TestHouse house = TestHouse.withTwoRoommates();
        HouseholdRepository households = new HouseholdRepository();
        String alexMembership = TestHouse.membershipIdOf(house.admin);

        assertEquals(Code.FAILED_PRECONDITION, refused(households.leave(house.hid, alexMembership)));

        await(households.transferAdmin(house.hid, alexMembership, house.roommate.uid));
        assertEquals(house.roommate.uid, house.read("").getString("adminUid"));

        await(households.leave(house.hid, alexMembership));
        assertNull(TestHouse.householdIdOf(house.admin));
        assertEquals(Code.PERMISSION_DENIED, refused(
                FirebaseFirestore.getInstance()
                        .document("households/" + house.hid).get(Source.SERVER)));

        Emulators.signInAs(house.roommate);
        assertFalse(house.read("members/" + house.admin.uid).exists());
    }

    @Test
    public void aRoommateWhoLeftCanStartANewHousehold() throws Exception {
        TestHouse house = TestHouse.withTwoRoommates();
        Emulators.signInAs(house.roommate);
        HouseholdRepository households = new HouseholdRepository();
        await(households.leave(house.hid, TestHouse.membershipIdOf(house.roommate)));

        await(households.create("Birch House", "3 Birch St"));
        String newHid = TestHouse.householdIdOf(house.roommate);
        assertNotEquals(house.hid, newHid);
        assertEquals(house.roommate.uid, Emulators.read("households/" + newHid).getString("adminUid"));
    }

    @Test
    public void signedOutRequestsAskToSignInAgain() throws Exception {
        Emulators.signOut();
        assertEquals(Code.UNAUTHENTICATED, refused(new HouseholdRepository().create("Maple House", "1 Maple St")));
        assertEquals(Code.UNAUTHENTICATED, refused(new HouseholdRepository().join("K7QM3XPA")));
    }
}
