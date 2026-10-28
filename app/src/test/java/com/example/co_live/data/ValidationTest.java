package com.example.co_live.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.example.co_live.model.GroceryItem;
import org.junit.Test;

/** Form limits must match firestore.rules, or the server rejects what the app accepted. */
public class ValidationTest {
    private static String chars(int count) {
        return new String(new char[count]).replace('\0', 'a');
    }

    @Test
    public void fullName_upTo60() {
        assertTrue(Validation.fullName("Alex Kim"));
        assertTrue(Validation.fullName(chars(60)));
        assertFalse(Validation.fullName(chars(61)));
        assertFalse(Validation.fullName(""));
        assertFalse(Validation.fullName(null));
    }

    @Test
    public void phoneLength_upTo30() {
        assertTrue(Validation.phoneLength("+1 555 0100"));
        assertTrue(Validation.phoneLength(chars(30)));
        assertFalse(Validation.phoneLength(chars(31)));
        assertFalse(Validation.phoneLength(""));
    }

    @Test
    public void password_needsEightCharacters() {
        assertFalse(Validation.password("1234567"));
        assertTrue(Validation.password("12345678"));
        // Spaces count: people use passphrases.
        assertTrue(Validation.password("a b c d "));
        assertFalse(Validation.password(null));
    }

    @Test
    public void household_nameAndAddress() {
        assertTrue(Validation.householdName("Maple House"));
        assertTrue(Validation.householdName(chars(100)));
        assertFalse(Validation.householdName(chars(101)));
        assertFalse(Validation.householdName(""));
        assertTrue(Validation.address(chars(300)));
        assertFalse(Validation.address(chars(301)));
        assertFalse(Validation.address(""));
    }

    @Test
    public void bill_titleAndCategory() {
        assertTrue(Validation.billTitle("Power"));
        assertTrue(Validation.billTitle(chars(100)));
        assertFalse(Validation.billTitle(chars(101)));
        assertFalse(Validation.billTitle(""));
        assertTrue(Validation.billCategory(chars(50)));
        assertFalse(Validation.billCategory(chars(51)));
        assertFalse(Validation.billCategory(null));
    }

    @Test
    public void choreTitle_upTo80() {
        assertTrue(Validation.choreTitle("Take out trash"));
        assertTrue(Validation.choreTitle(chars(ChoreRepository.MAX_TITLE)));
        assertFalse(Validation.choreTitle(chars(81)));
        assertFalse(Validation.choreTitle(""));
        assertEquals(80, ChoreRepository.MAX_TITLE);
        assertEquals(500, ChoreRepository.MAX_DESCRIPTION);
    }

    @Test
    public void grocery_nameAndQuantity() {
        assertTrue(Validation.groceryName("Dish soap"));
        assertTrue(Validation.groceryName(chars(60)));
        assertFalse(Validation.groceryName(chars(61)));
        assertFalse(Validation.groceryName(""));
        assertEquals(1, Validation.clampQuantity(0));
        assertEquals(1, Validation.clampQuantity(-5));
        assertEquals(7, Validation.clampQuantity(7));
        assertEquals(GroceryItem.MAX_QUANTITY, Validation.clampQuantity(100));
        assertEquals(99, GroceryItem.MAX_QUANTITY);
    }
}
