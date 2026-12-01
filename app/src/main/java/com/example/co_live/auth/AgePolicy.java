package com.example.co_live.auth;

/** Who may hold an account. Mirrors validBirthDate() in firestore.rules. */
public final class AgePolicy {
    public static final int MIN_AGE = 13;
    public static final int MAX_AGE = 120;
    /** The picker opens around a typical student's birth year, not on today. */
    private static final int PICKER_START_AGE = 20;

    public enum Result { OK, MISSING, TOO_YOUNG, IN_FUTURE, TOO_OLD }

    private AgePolicy() {
    }

    public static Result check(BirthDate birthDate, BirthDate today) {
        if (birthDate == null) return Result.MISSING;
        if (birthDate.isAfter(today)) return Result.IN_FUTURE;
        int age = birthDate.ageOn(today);
        if (age < MIN_AGE) return Result.TOO_YOUNG;
        if (age > MAX_AGE) return Result.TOO_OLD;
        return Result.OK;
    }

    /** The newest birth date the picker lets you choose. */
    public static BirthDate latestAllowed(BirthDate today) {
        return today.minusYears(MIN_AGE);
    }

    public static BirthDate pickerStart(BirthDate today) {
        return today.minusYears(PICKER_START_AGE);
    }
}
