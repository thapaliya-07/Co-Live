package com.example.co_live.testing;

import static com.example.co_live.testing.Emulators.await;

import com.example.co_live.data.BillRepository;
import com.example.co_live.data.HouseholdRepository;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Source;
import java.util.Arrays;
import java.util.List;

/**
 * A real household made through the app's own HouseholdRepository: Alex creates "Maple House"
 * and is the admin, Blair joins with the invite code. Ends signed in as Alex.
 */
public final class TestHouse {
    public final Emulators.Account admin;
    public final Emulators.Account roommate;
    public final String hid;
    public final String inviteCode;

    private TestHouse(Emulators.Account admin, Emulators.Account roommate, String hid, String inviteCode) {
        this.admin = admin;
        this.roommate = roommate;
        this.hid = hid;
        this.inviteCode = inviteCode;
    }

    public static TestHouse withTwoRoommates() throws Exception {
        Emulators.Account admin = Emulators.signUp("Alex Admin");
        await(new HouseholdRepository().create("Maple House", "1 Maple St"));
        String hid = householdIdOf(admin);
        String code = Emulators.read("households/" + hid).getString("inviteCode");

        Emulators.Account roommate = Emulators.signUp("Blair Roommate");
        await(new HouseholdRepository().join(code));

        Emulators.signInAs(admin);
        return new TestHouse(admin, roommate, hid, code);
    }

    /** The household the signed-in account's profile points at, or null. */
    public static String householdIdOf(Emulators.Account account) throws Exception {
        Emulators.signInAs(account);
        return Emulators.read("users/" + account.uid).getString("householdId");
    }

    /** The membership id the app passes to leave, rotate and transfer (from the signed-in user's profile). */
    public static String membershipIdOf(Emulators.Account account) throws Exception {
        Emulators.signInAs(account);
        return Emulators.read("users/" + account.uid).getString("membershipId");
    }

    /** Admin first, the order the members list is read in (by join date). */
    public List<String> memberUids() {
        return Arrays.asList(admin.uid, roommate.uid);
    }

    public List<BillRepository.Member> billMembers() {
        return Arrays.asList(new BillRepository.Member(admin.uid, admin.email),
                new BillRepository.Member(roommate.uid, roommate.email));
    }

    /** The id of the grocery item with this name. */
    public String itemId(String name) throws Exception {
        List<DocumentSnapshot> items = await(FirebaseFirestore.getInstance()
                .collection("households/" + hid + "/groceries").whereEqualTo("name", name)
                .get(Source.SERVER)).getDocuments();
        if (items.size() != 1) throw new AssertionError(items.size() + " grocery items named " + name);
        return items.get(0).getId();
    }

    /** The id of the household's only bill. */
    public String onlyBillId() throws Exception {
        List<DocumentSnapshot> bills = await(FirebaseFirestore.getInstance()
                .collection("households/" + hid + "/bills").get(Source.SERVER)).getDocuments();
        if (bills.size() != 1) throw new AssertionError(bills.size() + " bills, expected one");
        return bills.get(0).getId();
    }

    public DocumentSnapshot read(String subPath) throws Exception {
        return Emulators.read("households/" + hid + (subPath.isEmpty() ? "" : "/" + subPath));
    }
}
