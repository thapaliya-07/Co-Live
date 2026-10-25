package com.example.co_live.data;

import java.util.Locale;

/**
 * Bill.calculateShare(): splits a total between roommates. Money is kept in whole
 * cents so shares always add up exactly to the bill total. Plain Java so it can be
 * unit tested without a device.
 */
public final class BillSplitter {
    public enum SplitType { EQUAL, PERCENT, FIXED }

    private BillSplitter() {
    }

    /** Parses "12", "12.5" or "12.50" into cents (1250). Returns -1 when invalid. */
    public static long parseCents(String text) {
        if (text == null) return -1;
        String value = text.trim().replace("$", "");
        if (!value.matches("\\d{1,7}(\\.\\d{0,2})?")) return -1;
        String[] parts = value.split("\\.", -1);
        long cents = Long.parseLong(parts[0]) * 100;
        if (parts.length > 1 && !parts[1].isEmpty()) {
            String fraction = parts[1].length() == 1 ? parts[1] + "0" : parts[1];
            cents += Long.parseLong(fraction);
        }
        return cents;
    }

    public static String format(long cents) {
        return String.format(Locale.US, "$%d.%02d", cents / 100, Math.abs(cents % 100));
    }

    /**
     * @param values per-member input: ignored for EQUAL, percentages in hundredths
     *               (33.33% = 3333) for PERCENT, cents for FIXED.
     * @throws IllegalArgumentException when the inputs do not cover the whole total.
     */
    public static long[] split(SplitType type, long totalCents, int members, long[] values) {
        if (totalCents <= 0) throw new IllegalArgumentException("Total must be positive.");
        if (members <= 0) throw new IllegalArgumentException("A bill needs at least one member.");
        switch (type) {
            case EQUAL:
                return equal(totalCents, members);
            case PERCENT:
                return percent(totalCents, requireLength(values, members));
            case FIXED:
                return fixed(totalCents, requireLength(values, members));
            default:
                throw new IllegalArgumentException("Unknown split type.");
        }
    }

    private static long[] equal(long totalCents, int members) {
        long[] shares = new long[members];
        long base = totalCents / members;
        long remainder = totalCents % members;
        for (int i = 0; i < members; i++) shares[i] = base + (i < remainder ? 1 : 0);
        return shares;
    }

    private static long[] percent(long totalCents, long[] hundredths) {
        long sum = 0;
        for (long value : hundredths) {
            if (value < 0) throw new IllegalArgumentException("Percentages cannot be negative.");
            sum += value;
        }
        if (sum != 10000) throw new IllegalArgumentException("Percentages must add up to 100.");
        long[] shares = new long[hundredths.length];
        long assigned = 0;
        for (int i = 0; i < hundredths.length; i++) {
            shares[i] = totalCents * hundredths[i] / 10000;
            assigned += shares[i];
        }
        // Hand leftover cents from rounding down to members who have a percentage.
        for (int i = 0; assigned < totalCents; i = (i + 1) % shares.length) {
            if (hundredths[i] > 0) {
                shares[i]++;
                assigned++;
            }
        }
        return shares;
    }

    private static long[] fixed(long totalCents, long[] cents) {
        long sum = 0;
        for (long value : cents) {
            if (value < 0) throw new IllegalArgumentException("Amounts cannot be negative.");
            sum += value;
        }
        if (sum != totalCents) throw new IllegalArgumentException("Amounts must add up to the total.");
        return cents.clone();
    }

    private static long[] requireLength(long[] values, int members) {
        if (values == null || values.length != members) {
            throw new IllegalArgumentException("Enter a value for every member.");
        }
        return values;
    }
}
