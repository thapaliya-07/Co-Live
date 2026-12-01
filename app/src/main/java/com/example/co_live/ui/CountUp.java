package com.example.co_live.ui;

/** Easing for numbers that count up to their value, like a balance when Home opens. */
public final class CountUp {
    private CountUp() {
    }

    /** Cubic ease out: quick at first, settling gently at the end. */
    public static float easeOut(float t) {
        float clamped = Math.max(0f, Math.min(1f, t));
        float inverse = 1f - clamped;
        return 1f - inverse * inverse * inverse;
    }

    public static long valueAt(long from, long to, float t) {
        return from + Math.round((to - from) * (double) easeOut(t));
    }
}
