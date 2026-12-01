package com.example.co_live.auth;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class AgePolicyTest {
    private static final BirthDate TODAY = BirthDate.of(2026, 11, 17);

    @Test
    public void thirteenAndOlderMaySignUp() {
        assertEquals(AgePolicy.Result.OK, AgePolicy.check(BirthDate.of(2013, 11, 17), TODAY));
        assertEquals(AgePolicy.Result.OK, AgePolicy.check(BirthDate.of(1990, 1, 1), TODAY));
    }

    @Test
    public void underThirteenIsTurnedAway() {
        assertEquals(AgePolicy.Result.TOO_YOUNG, AgePolicy.check(BirthDate.of(2013, 11, 18), TODAY));
        assertEquals(AgePolicy.Result.TOO_YOUNG, AgePolicy.check(TODAY, TODAY));
    }

    @Test
    public void futureAndImplausibleDatesAreTypos() {
        assertEquals(AgePolicy.Result.IN_FUTURE, AgePolicy.check(BirthDate.of(2026, 11, 18), TODAY));
        assertEquals(AgePolicy.Result.TOO_OLD, AgePolicy.check(BirthDate.of(1905, 1, 1), TODAY));
        assertEquals(AgePolicy.Result.OK, AgePolicy.check(BirthDate.of(1906, 11, 17), TODAY));
    }

    @Test
    public void missingDateIsRequired() {
        assertEquals(AgePolicy.Result.MISSING, AgePolicy.check(null, TODAY));
    }

    @Test
    public void thePickerOpensOnALikelyYearAndBlocksTheFuture() {
        assertEquals(BirthDate.of(2013, 11, 17), AgePolicy.latestAllowed(TODAY));
        assertEquals(BirthDate.of(2006, 11, 17), AgePolicy.pickerStart(TODAY));
    }

    @Test
    public void latestAllowedHandlesLeapDays() {
        assertEquals(BirthDate.of(2011, 2, 28), AgePolicy.latestAllowed(BirthDate.of(2024, 2, 29)));
    }
}
