package com.example.co_live.auth;

import java.util.Locale;

/**
 * A calendar day with no time zone, so a birthday saved in one country reads the same everywhere.
 * Stored in Firestore as ISO text ("2003-05-07"), which firestore.rules can check.
 */
public final class BirthDate {
    private static final long DAY_MILLIS = 86_400_000L;

    public final int year;
    public final int month;
    public final int day;

    private BirthDate(int year, int month, int day) {
        this.year = year;
        this.month = month;
        this.day = day;
    }

    public static BirthDate of(int year, int month, int day) {
        if (!isValid(year, month, day)) {
            throw new IllegalArgumentException("Not a date: " + year + "-" + month + "-" + day);
        }
        return new BirthDate(year, month, day);
    }

    /** Parses "YYYY-MM-DD"; anything else, or a day that does not exist, gives null. */
    public static BirthDate parse(String iso) {
        if (iso == null || !iso.matches("\\d{4}-\\d{2}-\\d{2}")) return null;
        int year = Integer.parseInt(iso.substring(0, 4));
        int month = Integer.parseInt(iso.substring(5, 7));
        int day = Integer.parseInt(iso.substring(8, 10));
        return isValid(year, month, day) ? new BirthDate(year, month, day) : null;
    }

    public static boolean isValid(int year, int month, int day) {
        return year >= 1 && year <= 9999 && month >= 1 && month <= 12 && day >= 1 && day <= daysIn(year, month);
    }

    static boolean isLeap(int year) {
        return (year % 4 == 0 && year % 100 != 0) || year % 400 == 0;
    }

    static int daysIn(int year, int month) {
        switch (month) {
            case 2:
                return isLeap(year) ? 29 : 28;
            case 4:
            case 6:
            case 9:
            case 11:
                return 30;
            default:
                return 31;
        }
    }

    /** Material's date picker hands back midnight UTC of the chosen day. */
    public static BirthDate fromUtcMillis(long millis) {
        long days = Math.floorDiv(millis, DAY_MILLIS);
        // Civil-from-days (Howard Hinnant), valid for the whole proleptic Gregorian calendar.
        long z = days + 719468;
        long era = Math.floorDiv(z, 146097);
        long doe = z - era * 146097;
        long yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365;
        long doy = doe - (365 * yoe + yoe / 4 - yoe / 100);
        long mp = (5 * doy + 2) / 153;
        int day = (int) (doy - (153 * mp + 2) / 5 + 1);
        int month = (int) (mp < 10 ? mp + 3 : mp - 9);
        int year = (int) (yoe + era * 400 + (month <= 2 ? 1 : 0));
        return new BirthDate(year, month, day);
    }

    public long utcMillis() {
        long y = month <= 2 ? year - 1 : year;
        long era = Math.floorDiv(y, 400);
        long yoe = y - era * 400;
        long mp = month > 2 ? month - 3 : month + 9;
        long doy = (153 * mp + 2) / 5 + day - 1;
        long doe = yoe * 365 + yoe / 4 - yoe / 100 + doy;
        return (era * 146097 + doe - 719468) * DAY_MILLIS;
    }

    /** Whole years old on {@code today}. A 29 February birthday counts from 1 March in other years. */
    public int ageOn(BirthDate today) {
        int age = today.year - year;
        if (today.month < month || (today.month == month && today.day < day)) age--;
        return age;
    }

    public boolean isAfter(BirthDate other) {
        return key() > other.key();
    }

    private int key() {
        return year * 10000 + month * 100 + day;
    }

    /** The same day {@code years} earlier, moving 29 February to the 28th when needed. */
    BirthDate minusYears(int years) {
        int y = year - years;
        return new BirthDate(y, month, Math.min(day, daysIn(y, month)));
    }

    public String iso() {
        return String.format(Locale.US, "%04d-%02d-%02d", year, month, day);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof BirthDate && ((BirthDate) other).key() == key();
    }

    @Override
    public int hashCode() {
        return key();
    }

    @Override
    public String toString() {
        return iso();
    }
}
