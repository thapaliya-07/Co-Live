package com.example.co_live.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;

public class GroceryRepositoryTest {
    @Test
    public void billTitle_namesOneOrTwoItems() {
        assertEquals("Dish soap", GroceryRepository.billTitle(Collections.singletonList("Dish soap")));
        assertEquals("Dish soap & Paper towels", GroceryRepository.billTitle(Arrays.asList("Dish soap", "Paper towels")));
    }

    @Test
    public void billTitle_countsTheRest() {
        assertEquals("Dish soap, Paper towels +2",
                GroceryRepository.billTitle(Arrays.asList("Dish soap", "Paper towels", "Foil", "Sponges")));
    }

    @Test
    public void billTitle_fallsBackAndFitsTheRules() {
        assertEquals(BillRepository.COMMON_GOODS, GroceryRepository.billTitle(Collections.<String>emptyList()));
        String longName = new String(new char[60]).replace('\0', 'x');
        assertTrue(GroceryRepository.billTitle(Arrays.asList(longName, longName, longName)).length() <= 100);
    }

    @Test
    public void billTitle_longNamesEndWithAnEllipsis() {
        String longName = new String(new char[60]).replace('\0', 'x');
        String title = GroceryRepository.billTitle(Arrays.asList(longName, longName));
        assertEquals(100, title.length());
        assertTrue(title.endsWith("\u2026"));
    }

    @Test
    public void billTitle_threeItemsCountsOne() {
        assertEquals("Milk, Eggs +1", GroceryRepository.billTitle(Arrays.asList("Milk", "Eggs", "Bread")));
    }
}
