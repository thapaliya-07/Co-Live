package com.example.co_live.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SwipeTrackerTest {
    // A 342 px track with a 56 px thumb and 4 px of padding leaves 278 px to travel.
    private final SwipeTracker tracker = new SwipeTracker(342f, 56f, 4f);

    @Test
    public void travelIsTrackMinusThumbAndPadding() {
        assertEquals(278f, tracker.maxOffset(), 0.001f);
    }

    @Test
    public void dragIsClampedToTheTrack() {
        assertEquals(0f, tracker.clamp(-40f), 0.001f);
        assertEquals(120f, tracker.clamp(120f), 0.001f);
        assertEquals(278f, tracker.clamp(900f), 0.001f);
    }

    @Test
    public void progressRunsFromZeroToOne() {
        assertEquals(0f, tracker.progress(0f), 0.001f);
        assertEquals(0.5f, tracker.progress(139f), 0.001f);
        assertEquals(1f, tracker.progress(278f), 0.001f);
        assertEquals(1f, tracker.progress(5000f), 0.001f);
    }

    @Test
    public void releasingNearTheEndCommits() {
        assertTrue(tracker.shouldCommit(278f * 0.9f, 0f, 1000f));
        assertTrue(tracker.shouldCommit(278f, 0f, 1000f));
    }

    @Test
    public void releasingEarlySpringsBack() {
        assertFalse(tracker.shouldCommit(278f * 0.6f, 0f, 1000f));
        assertFalse(tracker.shouldCommit(0f, 0f, 1000f));
    }

    @Test
    public void aFastFlingPastHalfwayCommits() {
        assertTrue(tracker.shouldCommit(278f * 0.55f, 1500f, 1000f));
    }

    @Test
    public void aFlingNeverCommitsFromTheStartOrBackwards() {
        assertFalse(tracker.shouldCommit(278f * 0.2f, 5000f, 1000f));
        assertFalse(tracker.shouldCommit(278f * 0.8f, -5000f, 1000f));
    }

    @Test
    public void crossingTheLineForwardIsReportedOnce() {
        float line = 278f * SwipeTracker.COMMIT_AT;
        assertTrue(tracker.crossedCommitLine(line - 1f, line + 1f));
        assertFalse(tracker.crossedCommitLine(line + 1f, line + 5f));
        assertFalse(tracker.crossedCommitLine(line + 1f, line - 1f));
        assertFalse(tracker.crossedCommitLine(10f, 20f));
    }

    @Test
    public void labelFadesOutBeforeTheThumbArrives() {
        assertEquals(1f, SwipeTracker.labelAlpha(0f), 0.001f);
        assertEquals(0.2f, SwipeTracker.labelAlpha(0.5f), 0.001f);
        assertEquals(0f, SwipeTracker.labelAlpha(0.8f), 0.001f);
        assertEquals(0f, SwipeTracker.labelAlpha(1f), 0.001f);
    }

    @Test
    public void aTrackTooSmallForTheThumbNeverMoves() {
        SwipeTracker tiny = new SwipeTracker(40f, 56f, 4f);
        assertEquals(0f, tiny.maxOffset(), 0.001f);
        assertEquals(0f, tiny.progress(30f), 0.001f);
        assertFalse(tiny.shouldCommit(30f, 9000f, 1000f));
    }
}
