package com.example.co_live;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import com.example.co_live.data.BillSplitter;
import com.example.co_live.data.BillSplitter.SplitType;
import org.junit.Test;

public class BillSplitterTest {
    @Test
    public void parseCents_acceptsWholeAndDecimalAmounts() {
        assertEquals(1200, BillSplitter.parseCents("12"));
        assertEquals(1250, BillSplitter.parseCents("12.5"));
        assertEquals(1205, BillSplitter.parseCents("12.05"));
        assertEquals(1200, BillSplitter.parseCents("$12."));
    }

    @Test
    public void parseCents_rejectsInvalidInput() {
        assertEquals(-1, BillSplitter.parseCents(""));
        assertEquals(-1, BillSplitter.parseCents("abc"));
        assertEquals(-1, BillSplitter.parseCents("1.234"));
        assertEquals(-1, BillSplitter.parseCents("-5"));
        assertEquals(-1, BillSplitter.parseCents(null));
    }

    @Test
    public void format_showsDollarsAndCents() {
        assertEquals("$0.05", BillSplitter.format(5));
        assertEquals("$1234.50", BillSplitter.format(123450));
    }

    @Test
    public void equalSplit_handsOutLeftoverCents() {
        assertArrayEquals(new long[] {3334, 3333, 3333}, BillSplitter.split(SplitType.EQUAL, 10000, 3, null));
    }

    @Test
    public void percentSplit_addsUpToTotal() {
        long[] shares = BillSplitter.split(SplitType.PERCENT, 10001, 3, new long[] {5000, 2500, 2500});
        assertArrayEquals(new long[] {5001, 2500, 2500}, shares);
    }

    @Test
    public void percentSplit_skipsMembersWithZeroPercent() {
        long[] shares = BillSplitter.split(SplitType.PERCENT, 1001, 3, new long[] {0, 5000, 5000});
        assertArrayEquals(new long[] {0, 501, 500}, shares);
    }

    @Test(expected = IllegalArgumentException.class)
    public void percentSplit_mustAddUpTo100() {
        BillSplitter.split(SplitType.PERCENT, 10000, 2, new long[] {5000, 4000});
    }

    @Test
    public void fixedSplit_keepsAmounts() {
        assertArrayEquals(new long[] {7000, 3000}, BillSplitter.split(SplitType.FIXED, 10000, 2, new long[] {7000, 3000}));
    }

    @Test(expected = IllegalArgumentException.class)
    public void fixedSplit_mustMatchTotal() {
        BillSplitter.split(SplitType.FIXED, 10000, 2, new long[] {7000, 2000});
    }

    @Test(expected = IllegalArgumentException.class)
    public void split_needsAValuePerMember() {
        BillSplitter.split(SplitType.FIXED, 10000, 3, new long[] {5000, 5000});
    }
}
