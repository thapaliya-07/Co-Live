package com.example.co_live.model;

import java.util.Date;

public class Household {
    private int householdId;
    private String name;
    private String address;
    private String inviteCode;
    private int memberCount;
    private Date createdDate;

    public Household() {
    }

    public Household(int householdId, String name, String address, String inviteCode, int memberCount, Date createdDate) {
        this.householdId = householdId;
        this.name = name;
        this.address = address;
        this.inviteCode = inviteCode;
        this.memberCount = memberCount;
        this.createdDate = createdDate;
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

    public String getAddress() {
        return address;
    }

    public void setAddress(String address) {
        this.address = address;
    }

    public String getInviteCode() {
        return inviteCode;
    }

    public void setInviteCode(String inviteCode) {
        this.inviteCode = inviteCode;
    }

    public int getMemberCount() {
        return memberCount;
    }

    public void setMemberCount(int memberCount) {
        this.memberCount = memberCount;
    }

    public Date getCreatedDate() {
        return createdDate;
    }

    public void setCreatedDate(Date createdDate) {
        this.createdDate = createdDate;
    }
}

