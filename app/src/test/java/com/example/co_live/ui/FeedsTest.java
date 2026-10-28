package com.example.co_live.ui;

import static org.junit.Assert.assertEquals;

import com.example.co_live.model.Announcement;
import com.example.co_live.model.Chore;
import com.example.co_live.model.GroceryItem;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import org.junit.Test;

public class FeedsTest {
    private static Chore chore(String id, Long due, String status) {
        return new Chore(id, "H", "a", id, "", due == null ? null : new Date(due), "once", 1, status);
    }

    private static Announcement post(String id, Long created, boolean pinned) {
        return new Announcement(id, "H", "a", id, created == null ? null : new Date(created), pinned);
    }

    private static GroceryItem item(String id, Long created, String status) {
        GroceryItem item = new GroceryItem(id, "H", id, 1, true, "a", status);
        item.setCreatedAt(created == null ? null : new Date(created));
        return item;
    }

    private static List<String> choreIds(List<Chore> chores) {
        List<String> ids = new ArrayList<>();
        for (Chore c : chores) ids.add(c.getChoreId());
        return ids;
    }

    private static List<String> postIds(List<Announcement> posts) {
        List<String> ids = new ArrayList<>();
        for (Announcement a : posts) ids.add(a.getAnnouncementId());
        return ids;
    }

    private static List<String> itemIds(List<GroceryItem> items) {
        List<String> ids = new ArrayList<>();
        for (GroceryItem g : items) ids.add(g.getItemId());
        return ids;
    }

    @Test
    public void chores_soonestFirstThenFinished() {
        List<Chore> open = Arrays.asList(chore("later", 300L, Chore.STATUS_PENDING), chore("soon", 100L, Chore.STATUS_PENDING),
                chore("nodate", null, Chore.STATUS_UNASSIGNED));
        List<Chore> done = Collections.singletonList(chore("done", 50L, Chore.STATUS_DONE));
        assertEquals(Arrays.asList("soon", "later", "nodate", "done"), choreIds(Feeds.chores(open, done)));
    }

    @Test
    public void chores_justFinishedShowsOnceAsDone() {
        List<Chore> open = Arrays.asList(chore("x", 100L, Chore.STATUS_PENDING), chore("y", 200L, Chore.STATUS_PENDING));
        List<Chore> done = Collections.singletonList(chore("x", 100L, Chore.STATUS_DONE));
        List<Chore> merged = Feeds.chores(open, done);
        assertEquals(Arrays.asList("y", "x"), choreIds(merged));
        assertEquals(Chore.STATUS_DONE, merged.get(1).getStatus());
    }

    @Test
    public void chores_doneFeedIgnoresOpenCopies() {
        List<Chore> done = Collections.singletonList(chore("x", 100L, Chore.STATUS_PENDING));
        assertEquals(Collections.<String>emptyList(), choreIds(Feeds.chores(Collections.<Chore>emptyList(), done)));
    }

    @Test
    public void board_pinnedFirstThenNewest() {
        List<Announcement> posts = Arrays.asList(post("old", 100L, false), post("new", 300L, false),
                post("pinnedOld", 50L, true), post("pinnedNew", 200L, true));
        assertEquals(Arrays.asList("pinnedNew", "pinnedOld", "new", "old"), postIds(Feeds.board(posts)));
    }

    @Test
    public void board_justPostedSitsOnTop() {
        List<Announcement> posts = Arrays.asList(post("old", 100L, false), post("sending", null, false));
        assertEquals(Arrays.asList("sending", "old"), postIds(Feeds.board(posts)));
    }

    @Test
    public void groceries_oldestFirstLikeAPaperList() {
        List<GroceryItem> open = Arrays.asList(item("milk", 200L, GroceryItem.STATUS_NEEDED),
                item("adding", null, GroceryItem.STATUS_NEEDED), item("eggs", 100L, GroceryItem.STATUS_CLAIMED));
        List<GroceryItem> bought = Collections.singletonList(item("soap", 10L, GroceryItem.STATUS_PURCHASED));
        assertEquals(Arrays.asList("eggs", "milk", "adding", "soap"), itemIds(Feeds.groceries(open, bought)));
    }

    @Test
    public void groceries_justBoughtShowsOnceAsBought() {
        List<GroceryItem> open = Collections.singletonList(item("milk", 100L, GroceryItem.STATUS_CLAIMED));
        List<GroceryItem> bought = Collections.singletonList(item("milk", 100L, GroceryItem.STATUS_PURCHASED));
        List<GroceryItem> merged = Feeds.groceries(open, bought);
        assertEquals(1, merged.size());
        assertEquals(GroceryItem.STATUS_PURCHASED, merged.get(0).getStatus());
    }

    @Test
    public void inputListsAreNotChanged() {
        List<Announcement> posts = new ArrayList<>(Arrays.asList(post("a", 1L, false), post("b", 2L, false)));
        Feeds.board(posts);
        assertEquals(Arrays.asList("a", "b"), postIds(posts));
    }
}
