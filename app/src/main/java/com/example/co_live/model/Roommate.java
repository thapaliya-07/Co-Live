package com.example.co_live.model;

import java.util.Date;

public class Roommate {
    private int roommateId;
    private int userId;
    private int householdId;
    private String role;
    private Date joinDate;
    private int chorePoints;
    private double balance;

    public Roommate() {
    }

    public Roommate(int roommateId, int userId, int householdId, String role, Date joinDate, int chorePoints, double balance) {
        this.roommateId = roommateId;
        this.userId = userId;
        this.householdId = householdId;
        this.role = role;
        this.joinDate = joinDate;
        this.chorePoints = chorePoints;
        this.balance = balance;
    }

    public int getRoommateId() {
        return roommateId;
    }

    public void setRoommateId(int roommateId) {
        this.roommateId = roommateId;
    }

    public int getUserId() {
        return userId;
    }

    public void setUserId(int userId) {
        this.userId = userId;
    }

    public int getHouseholdId() {
        return householdId;
    }

    public void setHouseholdId(int householdId) {
        this.householdId = householdId;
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

