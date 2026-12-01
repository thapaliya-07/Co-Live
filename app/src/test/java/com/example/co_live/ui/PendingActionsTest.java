package com.example.co_live.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class PendingActionsTest {
    private final List<String> ran = new ArrayList<>();
    private final PendingActions<String> pending = new PendingActions<>();

    private Runnable record(String name) {
        return () -> ran.add(name);
    }

    @Test
    public void nothingRunsUntilCommitted() {
        assertTrue(pending.add("a", record("a")));
        assertTrue(pending.isPending("a"));
        assertTrue(ran.isEmpty());
    }

    @Test
    public void commitRunsOnceAndForgets() {
        pending.add("a", record("a"));
        assertTrue(pending.commit("a"));
        assertFalse(pending.commit("a"));
        assertEquals(1, ran.size());
        assertFalse(pending.isPending("a"));
    }

    @Test
    public void undoDropsTheActionWithoutRunningIt() {
        pending.add("a", record("a"));
        assertTrue(pending.cancel("a"));
        assertFalse(pending.commit("a"));
        assertTrue(ran.isEmpty());
    }

    @Test
    public void theSameKeyCannotBeQueuedTwice() {
        assertTrue(pending.add("a", record("first")));
        assertFalse(pending.add("a", record("second")));
        pending.commit("a");
        assertEquals("first", ran.get(0));
    }

    @Test
    public void flushRunsEverythingInOrder() {
        pending.add("b", record("b"));
        pending.add("a", record("a"));
        pending.add("c", record("c"));
        pending.cancel("a");
        pending.flushAll();
        assertEquals(2, ran.size());
        assertEquals("b", ran.get(0));
        assertEquals("c", ran.get(1));
        assertTrue(pending.isEmpty());
    }

    @Test
    public void unknownKeysAreIgnored() {
        assertFalse(pending.cancel("nope"));
        assertFalse(pending.commit("nope"));
        assertFalse(pending.isPending(null));
    }
}
