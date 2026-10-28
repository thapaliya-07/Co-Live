package com.example.co_live.ui;

import com.example.co_live.data.BillRepository;
import com.example.co_live.model.Announcement;
import com.example.co_live.model.Chore;
import com.example.co_live.model.GroceryItem;
import com.example.co_live.model.Roommate;
import com.google.firebase.firestore.DocumentSnapshot;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** Immutable snapshot of the signed-in user's household, shared by every tab. */
public final class HouseholdState {
    public enum Status { LOADING, NO_HOUSEHOLD, READY, ERROR }

    public final Status status;
    public final String myUid;
    public final String householdId;
    public final String name;
    public final String address;
    public final String inviteCode;
    public final String adminUid;
    public final List<Roommate> roommates;
    public final List<Chore> chores;
    /** Bill documents, newest first: every open bill plus recent settled ones. */
    public final List<DocumentSnapshot> bills;
    /** Payments other roommates sent me that I still need to confirm or reject. */
    public final int paymentsToConfirm;
    /** The house board, pinned first and then newest first. */
    public final List<Announcement> announcements;
    /** Items to buy (oldest first), then recent purchases (newest first). */
    public final List<GroceryItem> groceries;
    public final boolean offline;
    /** True when bills, groceries or the board could not be loaded; they show as empty. */
    public final boolean partial;

    HouseholdState(Status status, String myUid, String householdId, String name, String address, String inviteCode,
            String adminUid, List<Roommate> roommates, List<Chore> chores, List<DocumentSnapshot> bills,
            int paymentsToConfirm, List<Announcement> announcements, List<GroceryItem> groceries, boolean offline,
            boolean partial) {
        this.status = status;
        this.myUid = myUid;
        this.householdId = householdId;
        this.name = name;
        this.address = address;
        this.inviteCode = inviteCode;
        this.adminUid = adminUid;
        this.roommates = Collections.unmodifiableList(new ArrayList<>(roommates));
        this.chores = Collections.unmodifiableList(new ArrayList<>(chores));
        this.bills = Collections.unmodifiableList(new ArrayList<>(bills));
        this.paymentsToConfirm = paymentsToConfirm;
        this.announcements = Collections.unmodifiableList(new ArrayList<>(announcements));
        this.groceries = Collections.unmodifiableList(new ArrayList<>(groceries));
        this.offline = offline;
        this.partial = partial;
    }

    static HouseholdState of(Status status, String myUid) {
        return new HouseholdState(status, myUid, null, null, null, null, null,
                Collections.<Roommate>emptyList(), Collections.<Chore>emptyList(),
                Collections.<DocumentSnapshot>emptyList(), 0, Collections.<Announcement>emptyList(),
                Collections.<GroceryItem>emptyList(), false, false);
    }

    public boolean isReady() {
        return status == Status.READY;
    }

    public boolean amAdmin() {
        return myUid != null && myUid.equals(adminUid);
    }

    public Roommate me() {
        return roommate(myUid);
    }

    public Roommate roommate(String uid) {
        if (uid == null) return null;
        for (Roommate r : roommates) if (uid.equals(r.getUserId())) return r;
        return null;
    }

    public List<String> memberUids() {
        List<String> uids = new ArrayList<>();
        for (Roommate r : roommates) uids.add(r.getUserId());
        return uids;
    }

    /** True when the chore has nobody, or its roommate has left: anyone may take it. */
    public boolean isUpForGrabs(Chore chore) {
        return !chore.isDone() && roommate(chore.getAssignedTo()) == null;
    }

    public boolean canComplete(Chore chore) {
        return !chore.isDone() && (isUpForGrabs(chore) || (myUid != null && myUid.equals(chore.getAssignedTo())));
    }

    public boolean canDelete(Chore chore) {
        return amAdmin() || (myUid != null && myUid.equals(chore.getCreatedBy()));
    }

