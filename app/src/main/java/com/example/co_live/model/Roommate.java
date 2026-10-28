package com.example.co_live.model;

import java.util.Date;

/**
 * A user's membership in one household (UML "Roommate").
 * Stored at households/{householdId}/members/{userId}; ids are Firestore document ids.
 */
public class Roommate {
    public static final String ROLE_ADMIN = "admin";
    public static final String ROLE_MEMBER = "member";

    private String userId;
    private String householdId;
    private String displayName;
    private String email;
    private String role;
    private Date joinDate;
    private int chorePoints;
    // Owned by Payment/Billing; read-only here until that component writes it.
    private double balance;

    public Roommate() {
    }

    public Roommate(String userId, String householdId, String displayName, String email, String role,
            Date joinDate, int chorePoints, double balance) {
        this.userId = userId;
        this.householdId = householdId;
        this.displayName = displayName;
        this.email = email;
        this.role = role;
        this.joinDate = joinDate;
        this.chorePoints = chorePoints;
        this.balance = balance;
    }

    /** Best available name: profile name, then the part of the email before "@". */
    public String getLabel() {
        if (displayName != null && !displayName.trim().isEmpty()) return displayName.trim();
        if (email != null && email.contains("@")) return email.substring(0, email.indexOf('@'));
        return email == null || email.isEmpty() ? "Roommate" : email;
    }

    public String getFirstName() {
        String label = getLabel();
        int space = label.indexOf(' ');
        return space > 0 ? label.substring(0, space) : label;
    }

    public String getInitial() {
        String label = getLabel();
        return label.isEmpty() ? "?" : label.substring(0, 1).toUpperCase();
    }

    public boolean isAdmin() {
        return ROLE_ADMIN.equals(role);
    }

    public String getUserId() {
        return userId;
    }

    public void setUserId(String userId) {
        this.userId = userId;
    }

    public String getHouseholdId() {
        return householdId;
    }

    public void setHouseholdId(String householdId) {
        this.householdId = householdId;
    }

    public String getDisplayName() {
        return displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getRole() {
        return role;
    }

    public void setRole(String role) {
        this.role = role;
    }

    public Date getJoinDate() {
        return joinDate;
    }

    public void setJoinDate(Date joinDate) {
        this.joinDate = joinDate;
    }

    public int getChorePoints() {
        return chorePoints;
    }

    public void setChorePoints(int chorePoints) {
        this.chorePoints = chorePoints;
    }

    public double getBalance() {
        return balance;
    }

    public void setBalance(double balance) {
        this.balance = balance;
    }
}
