package com.example.co_live.chore;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.TimeZone;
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

    private static ChoreScheduler.Candidate c(String uid, long points, long joined) {
        return new ChoreScheduler.Candidate(uid, points, joined);
    }

    @Test
    public void unknownRoommatesAreSkipped() {
        assertEquals("b", ChoreScheduler.pickAssignee(Arrays.asList(null, c(null, 0, 0), c("b", 4, 0))));
    }

    @Test
    public void creditAddsPointsToOnePersonOnly() {
        List<ChoreScheduler.Candidate> pool = ChoreScheduler.credit(Arrays.asList(c("a", 1, 0), c("b", 2, 0)), "a", 5);
        assertEquals(6, pool.get(0).points);
        assertEquals(2, pool.get(1).points);
        assertEquals("b", ChoreScheduler.pickAssignee(pool));
    }

    @Test
    public void handingOverSeveralChoresSpreadsThemOut() {
        // A roommate leaves with three open chores: 5, 3 and 2 points.
        List<String> assignees = ChoreScheduler.assignAll(
                Arrays.asList(c("a", 0, 1), c("b", 0, 2), c("c", 4, 3)), Arrays.asList(5L, 3L, 2L));
        // a takes the first (tie on 0, joined first), b the second, and b again: 3 points is still fewer than c's 4.
        assertEquals(Arrays.asList("a", "b", "b"), assignees);
    }

    @Test
    public void handingOverWithNobodyLeftLeavesChoresUnassigned() {
        assertEquals(Arrays.asList(null, null),
                ChoreScheduler.assignAll(Collections.<ChoreScheduler.Candidate>emptyList(), Arrays.asList(3L, 1L)));
    }

    @Test
    public void finishingARecurringChoreHandsTheNextOneToSomeoneElse() {
        // Alice (2 points) finishes a 3-point chore; counting it, Bob (4) now has fewer.
        List<ChoreScheduler.Candidate> pool = ChoreScheduler.credit(
                Arrays.asList(c("alice", 2, 1), c("bob", 4, 2)), "alice", 3);
        assertEquals("bob", ChoreScheduler.pickAssignee(pool));
    }

    @Test
    public void choresOfARoommateWhoLeftAreUpForGrabs() {
        assertTrue(ChoreScheduler.belongsToOther("bob", "alice", true));
        assertFalse(ChoreScheduler.belongsToOther("bob", "alice", false));
        assertFalse(ChoreScheduler.belongsToOther("alice", "alice", true));
        assertFalse(ChoreScheduler.belongsToOther(null, "alice", true));
    }

    @Test
    public void monthlyFromThe31stLandsOnTheLastDay() {
        Date now = at(2026, 1, 31, 9);
        assertEquals(day(2026, 2, 28), ChoreScheduler.nextDueDate(day(2026, 1, 31), ChoreScheduler.MONTHLY, now));
    }

    @Test
    public void dailyFinishedEarlyStillMovesOneDay() {
        Date now = at(2026, 10, 20, 9);
        assertEquals(day(2026, 10, 26), ChoreScheduler.nextDueDate(day(2026, 10, 25), ChoreScheduler.DAILY, now));
    }

    @Test
    public void missingDueDateStartsFromToday() {
        Date now = at(2026, 10, 25, 9);
        assertEquals(day(2026, 11, 1), ChoreScheduler.nextDueDate(null, ChoreScheduler.WEEKLY, now));
    }

    @Test
    public void unknownFrequencyIsTreatedAsOneTime() {
        assertFalse(ChoreScheduler.isRecurring("hourly"));
        assertFalse(ChoreScheduler.isRecurring(null));
        assertNull(ChoreScheduler.nextDueDate(day(2026, 10, 25), "hourly", new Date()));
    }

    @Test
    public void daylightSavingDoesNotShiftDays() {
        TimeZone original = TimeZone.getDefault();
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("America/Chicago"));
            // Clocks go back on Sunday 1 November 2026 in the US.
            Date now = at(2026, 10, 31, 22);
            assertEquals(ChoreScheduler.Due.TOMORROW, ChoreScheduler.classify(day(2026, 11, 1), now));
            assertEquals(ChoreScheduler.Due.THIS_WEEK, ChoreScheduler.classify(day(2026, 11, 2), now));
            Date next = ChoreScheduler.nextDueDate(day(2026, 10, 31), ChoreScheduler.DAILY, now);
            assertEquals(day(2026, 11, 1), next);
            assertEquals(next, ChoreScheduler.startOfDay(next));
        } finally {
            TimeZone.setDefault(original);
        }
    }

    @Test
    public void startOfDayDropsTheTime() {
        assertEquals(day(2026, 10, 25), ChoreScheduler.startOfDay(at(2026, 10, 25, 23)));
    }
}
