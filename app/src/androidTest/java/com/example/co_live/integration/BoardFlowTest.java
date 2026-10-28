package com.example.co_live.integration;

import static com.example.co_live.testing.Emulators.await;
import static com.example.co_live.testing.Emulators.refused;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import com.example.co_live.data.AnnouncementRepository;
import com.example.co_live.testing.Emulators;
import com.example.co_live.testing.TestHouse;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreException.Code;
import com.google.firebase.firestore.Source;
import java.util.List;
import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;

/** House board (Announcements): anyone posts, the author edits, the author or admin pins and deletes. */
@RunWith(AndroidJUnit4.class)
public class BoardFlowTest {
    private TestHouse house;
    private AnnouncementRepository board;

    @BeforeClass
    public static void connect() throws Exception {
        Emulators.connect();
    }

    @Before
    public void setUp() throws Exception {
        house = TestHouse.withTwoRoommates();
        board = new AnnouncementRepository();
    }

    @After
    public void signOut() {
        Emulators.signOut();
    }

    @Test
    public void roommatesSeeEachOthersPostsAndOnlyTheAuthorEdits() throws Exception {
        Emulators.signInAs(house.roommate);
        String id = post("Plumber comes Friday at 10");

        Emulators.signInAs(house.admin);
        assertEquals("Plumber comes Friday at 10", house.read("announcements/" + id).getString("message"));
        assertEquals(Code.PERMISSION_DENIED, refused(board.edit(house.hid, id, "Plumber cancelled", false)));

        Emulators.signInAs(house.roommate);
        await(board.edit(house.hid, id, "Plumber comes Friday at 11", false));
        DocumentSnapshot edited = house.read("announcements/" + id);
        assertEquals("Plumber comes Friday at 11", edited.getString("message"));
        assertNotNull(edited.getTimestamp("editedAt"));
    }

    @Test
    public void theAdminCanPinAndRemoveAnyPostButRoommatesOnlyTheirOwn() throws Exception {
        String alexs = post("House meeting Sunday");
        Emulators.signInAs(house.roommate);
        String blairs = post("Selling my old desk");

        assertEquals(Code.PERMISSION_DENIED, refused(board.setPinned(house.hid, alexs, true)));
        assertEquals(Code.PERMISSION_DENIED, refused(board.delete(house.hid, alexs)));

        Emulators.signInAs(house.admin);
        await(board.setPinned(house.hid, blairs, true));
        assertEquals(Boolean.TRUE, house.read("announcements/" + blairs).getBoolean("pinned"));
        await(board.delete(house.hid, blairs));
        assertFalse(house.read("announcements/" + blairs).exists());
    }

    @Test
    public void emptyOrTooLongPostsAreRefused() throws Exception {
        assertEquals(Code.PERMISSION_DENIED, refused(board.post(house.hid, "", false)));
        StringBuilder essay = new StringBuilder();
        for (int i = 0; i < 501; i++) essay.append('a');
        assertEquals(Code.PERMISSION_DENIED, refused(board.post(house.hid, essay.toString(), false)));
    }

    @Test
    public void outsidersCannotReadOrPost() throws Exception {
        post("Wi-Fi password is on the fridge");
        Emulators.signUp("Nosy Neighbour");
        assertEquals(Code.PERMISSION_DENIED, refused(FirebaseFirestore.getInstance()
                .collection("households/" + house.hid + "/announcements").get(Source.SERVER)));
        assertEquals(Code.PERMISSION_DENIED, refused(board.post(house.hid, "Hello neighbours", false)));
    }

    private String post(String message) throws Exception {
        await(board.post(house.hid, message, false));
        List<DocumentSnapshot> posts = await(FirebaseFirestore.getInstance()
                .collection("households/" + house.hid + "/announcements")
                .whereEqualTo("message", message).get(Source.SERVER)).getDocuments();
        assertEquals(1, posts.size());
        return posts.get(0).getId();
    }
}
