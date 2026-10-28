package com.example.co_live;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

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

    @Test
    public void parseCents_limitsAndSpaces() {
        assertEquals(0, BillSplitter.parseCents("0"));
        assertEquals(999999999, BillSplitter.parseCents("9999999.99"));
        assertEquals(-1, BillSplitter.parseCents("10000000"));
        assertEquals(1250, BillSplitter.parseCents("  12.50 "));
        assertEquals(-1, BillSplitter.parseCents("12,50"));
        assertEquals(-1, BillSplitter.parseCents(".50"));
    }

    @Test
    public void format_padsCents() {
        assertEquals("$0.00", BillSplitter.format(0));
        assertEquals("$12.00", BillSplitter.format(1200));
        assertEquals("$12.05", BillSplitter.format(1205));
    }

    @Test
    public void equalSplit_alwaysAddsUpToTheTotal() {
        for (int members = 1; members <= 12; members++) {
            for (long total : new long[] {1, 99, 100, 1001, 33333, 999999}) {
                long[] shares = BillSplitter.split(SplitType.EQUAL, total, members, null);
                long sum = 0;
                long min = Long.MAX_VALUE;
                long max = Long.MIN_VALUE;
                for (long share : shares) {
                    sum += share;
                    min = Math.min(min, share);
                    max = Math.max(max, share);
                }
                assertEquals(total, sum);
                assertTrue("shares differ by at most a cent", max - min <= 1);
            }
        }
    }

    @Test
    public void equalSplit_oneCentGoesToOnePerson() {
        assertArrayEquals(new long[] {1, 0, 0}, BillSplitter.split(SplitType.EQUAL, 1, 3, null));
    }

    @Test
    public void percentSplit_handlesThirds() {
        long[] shares = BillSplitter.split(SplitType.PERCENT, 10000, 3, new long[] {3334, 3333, 3333});
        assertArrayEquals(new long[] {3334, 3333, 3333}, shares);
    }

    @Test
    public void percentSplit_oneMemberPaysAll() {
        assertArrayEquals(new long[] {0, 777}, BillSplitter.split(SplitType.PERCENT, 777, 2, new long[] {0, 10000}));
    }

    @Test(expected = IllegalArgumentException.class)
    public void percentSplit_rejectsNegative() {
        BillSplitter.split(SplitType.PERCENT, 10000, 2, new long[] {12000, -2000});
    }

    @Test(expected = IllegalArgumentException.class)
    public void fixedSplit_rejectsNegative() {
        BillSplitter.split(SplitType.FIXED, 1000, 2, new long[] {1500, -500});
    }

    @Test
    public void fixedSplit_returnsACopy() {
        long[] input = {600, 400};
        long[] shares = BillSplitter.split(SplitType.FIXED, 1000, 2, input);
        shares[0] = 0;
        assertEquals(600, input[0]);
    }

    @Test(expected = IllegalArgumentException.class)
    public void split_needsAPositiveTotal() {
        BillSplitter.split(SplitType.EQUAL, 0, 2, null);
    }

    @Test(expected = IllegalArgumentException.class)
    public void split_needsMembers() {
        BillSplitter.split(SplitType.EQUAL, 1000, 0, null);
    }

    @Test(expected = IllegalArgumentException.class)
    public void percentSplit_needsValues() {
        BillSplitter.split(SplitType.PERCENT, 1000, 2, null);
    }
}
