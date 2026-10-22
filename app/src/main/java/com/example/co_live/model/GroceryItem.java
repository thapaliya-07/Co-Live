package com.example.co_live.model;

public class GroceryItem {
    private int itemId;
    private int householdId;
    private String name;
    private int quantity;
    private double price;
    private int addedBy;
    private int purchasedBy;
    private boolean isPurchased;

    public GroceryItem() {
    }

    public GroceryItem(int itemId, int householdId, String name, int quantity, double price, int addedBy, int purchasedBy, boolean isPurchased) {
        this.itemId = itemId;
        this.householdId = householdId;
        this.name = name;
        this.quantity = quantity;
        this.price = price;
        this.addedBy = addedBy;
        this.purchasedBy = purchasedBy;
        this.isPurchased = isPurchased;
    }

    public int getItemId() {
        return itemId;
    }

    public void setItemId(int itemId) {
        this.itemId = itemId;
    }

    public int getHouseholdId() {
        return householdId;
    }

    public void setHouseholdId(int householdId) {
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

    public double getPrice() {
        return price;
    }

    public void setPrice(double price) {
        this.price = price;
    }

    public int getAddedBy() {
        return addedBy;
    }

    public void setAddedBy(int addedBy) {
        this.addedBy = addedBy;
    }

    public int getPurchasedBy() {
        return purchasedBy;
    }

    public void setPurchasedBy(int purchasedBy) {
        this.purchasedBy = purchasedBy;
    }

    public boolean isPurchased() {
        return isPurchased;
    }

    public void setPurchased(boolean isPurchased) {
        this.isPurchased = isPurchased;
    }
}

