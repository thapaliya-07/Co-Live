package com.example.co_live.auth;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class BirthDateTest {
    @Test
    public void storesAsIsoTextSoTimeZonesNeverShiftTheDay() {
        assertEquals("2003-05-07", BirthDate.of(2003, 5, 7).iso());
        assertEquals(BirthDate.of(2003, 5, 7), BirthDate.parse("2003-05-07"));
    }

    @Test
    public void rejectsDatesThatDoNotExist() {
        assertNull(BirthDate.parse("2003-02-30"));
        assertNull(BirthDate.parse("2003-13-01"));
        assertNull(BirthDate.parse("2003-00-10"));
        assertNull(BirthDate.parse("2001-02-29"));
        assertEquals(BirthDate.of(2004, 2, 29), BirthDate.parse("2004-02-29"));
        assertNull(BirthDate.parse("1900-02-29"));
        assertEquals(BirthDate.of(2000, 2, 29), BirthDate.parse("2000-02-29"));
    }

    @Test
    public void rejectsTextThatIsNotADate() {
        assertNull(BirthDate.parse(null));
        assertNull(BirthDate.parse(""));
        assertNull(BirthDate.parse("17/05/2003"));
        assertNull(BirthDate.parse("2003-5-7"));
        assertNull(BirthDate.parse("abcd-ef-gh"));
        assertFalse(BirthDate.isValid(2003, 4, 31));
        assertTrue(BirthDate.isValid(2003, 12, 31));
    }

    @Test
    public void ageTicksOverOnTheBirthdayItself() {
        BirthDate dob = BirthDate.of(2013, 11, 17);
        assertEquals(12, dob.ageOn(BirthDate.of(2026, 11, 16)));
        assertEquals(13, dob.ageOn(BirthDate.of(2026, 11, 17)));
        assertEquals(13, dob.ageOn(BirthDate.of(2027, 11, 16)));
    }

    @Test
    public void leapDayBirthdaysCountFromMarchFirstInOtherYears() {
        BirthDate dob = BirthDate.of(2012, 2, 29);
        assertEquals(12, dob.ageOn(BirthDate.of(2025, 2, 28)));
        assertEquals(13, dob.ageOn(BirthDate.of(2025, 3, 1)));
    }

    @Test
    public void convertsToAndFromThePickersMidnightUtcMillis() {
        long may7th2003 = 1052265600000L;
        assertEquals(BirthDate.of(2003, 5, 7), BirthDate.fromUtcMillis(may7th2003));
        assertEquals(may7th2003, BirthDate.of(2003, 5, 7).utcMillis());
    }

    @Test
    public void ordersByDate() {
        assertTrue(BirthDate.of(2003, 5, 7).isAfter(BirthDate.of(2003, 5, 6)));
        assertFalse(BirthDate.of(2003, 5, 7).isAfter(BirthDate.of(2003, 5, 7)));
    }
}
