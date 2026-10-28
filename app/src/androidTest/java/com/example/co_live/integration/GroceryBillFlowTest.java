package com.example.co_live.integration;

import static com.example.co_live.testing.Emulators.await;
import static com.example.co_live.testing.Emulators.refused;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import com.example.co_live.data.BillLedger;
import com.example.co_live.data.BillRepository;
import com.example.co_live.data.BillSplitter;
import com.example.co_live.data.GroceryRepository;
import com.example.co_live.model.GroceryItem;
import com.example.co_live.testing.Emulators;
import com.example.co_live.testing.TestHouse;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreException.Code;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.QuerySnapshot;
import com.google.firebase.firestore.Source;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Map;
import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * Groceries into Bills into Payments: a shopping trip becomes a Common goods bill, a roommate pays
 * their share, and the buyer confirms it until the bill is settled.
 */
@RunWith(AndroidJUnit4.class)
public class GroceryBillFlowTest {
    private TestHouse house;
    private GroceryRepository groceries;
    private BillRepository bills;

    @BeforeClass
    public static void connect() throws Exception {
        Emulators.connect();
    }

    @Before
    public void setUp() throws Exception {
        house = TestHouse.withTwoRoommates();
        groceries = new GroceryRepository();
        bills = new BillRepository();
    }

    @After
    public void signOut() {
        Emulators.signOut();
    }

    @Test
    public void aShoppingTripBecomesOneCommonGoodsBillThatGetsSettled() throws Exception {
        String milk = addItem("Milk", 2, true);
        String bread = addItem("Bread", 1, true);
        String shampoo = addItem("Shampoo", 1, false);

        await(groceries.purchase(house.hid, Arrays.asList(
                new GroceryRepository.Purchase(milk, 400),
                new GroceryRepository.Purchase(bread, 300),
                new GroceryRepository.Purchase(shampoo, 900)),
                house.billMembers(), GroceryRepository.billTitle(Arrays.asList("Milk", "Bread")), new Date()));

        // Only the shared items are on the bill, split equally; Alex paid, so Blair owes half.
        String billId = house.read("groceries/" + milk).getString("billId");
        assertNotNull(billId);
        assertEquals(billId, house.read("groceries/" + bread).getString("billId"));
        assertNull(house.read("groceries/" + shampoo).getString("billId"));
        assertEquals(GroceryItem.STATUS_PURCHASED, house.read("groceries/" + shampoo).getString("status"));
        assertEquals(900L, (long) house.read("groceries/" + shampoo).getLong("priceCents"));

        DocumentSnapshot bill = house.read("bills/" + billId);
        assertEquals("Milk & Bread", bill.getString("title"));
        assertEquals(BillRepository.COMMON_GOODS, bill.getString("category"));
        assertEquals(700L, (long) bill.getLong("totalCents"));
        assertEquals(house.admin.uid, bill.getString("paidBy"));
        assertEquals(BillRepository.OPEN, bill.getString("status"));
        assertEquals(350L, BillRepository.remaining(BillRepository.share(bill, house.roommate.uid)));
        assertEquals(0L, BillRepository.remaining(BillRepository.share(bill, house.admin.uid)));

        // Blair pays their share; it waits for Alex to confirm.
        Emulators.signInAs(house.roommate);
        await(bills.makePayment(house.hid, billId, 350));
        String paymentId = onlyPaymentFor(billId).getId();
        assertEquals(BillRepository.PENDING, onlyPaymentFor(billId).getString("status"));
        assertEquals(Code.INVALID_ARGUMENT, refused(bills.makePayment(house.hid, billId, 1)));
        assertEquals(Code.PERMISSION_DENIED, refused(bills.confirmPayment(house.hid, paymentId)));

        Emulators.signInAs(house.admin);
        await(bills.confirmPayment(house.hid, paymentId));
        bill = house.read("bills/" + billId);
        assertEquals(BillRepository.SETTLED, bill.getString("status"));
        assertEquals(700L, (long) bill.getLong("amountPaidCents"));
        assertEquals(BillRepository.CONFIRMED, house.read("payments/" + paymentId).getString("status"));

        Emulators.signInAs(house.roommate);
        assertEquals(Code.FAILED_PRECONDITION, refused(bills.makePayment(house.hid, billId, 100)));
    }

    @Test
    public void personalItemsAloneMakeNoBill() throws Exception {
        String socks = addItem("Socks", 1, false);
        await(groceries.purchase(house.hid, Arrays.asList(new GroceryRepository.Purchase(socks, 1200)),
                house.billMembers(), "Socks", new Date()));

        assertNull(house.read("groceries/" + socks).getString("billId"));
        assertEquals(0, allBills().size());
    }

    @Test
    public void anItemSomeoneIsGettingCannotBeBoughtTwice() throws Exception {
        String eggs = addItem("Eggs", 12, true);
        Emulators.signInAs(house.roommate);
        await(groceries.claim(house.hid, eggs));
        assertEquals(house.roommate.uid, house.read("groceries/" + eggs).getString("claimedBy"));

        Emulators.signInAs(house.admin);
        assertEquals(Code.FAILED_PRECONDITION, refused(groceries.claim(house.hid, eggs)));
        assertEquals(Code.FAILED_PRECONDITION, refused(groceries.purchase(house.hid,
                Arrays.asList(new GroceryRepository.Purchase(eggs, 500)), house.billMembers(), "Eggs", new Date())));

        // Blair changes their mind; now Alex can buy them.
        Emulators.signInAs(house.roommate);
        await(groceries.unclaim(house.hid, eggs));
        Emulators.signInAs(house.admin);
        await(groceries.purchase(house.hid, Arrays.asList(new GroceryRepository.Purchase(eggs, 500)),
                house.billMembers(), "Eggs", new Date()));
        assertEquals(GroceryItem.STATUS_PURCHASED, house.read("groceries/" + eggs).getString("status"));
        assertEquals(1, allBills().size());
    }

