package com.example.co_live.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Calendar;
import java.util.Date;
import org.junit.Test;

/** The small rules the UML classes carry: names, roles, states. */
public class ModelTest {
    private static Roommate named(String displayName, String email) {
        return new Roommate("u1", "H", displayName, email, Roommate.ROLE_MEMBER, new Date(), 0, 0);
    }

    private static Date daysFromNow(int days) {
        Calendar c = Calendar.getInstance();
        c.add(Calendar.DAY_OF_YEAR, days);
        return c.getTime();
    }

    // ---------- Roommate ----------

    @Test
    public void roommateLabel_prefersTheirName() {
        assertEquals("Alex Kim", named("  Alex Kim ", "alex@example.com").getLabel());
        assertEquals("alex", named("  ", "alex@example.com").getLabel());
        assertEquals("alex", named(null, "alex@example.com").getLabel());
        assertEquals("no-at-sign", named(null, "no-at-sign").getLabel());
        assertEquals("Roommate", named(null, null).getLabel());
        assertEquals("Roommate", named(null, "").getLabel());
    }

    @Test
    public void roommateFirstNameAndInitial() {
        Roommate alex = named("alex kim", "alex@example.com");
        assertEquals("alex", alex.getFirstName());
        assertEquals("A", alex.getInitial());
        assertEquals("Sam", named("Sam", null).getFirstName());
        assertEquals("R", named(null, null).getInitial());
    }

    @Test
    public void roommateRoles() {
        Roommate admin = named("A", null);
        admin.setRole(Roommate.ROLE_ADMIN);
        assertTrue(admin.isAdmin());
        assertFalse(named("B", null).isAdmin());
    }

    // ---------- Chore ----------

    @Test
    public void choreState() {
        Chore chore = new Chore("c1", "H", "u1", "Dishes", "", daysFromNow(-1), "weekly", 2, Chore.STATUS_PENDING);
        assertFalse(chore.isDone());
        assertTrue(chore.isRecurring());
        assertTrue(chore.isOverdue(new Date()));
        chore.setStatus(Chore.STATUS_DONE);
        assertTrue(chore.isDone());
        assertFalse("finished chores are never overdue", chore.isOverdue(new Date()));
    }

    @Test
    public void choreDueTodayOrUndatedIsNotOverdue() {
        Chore today = new Chore("c1", "H", "u1", "Dishes", "", new Date(), "once", 1, Chore.STATUS_PENDING);
        assertFalse(today.isOverdue(new Date()));
        assertFalse(today.isRecurring());
        Chore undated = new Chore("c2", "H", null, "Mop", "", null, "once", 1, Chore.STATUS_UNASSIGNED);
        assertFalse(undated.isOverdue(new Date()));
    }

    // ---------- Grocery item: needed -> claimed -> purchased ----------

    @Test
    public void groceryStates() {
        GroceryItem item = new GroceryItem("g1", "H", "Milk", 1, true, "u1", GroceryItem.STATUS_NEEDED);
        assertFalse(item.isClaimed());
        assertFalse(item.isPurchased());
        item.setStatus(GroceryItem.STATUS_CLAIMED);
        assertTrue(item.isClaimed());
        item.setStatus(GroceryItem.STATUS_PURCHASED);
        assertTrue(item.isPurchased());
        assertFalse("archived, not on a bill", item.isOnBill());
        item.setBillId("b1");
        assertTrue(item.isOnBill());
    }

    @Test
    public void groceryBillIdOnlyCountsOncePurchased() {
        GroceryItem item = new GroceryItem("g1", "H", "Milk", 1, true, "u1", GroceryItem.STATUS_CLAIMED);
        item.setBillId("b1");
        assertFalse(item.isOnBill());
    }

    // ---------- Announcement ----------

    @Test
    public void announcementEdited() {
        Announcement post = new Announcement("a1", "H", "u1", "Hi", new Date(), false);
        assertFalse(post.isEdited());
        post.setEditedAt(new Date());
        assertTrue(post.isEdited());
    }

    @Test
    public void announcementMessageIsTrimmedBeforeTheLimit() {
        String max = new String(new char[Announcement.MAX_MESSAGE]).replace('\0', 'a');
        assertTrue(Announcement.isValidMessage("  " + max + "  "));
    }
}