    public List<Chore> openChoresFor(String uid) {
        List<Chore> result = new ArrayList<>();
        for (Chore c : chores) if (!c.isDone() && uid != null && uid.equals(c.getAssignedTo())) result.add(c);
        return result;
    }

    public List<Chore> openChores() {
        List<Chore> result = new ArrayList<>();
        for (Chore c : chores) if (!c.isDone()) result.add(c);
        return result;
    }

    public List<Chore> doneChores() {
        List<Chore> result = new ArrayList<>();
        for (Chore c : chores) if (c.isDone()) result.add(c);
        // Most recently finished first.
        Collections.sort(result, (a, b) -> {
            long x = a.getCompletedAt() == null ? Long.MAX_VALUE : a.getCompletedAt().getTime();
            long y = b.getCompletedAt() == null ? Long.MAX_VALUE : b.getCompletedAt().getTime();
            return Long.compare(y, x);
        });
        return result;
    }

    public int topPoints() {
        int top = 0;
        for (Roommate r : roommates) top = Math.max(top, r.getChorePoints());
        return top;
    }

    // ---------- Bills ----------

    /** What I still owe on open bills, in cents. Pending payments count until confirmed. */
    public long iOweCents() {
        long total = 0;
        for (DocumentSnapshot bill : bills) {
            if (!BillRepository.OPEN.equals(bill.getString("status")) || isMine(bill)) continue;
            total += BillRepository.remaining(BillRepository.share(bill, myUid));
        }
        return total;
    }

    /** What roommates still owe me on bills I paid, in cents. */
    public long owedToMeCents() {
        long total = 0;
        for (DocumentSnapshot bill : bills) {
            if (!BillRepository.OPEN.equals(bill.getString("status")) || !isMine(bill)) continue;
            total += owedOn(bill);
        }
        return total;
    }

    /** My position on one bill: negative when I owe, positive when I am owed. */
    public long myPositionCents(DocumentSnapshot bill) {
        return isMine(bill) ? owedOn(bill) : -BillRepository.remaining(BillRepository.share(bill, myUid));
    }

    private long owedOn(DocumentSnapshot bill) {
        long total = 0;
        for (Map.Entry<String, Object> entry : BillRepository.shares(bill).entrySet()) {
            if (!entry.getKey().equals(myUid)) total += BillRepository.remaining(BillRepository.asMap(entry.getValue()));
        }
        return total;
    }

    private boolean isMine(DocumentSnapshot bill) {
        return myUid != null && myUid.equals(bill.getString("paidBy"));
    }

    // ---------- Board ----------

    public boolean canEdit(Announcement post) {
        return myUid != null && myUid.equals(post.getPostedBy());
    }

    /** The author or the admin may pin and delete; only the author edits the words. */
    public boolean canModerate(Announcement post) {
        return canEdit(post) || amAdmin();
    }

    public Announcement announcement(String id) {
        for (Announcement a : announcements) if (a.getAnnouncementId().equals(id)) return a;
        return null;
    }

    // ---------- Groceries ----------

    public GroceryItem grocery(String id) {
        for (GroceryItem g : groceries) if (g.getItemId().equals(id)) return g;
        return null;
    }

    public List<GroceryItem> toBuy() {
        List<GroceryItem> result = new ArrayList<>();
        for (GroceryItem g : groceries) if (!g.isPurchased()) result.add(g);
        return result;
    }

    public List<GroceryItem> myCart() {
        List<GroceryItem> result = new ArrayList<>();
        for (GroceryItem g : groceries) if (g.isClaimed() && myUid != null && myUid.equals(g.getClaimedBy())) result.add(g);
        return result;
    }

    public List<GroceryItem> bought() {
        List<GroceryItem> result = new ArrayList<>();
        for (GroceryItem g : groceries) if (g.isPurchased()) result.add(g);
        return result;
    }

    /** Someone else is buying it, and they still live here. */
    public boolean claimedByOther(GroceryItem item) {
        return item.isClaimed() && roommate(item.getClaimedBy()) != null
                && (myUid == null || !myUid.equals(item.getClaimedBy()));
    }
}
