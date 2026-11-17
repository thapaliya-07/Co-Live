package com.example.co_live.auth;

import java.util.HashSet;
import java.util.Set;

/** A friendly hint while typing a new password. Firebase still has the final say. */
public final class PasswordStrength {
    public static final int MIN_LENGTH = 8;
    public static final int TOO_SHORT = 0;
    public static final int WEAK = 1;
    public static final int FAIR = 2;
    public static final int GOOD = 3;
    public static final int STRONG = 4;

    private PasswordStrength() {
    }

    public static int score(String password) {
        if (password == null || password.length() < MIN_LENGTH) return TOO_SHORT;
        boolean lower = false, upper = false, digit = false, other = false;
        Set<Character> distinct = new HashSet<>();
        for (int i = 0; i < password.length(); i++) {
            char c = password.charAt(i);
            distinct.add(c);
            if (Character.isLowerCase(c)) lower = true;
            else if (Character.isUpperCase(c)) upper = true;
            else if (Character.isDigit(c)) digit = true;
            else other = true;
        }
        if (distinct.size() < 5) return WEAK;
        int points = (lower ? 1 : 0) + (upper ? 1 : 0) + (digit ? 1 : 0) + (other ? 1 : 0);
        if (password.length() >= 14) points++;
        return Math.max(WEAK, Math.min(STRONG, points));
    }
}