    @Test
    public void boughtItemsAreHistoryAndCannotBeEditedOrRemoved() throws Exception {
        String rice = addItem("Rice", 1, true);
        await(groceries.edit(house.hid, rice, "Brown rice", 2, true));
        assertEquals("Brown rice", house.read("groceries/" + rice).getString("name"));
        await(groceries.purchase(house.hid, Arrays.asList(new GroceryRepository.Purchase(rice, 600)),
                house.billMembers(), "Brown rice", new Date()));

        assertEquals(Code.FAILED_PRECONDITION, refused(groceries.edit(house.hid, rice, "Rice", 1, true)));
        assertEquals(Code.FAILED_PRECONDITION, refused(groceries.remove(house.hid, rice)));
    }

    @Test
    public void aBillAddedByHandSplitsAndARejectedPaymentCanBeSentAgain() throws Exception {
        long[] shares = BillSplitter.split(BillSplitter.SplitType.EQUAL, 10001, 2, null);
        await(bills.addBill(house.hid, "Internet", "Utilities", 10001, new Date(),
                BillSplitter.SplitType.EQUAL, house.billMembers(), shares));
        DocumentSnapshot bill = allBills().get(0);
        Map<String, Object> blair = BillRepository.share(bill, house.roommate.uid);
        long owed = BillRepository.remaining(blair);
        assertEquals(10001L, BillRepository.cents(BillRepository.share(bill, house.admin.uid), "amountCents") + owed);

        Emulators.signInAs(house.roommate);
        assertEquals(Code.PERMISSION_DENIED, refused(bills.editBill(house.hid, bill.getId(), "Free internet",
                "Utilities", new Date())));
        await(bills.makePayment(house.hid, bill.getId(), owed));
        String paymentId = onlyPaymentFor(bill.getId()).getId();
        assertEquals(0L, BillLedger.payable(BillRepository.share(house.read("bills/" + bill.getId()),
                house.roommate.uid)));

        Emulators.signInAs(house.admin);
        await(bills.rejectPayment(house.hid, paymentId));
        assertEquals(BillRepository.REJECTED, house.read("payments/" + paymentId).getString("status"));
        // The money is owed again, so Blair can send it again.
        assertEquals(owed, BillLedger.payable(BillRepository.share(house.read("bills/" + bill.getId()),
                house.roommate.uid)));
        assertEquals(Code.FAILED_PRECONDITION, refused(bills.confirmPayment(house.hid, paymentId)));
        await(bills.editBill(house.hid, bill.getId(), "Fibre internet", "Utilities", new Date()));

        Emulators.signInAs(house.roommate);
        await(bills.makePayment(house.hid, bill.getId(), owed));
        assertEquals(BillRepository.OPEN, house.read("bills/" + bill.getId()).getString("status"));
        assertEquals("Fibre internet", house.read("bills/" + bill.getId()).getString("title"));
    }

    @Test
    public void outsidersSeeNoneOfTheMoney() throws Exception {
        String tea = addItem("Tea", 1, true);
        await(groceries.purchase(house.hid, Arrays.asList(new GroceryRepository.Purchase(tea, 450)),
                house.billMembers(), "Tea", new Date()));
        Emulators.signUp("Nosy Neighbour");

        assertEquals(Code.PERMISSION_DENIED, refused(FirebaseFirestore.getInstance()
                .collection("households/" + house.hid + "/bills").get(Source.SERVER)));
        assertEquals(Code.PERMISSION_DENIED, refused(FirebaseFirestore.getInstance()
                .collection("households/" + house.hid + "/groceries").get(Source.SERVER)));
    }

    private String addItem(String name, int quantity, boolean shared) throws Exception {
        await(groceries.add(house.hid, name, quantity, shared));
        QuerySnapshot items = await(FirebaseFirestore.getInstance()
                .collection("households/" + house.hid + "/groceries")
                .whereEqualTo("name", name).get(Source.SERVER));
        assertEquals(1, items.size());
        DocumentSnapshot item = items.getDocuments().get(0);
        assertEquals(GroceryItem.STATUS_NEEDED, item.getString("status"));
        return item.getId();
    }

    private List<DocumentSnapshot> allBills() throws Exception {
        return await(FirebaseFirestore.getInstance().collection("households/" + house.hid + "/bills")
                .orderBy("createdAt", Query.Direction.DESCENDING).get(Source.SERVER)).getDocuments();
    }

    private DocumentSnapshot onlyPaymentFor(String billId) throws Exception {
        List<DocumentSnapshot> payments = await(FirebaseFirestore.getInstance()
                .collection("households/" + house.hid + "/payments")
                .whereEqualTo("billId", billId).whereEqualTo("status", BillRepository.PENDING)
                .get(Source.SERVER)).getDocuments();
        assertEquals(1, payments.size());
        return payments.get(0);
    }
}
