package com.example.co_live.data;

import com.example.co_live.model.GroceryItem;

/**
 * Form checks shared by every screen. The limits match firestore.rules, so anything the app lets
 * through is also accepted by the server. Plain Java so it is unit tested. Inputs are expected to
 * be trimmed already, as the screens do.
 */
public final class Validation {
    public static final int MAX_FULL_NAME = 60;
    public static final int MAX_PHONE = 30;
    public static final int MIN_PASSWORD = 8;
    public static final int MAX_HOUSEHOLD_NAME = 100;
    public static final int MAX_ADDRESS = 300;
    public static final int MAX_BILL_TITLE = 100;
    public static final int MAX_BILL_CATEGORY = 50;

    private Validation() {
    }

    public static boolean fullName(String name) {
        return fits(name, MAX_FULL_NAME);
    }

    /** Length only; the screen also checks the format with Android's phone pattern. */
    public static boolean phoneLength(String phone) {
        return fits(phone, MAX_PHONE);
    }

    /** Sign-up only. Signing in leaves it to Firebase to say whether a password is right. */
    public static boolean password(String password) {
        return password != null && password.length() >= MIN_PASSWORD;
    }

    public static boolean householdName(String name) {
        return fits(name, MAX_HOUSEHOLD_NAME);
    }

    public static boolean address(String address) {
        return fits(address, MAX_ADDRESS);
    }

    public static boolean billTitle(String title) {
        return fits(title, MAX_BILL_TITLE);
    }

    public static boolean billCategory(String category) {
        return fits(category, MAX_BILL_CATEGORY);
    }

    public static boolean choreTitle(String title) {
        return fits(title, ChoreRepository.MAX_TITLE);
    }

    public static boolean groceryName(String name) {
        return fits(name, GroceryItem.MAX_NAME);
    }

    /** Keeps a grocery quantity between 1 and the most the rules allow. */
    public static int clampQuantity(int quantity) {
        return Math.max(1, Math.min(GroceryItem.MAX_QUANTITY, quantity));
    }

    /** Not empty and no longer than {@code max} characters. */
    private static boolean fits(String value, int max) {
        return value != null && !value.isEmpty() && value.length() <= max;
    }
}
