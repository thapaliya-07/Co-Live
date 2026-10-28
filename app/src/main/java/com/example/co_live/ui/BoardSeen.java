package com.example.co_live.ui;

import android.content.Context;
import android.content.SharedPreferences;
import com.example.co_live.model.Announcement;
import java.util.List;

/**
 * Remembers, on this phone, the newest board post the user has seen, so new posts from roommates
 * get a "New" tag and a dot on the Home tab (UML notifyMembers, without needing a server).
 */
public final class BoardSeen {
    private static final String PREFS = "board";
    private static final long NEVER = -1;

    private BoardSeen() {
    }

    /** Posts after this time are new to the user. On a first visit nothing counts as new. */
    public static long seenUpTo(Context context, String householdId) {
        long seen = householdId == null ? NEVER : prefs(context).getLong(householdId, NEVER);
        return seen == NEVER ? Long.MAX_VALUE : seen;
    }

    public static void markSeen(Context context, String householdId, List<Announcement> posts) {
        if (householdId == null) return;
        long newest = Math.max(0, prefs(context).getLong(householdId, NEVER));
        for (Announcement post : posts) {
            if (post.getCreatedAt() != null) newest = Math.max(newest, post.getCreatedAt().getTime());
        }
        prefs(context).edit().putLong(householdId, newest).apply();
    }

    public static int unseen(Context context, HouseholdState state) {
        if (!state.isReady()) return 0;
        if (prefs(context).getLong(state.householdId, NEVER) == NEVER) {
            // Just joined: the existing posts are old news, not a pile of notifications.
            markSeen(context, state.householdId, state.announcements);
            return 0;
        }
        long seen = seenUpTo(context, state.householdId);
        int count = 0;
        for (Announcement post : state.announcements) {
            if (post.getCreatedAt() != null && post.getCreatedAt().getTime() > seen
                    && !state.myUid.equals(post.getPostedBy())) count++;
        }
        return count;
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
