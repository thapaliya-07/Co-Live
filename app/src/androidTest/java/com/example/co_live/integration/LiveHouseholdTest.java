package com.example.co_live.integration;

import static com.example.co_live.testing.Emulators.await;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Instrumentation;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.co_live.chore.ChoreScheduler;
import com.example.co_live.data.AnnouncementRepository;
import com.example.co_live.data.BillRepository;
import com.example.co_live.data.ChoreRepository;
import com.example.co_live.data.GroceryRepository;
import com.example.co_live.testing.Emulators;
import com.example.co_live.testing.TestHouse;
import com.example.co_live.testing.Wait;
import com.example.co_live.ui.HouseholdState;
import com.example.co_live.ui.SessionViewModel;
import java.util.Arrays;
import java.util.Date;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * The live view behind every tab (SessionViewModel). Each of its nine listeners must pass the
 * security rules, otherwise a tab silently shows empty; these tests catch that before users do.
 */
@RunWith(AndroidJUnit4.class)
public class LiveHouseholdTest {
    private final Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
    private SessionViewModel session;

    @BeforeClass
    public static void connect() throws Exception {
        Emulators.connect();
    }

    @Before
    public void setUp() {
        instrumentation.runOnMainSync(() -> session = new SessionViewModel());
    }

    @After
    public void tearDown() {
        instrumentation.runOnMainSync(() -> session.stop());
        Emulators.signOut();
    }

    @Test
    public void someoneWithoutAHouseholdIsAskedToSetOneUp() throws Exception {
        Emulators.signUp("Solo Starter");
        start();
        Wait.until(() -> assertEquals(HouseholdState.Status.NO_HOUSEHOLD, state().status));
    }

    @Test
    public void everyTabGetsItsDataForARoommate() throws Exception {
        TestHouse house = TestHouse.withTwoRoommates();
        String milk = fillHouse(house);

        Emulators.signInAs(house.roommate);
        start();
        Wait.until(() -> assertTrue(state().isReady()));
        HouseholdState state = state();
        assertFalse("a feed was refused by the rules", state.partial);
        assertEquals("Maple House", state.name);
        assertFalse(state.amAdmin());
        assertEquals(2, state.roommates.size());
        assertEquals("Blair Roommate", state.me().getDisplayName());
        assertEquals(1, state.openChores().size());
        assertEquals(1, state.toBuy().size());
        assertEquals(1, state.bought().size());
        assertEquals(milk, state.bought().get(0).getItemId());
        assertEquals(1, state.bills.size());
        assertEquals(300L, state.iOweCents());
        assertEquals(1, state.announcements.size());
    }

    @Test
    public void theBuyerSeesWhatIsOwedAndPaymentsToConfirm() throws Exception {
        TestHouse house = TestHouse.withTwoRoommates();
        fillHouse(house);
        Emulators.signInAs(house.roommate);
        String billId = house.onlyBillId();
        await(new BillRepository().makePayment(house.hid, billId, 300));

        Emulators.signInAs(house.admin);
        start();
        Wait.until(() -> assertTrue(state().isReady()));
        HouseholdState state = state();
        assertFalse(state.partial);
        assertTrue(state.amAdmin());
        assertEquals(1, state.paymentsToConfirm);
        assertEquals(300L, state.owedToMeCents());
    }

    @Test
    public void changesShowUpWithoutRefreshing() throws Exception {
        TestHouse house = TestHouse.withTwoRoommates();
        start();
        Wait.until(() -> assertTrue(state().isReady()));
        assertEquals(0, state().openChores().size());

        await(new ChoreRepository().add(house.hid, "Water plants", "", new Date(), ChoreScheduler.ONCE, 1,
                house.memberUids()));
        Wait.until(() -> assertEquals(1, state().openChores().size()));

        await(new AnnouncementRepository().post(house.hid, "Pizza night!", true));
        Wait.until(() -> assertEquals(1, state().announcements.size()));
    }

    /** One open chore, one item still to buy, one bought shared item (a 6.00 bill), one post. Returns the bought item. */
    private static String fillHouse(TestHouse house) throws Exception {
        Emulators.signInAs(house.admin);
        await(new ChoreRepository().add(house.hid, "Take out trash", "", new Date(), ChoreScheduler.WEEKLY, 3,
                house.memberUids()));
        GroceryRepository groceries = new GroceryRepository();
        await(groceries.add(house.hid, "Coffee", 1, true));
        await(groceries.add(house.hid, "Milk", 1, true));
        String milk = house.itemId("Milk");
        await(groceries.purchase(house.hid, Arrays.asList(new GroceryRepository.Purchase(milk, 600)),
                house.billMembers(), "Milk", new Date()));
        await(new AnnouncementRepository().post(house.hid, "Welcome home!", false));
        return milk;
    }

    private void start() {
        instrumentation.runOnMainSync(() -> session.start());
    }

    private HouseholdState state() {
        AtomicReference<HouseholdState> current = new AtomicReference<>();
        instrumentation.runOnMainSync(() -> current.set(session.current()));
        return current.get();
    }
}
