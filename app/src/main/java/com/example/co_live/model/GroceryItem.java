package com.example.co_live.model;

import java.util.Date;

/**
 * One line on the shared shopping list (UML "Grocery Item").
 * Stored at households/{householdId}/groceries/{itemId}; ids are Firestore document ids.
 *
 * States follow the UML state diagram: needed (Added to List) -> claimed -> purchased.
 * A purchased shared item with a billId is "Added to Bill"; anything else purchased is archived.
 */
public class GroceryItem {
    public static final String STATUS_NEEDED = "needed";
    public static final String STATUS_CLAIMED = "claimed";
    public static final String STATUS_PURCHASED = "purchased";
    public static final int MAX_NAME = 60;
    public static final int MAX_QUANTITY = 99;

    private String itemId;
    private String householdId;
    private String name;
    private int quantity;
    private long priceCents;
    private boolean shared;
    private String addedBy;
    private String claimedBy;
    private String purchasedBy;
    private String status;
    private String billId;
    private Date createdAt;
    private Date purchasedAt;

    public GroceryItem() {
    }

    public GroceryItem(String itemId, String householdId, String name, int quantity, boolean shared, String addedBy,
            String status) {
        this.itemId = itemId;
        this.householdId = householdId;
        this.name = name;
        this.quantity = quantity;
        this.shared = shared;
        this.addedBy = addedBy;
        this.status = status;
    }

    public boolean isPurchased() {
        return STATUS_PURCHASED.equals(status);
    }

    public boolean isClaimed() {
        return STATUS_CLAIMED.equals(status);
    }

    public boolean isOnBill() {
        return isPurchased() && billId != null;
    }

    public String getItemId() {
        return itemId;
    }

    public void setItemId(String itemId) {
        this.itemId = itemId;
    }

    public String getHouseholdId() {
        return householdId;
    }

    public void setHouseholdId(String householdId) {
        this.householdId = householdId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public int getQuantity() {
        return quantity;
    }

    public void setQuantity(int quantity) {
        this.quantity = quantity;
    }

    public long getPriceCents() {
        return priceCents;
    }

    public void setPriceCents(long priceCents) {
        this.priceCents = priceCents;
    }

    public boolean isShared() {
        return shared;
    }

    public void setShared(boolean shared) {
        this.shared = shared;
    }

    public String getAddedBy() {
        return addedBy;
    }

    public void setAddedBy(String addedBy) {
        this.addedBy = addedBy;
    }

    public String getClaimedBy() {
        return claimedBy;
    }

    public void setClaimedBy(String claimedBy) {
        this.claimedBy = claimedBy;
    }

    public String getPurchasedBy() {
        return purchasedBy;
    }

    public void setPurchasedBy(String purchasedBy) {
        this.purchasedBy = purchasedBy;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getBillId() {
        return billId;
    }

    public void setBillId(String billId) {
        this.billId = billId;
    }

    public Date getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Date createdAt) {
        this.createdAt = createdAt;
    }

    public Date getPurchasedAt() {
        return purchasedAt;
    }

    public void setPurchasedAt(Date purchasedAt) {
        this.purchasedAt = purchasedAt;
    }
}
