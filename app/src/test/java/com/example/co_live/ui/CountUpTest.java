package com.example.co_live.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class CountUpTest {
    @Test
    public void easeOutStartsAndEndsExactly() {
        assertEquals(0f, CountUp.easeOut(0f), 0.0001f);
        assertEquals(1f, CountUp.easeOut(1f), 0.0001f);
    }

    @Test
    public void easeOutIsClampedOutsideZeroToOne() {
        assertEquals(0f, CountUp.easeOut(-1f), 0.0001f);
        assertEquals(1f, CountUp.easeOut(2f), 0.0001f);
    }

    @Test
    public void easeOutMovesFastFirstThenSettles() {
        assertTrue(CountUp.easeOut(0.5f) > 0.5f);
        assertEquals(0.875f, CountUp.easeOut(0.5f), 0.0001f);
    }

    @Test
    public void valueLandsExactlyOnTheTarget() {
        assertEquals(4820L, CountUp.valueAt(0L, 4820L, 1f));
        assertEquals(0L, CountUp.valueAt(0L, 4820L, 0f));
    }

    @Test
    public void valueCanCountDown() {
        assertEquals(1000L, CountUp.valueAt(5000L, 1000L, 1f));
        assertTrue(CountUp.valueAt(5000L, 1000L, 0.5f) < 5000L);
    }

    @Test
    public void halfwayIsPastTheMiddle() {
        assertEquals(875L, CountUp.valueAt(0L, 1000L, 0.5f));
    }
}
