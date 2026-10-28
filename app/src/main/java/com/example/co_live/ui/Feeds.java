package com.example.co_live.ui;

import com.example.co_live.model.Announcement;
import com.example.co_live.model.Chore;
import com.example.co_live.model.GroceryItem;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;

/**
 * The order each tab shows its lists in. SessionViewModel builds the models from Firestore and
 * hands them here; plain Java so the ordering rules are unit tested.
 */
public final class Feeds {
    private Feeds() {
    }

    /**
     * Open chores soonest first, then finished ones. A just-finished chore can briefly appear in
     * both snapshots; the finished copy wins.
     */
    public static List<Chore> chores(List<Chore> open, List<Chore> done) {
        List<Chore> list = new ArrayList<>(open);
        // The query itself is unordered so it needs no composite index.
        Collections.sort(list, (a, b) -> Long.compare(millis(a.getDueDate()), millis(b.getDueDate())));
        for (Chore finished : done) {
            if (!finished.isDone()) continue;
            list.removeIf(c -> c.getChoreId().equals(finished.getChoreId()));
            list.add(finished);
        }
        return list;
    }

    /** Pinned posts first, then newest first (UML: query(pinned first, newest first)). */
    public static List<Announcement> board(List<Announcement> posts) {
        List<Announcement> list = new ArrayList<>(posts);
        Collections.sort(list, (a, b) -> {
            if (a.isPinned() != b.isPinned()) return a.isPinned() ? -1 : 1;
            return Long.compare(millis(b.getCreatedAt()), millis(a.getCreatedAt()));
        });
        return list;
    }

    /** Items still to buy (oldest first, like a paper list), then recent purchases. */
    public static List<GroceryItem> groceries(List<GroceryItem> open, List<GroceryItem> bought) {
        List<GroceryItem> list = new ArrayList<>(open);
        Collections.sort(list, (a, b) -> Long.compare(millis(a.getCreatedAt()), millis(b.getCreatedAt())));
        for (GroceryItem item : bought) {
            if (!item.isPurchased()) continue;
            list.removeIf(g -> g.getItemId().equals(item.getItemId()));
            list.add(item);
        }
        return list;
    }

    /**
     * A just-written document has no server time yet, so it sorts as "latest": on top of a
     * newest-first list and at the bottom of an oldest-first one.
     */
    static long millis(Date date) {
        return date == null ? Long.MAX_VALUE : date.getTime();
    }
}
