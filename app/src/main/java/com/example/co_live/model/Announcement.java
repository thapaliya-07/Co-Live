package com.example.co_live.model;

import java.util.Date;

public class Announcement {
    private int announcementId;
    private int householdId;
    private int postedBy;
    private String message;
    private Date createdAt;
    private boolean isPinned;

    public Announcement() {
    }

    public Announcement(int announcementId, int householdId, int postedBy, String message, Date createdAt, boolean isPinned) {
        this.announcementId = announcementId;
        this.householdId = householdId;
        this.postedBy = postedBy;
        this.message = message;
        this.createdAt = createdAt;
        this.isPinned = isPinned;
    }

    public int getAnnouncementId() {
        return announcementId;
    }

    public void setAnnouncementId(int announcementId) {
        this.announcementId = announcementId;
    }

    public int getHouseholdId() {
        return householdId;
    }

    public void setHouseholdId(int householdId) {
        this.householdId = householdId;
    }

    public int getPostedBy() {
        return postedBy;
    }

    public void setPostedBy(int postedBy) {
        this.postedBy = postedBy;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public Date getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Date createdAt) {
        this.createdAt = createdAt;
    }

    public boolean isPinned() {
        return isPinned;
    }

    public void setPinned(boolean isPinned) {
        this.isPinned = isPinned;
    }
}

