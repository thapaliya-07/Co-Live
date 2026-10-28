package com.example.co_live.chore;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;

/**
 * Fair-rotation rules from the Chore activity diagram, kept free of Android and Firebase
 * so they can be unit-tested.
 */
public final class ChoreScheduler {
    public static final String ONCE = "once";
    public static final String DAILY = "daily";
    public static final String WEEKLY = "weekly";
    public static final String MONTHLY = "monthly";

    public enum Due { OVERDUE, TODAY, TOMORROW, THIS_WEEK, LATER }

    /** A roommate who can take a chore. */
    public static final class Candidate {
        public final String uid;
        public final long points;
        public final long joinedAtMillis;

        public Candidate(String uid, long points, long joinedAtMillis) {
            this.uid = uid;
            this.points = points;
            this.joinedAtMillis = joinedAtMillis;
        }
    }

    private ChoreScheduler() {
    }

    /**
     * The roommate with the fewest chore points gets the chore. Ties go to whoever joined first,
     * then to the lower uid so every device picks the same person. Returns null when nobody can take it.
     */
    public static String pickAssignee(List<Candidate> candidates) {
        Candidate best = null;
        for (Candidate c : candidates) {
            if (c == null || c.uid == null) continue;
            if (best == null || c.points < best.points
                    || (c.points == best.points && c.joinedAtMillis < best.joinedAtMillis)
                    || (c.points == best.points && c.joinedAtMillis == best.joinedAtMillis
                        && c.uid.compareTo(best.uid) < 0)) {
                best = c;
            }
        }
        return best == null ? null : best.uid;
    }

    /** The same pool with {@code points} added to one roommate, so the next pick goes to someone else. */
    public static List<Candidate> credit(List<Candidate> pool, String uid, long points) {
        List<Candidate> result = new ArrayList<>();
        for (Candidate c : pool) {
            result.add(c.uid.equals(uid) ? new Candidate(c.uid, c.points + points, c.joinedAtMillis) : c);
        }
        return result;
    }

    /**
     * Hands out several chores in order, each to whoever has the fewest points once the chores
     * before it are counted (activity diagram: a roommate leaves -> rebalance).
     * Returns one assignee per chore, null when nobody is left to take it.
     */
    public static List<String> assignAll(List<Candidate> pool, List<Long> chorePoints) {
        List<String> assignees = new ArrayList<>();
        for (Long points : chorePoints) {
            String assignee = pickAssignee(pool);
            assignees.add(assignee);
            pool = credit(pool, assignee, points == null ? 0 : points);
        }
        return assignees;
    }

    /**
     * True when a chore is still someone else's: it has an assignee who is not {@code uid} and who
     * still lives here. Chores of a roommate who left are up for grabs.
     */
    public static boolean belongsToOther(String assignee, String uid, boolean assigneeStillHere) {
        return assignee != null && !assignee.equals(uid) && assigneeStillHere;
    }

    public static boolean isRecurring(String frequency) {
        return DAILY.equals(frequency) || WEEKLY.equals(frequency) || MONTHLY.equals(frequency);
    }

    /**
     * Next due date for a recurring chore: one period after the old due date, moved forward
     * until it is today or later so a chore finished late does not come back already overdue.
     */
    public static Date nextDueDate(Date due, String frequency, Date now) {
        if (!isRecurring(frequency)) return null;
        Calendar next = Calendar.getInstance();
        next.setTime(startOfDay(due == null ? now : due));
        Date today = startOfDay(now);
        do {
            advance(next, frequency);
        } while (next.getTime().before(today));
        return next.getTime();
    }

    public static Due classify(Date due, Date now) {
        Date today = startOfDay(now);
        Date day = startOfDay(due);
        if (day.before(today)) return Due.OVERDUE;
        long days = daysBetween(today, day);
        if (days == 0) return Due.TODAY;
        if (days == 1) return Due.TOMORROW;
        if (days < 7) return Due.THIS_WEEK;
        return Due.LATER;
    }

    public static Date startOfDay(Date date) {
        Calendar c = Calendar.getInstance();
        c.setTime(date);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTime();
    }

    private static long daysBetween(Date startOfDayA, Date startOfDayB) {
        // Walk by calendar days so daylight-saving changes never skew the count.
        Calendar c = Calendar.getInstance();
        c.setTime(startOfDayA);
        long days = 0;
        while (c.getTime().before(startOfDayB) && days < 8) {
            c.add(Calendar.DAY_OF_YEAR, 1);
            days++;
        }
        return days;
    }

    private static void advance(Calendar c, String frequency) {
        if (DAILY.equals(frequency)) c.add(Calendar.DAY_OF_YEAR, 1);
        else if (WEEKLY.equals(frequency)) c.add(Calendar.WEEK_OF_YEAR, 1);
        else c.add(Calendar.MONTH, 1);
    }
}
