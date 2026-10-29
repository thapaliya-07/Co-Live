package com.example.co_live.ui;

/** What the Home balance says: what I owe comes first, then what comes back to me. */
public final class BalanceSummary {
    public enum Kind { YOU_OWE, OWED_TO_YOU, ALL_SQUARE }

    public final Kind kind;
    /** The big number. */
    public final long amountCents;
    /** What I'm owed while I also owe, shown on the line below. */
    public final long otherCents;

    private BalanceSummary(Kind kind, long amountCents, long otherCents) {
        this.kind = kind;
        this.amountCents = amountCents;
        this.otherCents = otherCents;
    }

    public static BalanceSummary of(long oweCents, long owedCents) {
        long owe = Math.max(0, oweCents);
        long owed = Math.max(0, owedCents);
        if (owe > 0) return new BalanceSummary(Kind.YOU_OWE, owe, owed);
        if (owed > 0) return new BalanceSummary(Kind.OWED_TO_YOU, owed, 0);
        return new BalanceSummary(Kind.ALL_SQUARE, 0, 0);
    }
}
