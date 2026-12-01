package com.example.co_live.ui;

/**
 * The math behind "slide to pay": how far the thumb may travel, how far along it is, and whether a
 * release should commit. Kept free of Android so it is unit tested.
 */
public final class SwipeTracker {
    /** Releasing at or past this share of the track commits. */
    public static final float COMMIT_AT = 0.9f;
    /** A quick fling commits from this far along. */
    static final float FLING_FROM = 0.5f;

    private final float maxOffset;

    public SwipeTracker(float trackWidth, float thumbWidth, float padding) {
        maxOffset = Math.max(0f, trackWidth - thumbWidth - 2f * padding);
    }

    public float maxOffset() {
        return maxOffset;
    }

    public float clamp(float offset) {
        return Math.max(0f, Math.min(maxOffset, offset));
    }

    public float progress(float offset) {
        return maxOffset == 0f ? 0f : clamp(offset) / maxOffset;
    }

    public boolean shouldCommit(float offset, float velocity, float minFlingVelocity) {
        if (maxOffset == 0f) return false;
        float progress = progress(offset);
        return progress >= COMMIT_AT || (velocity >= minFlingVelocity && progress >= FLING_FROM);
    }

    /** True once, when a forward drag passes the commit line, so the phone can tick. */
    public boolean crossedCommitLine(float from, float to) {
        float line = maxOffset * COMMIT_AT;
        return maxOffset > 0f && from < line && to >= line;
    }

    /** The "Slide to pay" label fades out over the first part of the drag. */
    public static float labelAlpha(float progress) {
        return Math.max(0f, 1f - progress * 1.6f);
    }
}
