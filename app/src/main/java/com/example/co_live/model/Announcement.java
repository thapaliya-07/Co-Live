package com.example.co_live.model;

import java.util.Date;

/**
 * A post on the house board (UML "Announcement").
 * Stored at households/{householdId}/announcements/{announcementId}; ids are Firestore document ids.
 */
public class Announcement {
    public static final int MAX_MESSAGE = 500;

    private String announcementId;
    private String householdId;
    private String postedBy;
    private String message;
    private Date createdAt;
    private Date editedAt;
    private boolean isPinned;

    public Announcement() {
    }

    public Announcement(String announcementId, String householdId, String postedBy, String message, Date createdAt,
            boolean isPinned) {
        this.announcementId = announcementId;
        this.householdId = householdId;
        this.postedBy = postedBy;
        this.message = message;
        this.createdAt = createdAt;
        this.isPinned = isPinned;
    }

    /** UML validateMessage(): something to say, and not an essay. */
    public static boolean isValidMessage(String message) {
        return message != null && !message.trim().isEmpty() && message.trim().length() <= MAX_MESSAGE;
    }

    public boolean isEdited() {
        return editedAt != null;
    }

    public String getAnnouncementId() {
        return announcementId;
    }

    public void setAnnouncementId(String announcementId) {
        this.announcementId = announcementId;
    }

    public String getHouseholdId() {
        return householdId;
    }

    public void setHouseholdId(String householdId) {
        this.householdId = householdId;
    }

    public String getPostedBy() {
        return postedBy;
    }

    public void setPostedBy(String postedBy) {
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

    public Date getEditedAt() {
        return editedAt;
    }

    public void setEditedAt(Date editedAt) {
        this.editedAt = editedAt;
    }

    public boolean isPinned() {
        return isPinned;
    }

    public void setPinned(boolean isPinned) {
        this.isPinned = isPinned;
    }
}
