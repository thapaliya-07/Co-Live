package com.example.co_live.ui;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class BalanceSummaryTest {
    @Test
    public void owingComesFirst() {
        BalanceSummary s = BalanceSummary.of(3240, 1200);
        assertEquals(BalanceSummary.Kind.YOU_OWE, s.kind);
        assertEquals(3240, s.amountCents);
        assertEquals(1200, s.otherCents);
    }

    @Test
    public void onlyOwedShowsWhatComesBack() {
        BalanceSummary s = BalanceSummary.of(0, 4820);
        assertEquals(BalanceSummary.Kind.OWED_TO_YOU, s.kind);
        assertEquals(4820, s.amountCents);
        assertEquals(0, s.otherCents);
    }

    @Test
    public void nothingEitherWayIsAllSquare() {
        BalanceSummary s = BalanceSummary.of(0, 0);
        assertEquals(BalanceSummary.Kind.ALL_SQUARE, s.kind);
        assertEquals(0, s.amountCents);
    }

    @Test
    public void negativeNoiseIsTreatedAsZero() {
        BalanceSummary s = BalanceSummary.of(-5, -1);
        assertEquals(BalanceSummary.Kind.ALL_SQUARE, s.kind);
        assertEquals(0, s.amountCents);
        assertEquals(0, s.otherCents);
    }
}
