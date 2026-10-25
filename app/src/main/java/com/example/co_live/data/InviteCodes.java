package com.example.co_live.data;

import java.util.Locale;
import java.util.Random;

/**
 * Short, human-friendly household invite codes such as {@code K7QM-3XPA}.
 * The alphabet leaves out 0, 1, I, L and O so codes can be read aloud and typed without mix-ups.
 * Plain Java so it can be unit-tested without a device.
 */
public final class InviteCodes {
    public static final String ALPHABET = "23456789ABCDEFGHJKMNPQRSTUVWXYZ";
    public static final int LENGTH = 8;
    private static final String SHORT_PATTERN = "[2-9A-HJKMNP-Z]{" + LENGTH + "}";
    // Codes created before short codes existed stay valid until an admin replaces them.
    private static final String LEGACY_PATTERN = "[A-F0-9]{64}";

    private InviteCodes() {
    }

    public static String generate(Random random) {
        StringBuilder code = new StringBuilder(LENGTH);
        for (int i = 0; i < LENGTH; i++) {
            code.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        return code.toString();
    }

    /** Uppercases and drops spaces and dashes, so "k7qm 3xpa" and "K7QM-3XPA" both work. */
    public static String normalize(String input) {
        if (input == null) return "";
        return input.trim().toUpperCase(Locale.ROOT).replaceAll("[\\s-]", "");
    }

    public static boolean isValid(String normalized) {
        return normalized != null
                && (normalized.matches(SHORT_PATTERN) || normalized.matches(LEGACY_PATTERN));
    }

    /** Adds a dash in the middle of a short code for display; legacy codes are returned unchanged. */
    public static String format(String code) {
        if (code == null) return "";
        if (code.length() != LENGTH) return code;
        return code.substring(0, LENGTH / 2) + "-" + code.substring(LENGTH / 2);
    }
}
