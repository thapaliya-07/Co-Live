package com.example.co_live.chore;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import org.junit.Test;

public class ChoreSchedulerTest {
    private static Date day(int year, int month, int dayOfMonth) {
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set(year, month - 1, dayOfMonth, 0, 0, 0);
        return c.getTime();
    }

    private static Date at(int year, int month, int dayOfMonth, int hour) {
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set(year, month - 1, dayOfMonth, hour, 30, 0);
        return c.getTime();
    }

    @Test
    public void fewestPointsGetsTheChore() {
        String uid = ChoreScheduler.pickAssignee(Arrays.asList(
                new ChoreScheduler.Candidate("a", 9, 1),
                new ChoreScheduler.Candidate("b", 3, 2),
                new ChoreScheduler.Candidate("c", 5, 0)));
        assertEquals("b", uid);
    }

    @Test
    public void tiesGoToEarliestJoinThenUid() {
        assertEquals("late", ChoreScheduler.pickAssignee(Arrays.asList(
                new ChoreScheduler.Candidate("zed", 2, 50),
                new ChoreScheduler.Candidate("late", 2, 10))));
        assertEquals("a", ChoreScheduler.pickAssignee(Arrays.asList(
                new ChoreScheduler.Candidate("b", 2, 10),
                new ChoreScheduler.Candidate("a", 2, 10))));
    }

    @Test
    public void nobodyMeansUnassigned() {
        assertNull(ChoreScheduler.pickAssignee(Collections.<ChoreScheduler.Candidate>emptyList()));
    }

    @Test
    public void recurringMovesOnePeriod() {
        Date now = at(2026, 10, 25, 9);
        assertEquals(day(2026, 10, 26), ChoreScheduler.nextDueDate(day(2026, 10, 25), ChoreScheduler.DAILY, now));
        assertEquals(day(2026, 11, 1), ChoreScheduler.nextDueDate(day(2026, 10, 25), ChoreScheduler.WEEKLY, now));
        assertEquals(day(2026, 11, 25), ChoreScheduler.nextDueDate(day(2026, 10, 25), ChoreScheduler.MONTHLY, now));
    }

    @Test
    public void lateCompletionDoesNotComeBackOverdue() {
        Date now = at(2026, 10, 25, 9);
        Date next = ChoreScheduler.nextDueDate(day(2026, 10, 1), ChoreScheduler.WEEKLY, now);
        assertEquals(day(2026, 10, 29), next);
        assertFalse(next.before(day(2026, 10, 25)));
    }

    @Test
    public void oneTimeChoreHasNoNextDate() {
        assertNull(ChoreScheduler.nextDueDate(day(2026, 10, 25), ChoreScheduler.ONCE, new Date()));
        assertFalse(ChoreScheduler.isRecurring(ChoreScheduler.ONCE));
        assertTrue(ChoreScheduler.isRecurring(ChoreScheduler.MONTHLY));
    }

    @Test
    public void classifiesDueDates() {
        Date now = at(2026, 10, 25, 18);
        assertEquals(ChoreScheduler.Due.OVERDUE, ChoreScheduler.classify(day(2026, 10, 24), now));
        assertEquals(ChoreScheduler.Due.TODAY, ChoreScheduler.classify(day(2026, 10, 25), now));
        assertEquals(ChoreScheduler.Due.TOMORROW, ChoreScheduler.classify(day(2026, 10, 26), now));
        assertEquals(ChoreScheduler.Due.THIS_WEEK, ChoreScheduler.classify(day(2026, 10, 31), now));
        assertEquals(ChoreScheduler.Due.LATER, ChoreScheduler.classify(day(2026, 11, 1), now));
    }
}
