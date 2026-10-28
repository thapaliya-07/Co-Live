package com.example.co_live.model;

import com.example.co_live.chore.ChoreScheduler;
import java.util.Date;

/**
 * A household task (UML "Chore"). Stored at households/{householdId}/chores/{choreId}.
 * {@code assignedTo} is a user id, or null while nobody can take it.
 */
public class Chore {
    public static final String STATUS_PENDING = "pending";
    public static final String STATUS_UNASSIGNED = "unassigned";
    public static final String STATUS_DONE = "done";

    private String choreId;
    private String householdId;
    private String assignedTo;
    private String title;
    private String description;
    private Date dueDate;
    private String frequency;
    private int points;
    private String status;
    private String createdBy;
    private String completedBy;
    private Date completedAt;

    public Chore() {
    }

    public Chore(String choreId, String householdId, String assignedTo, String title, String description,
            Date dueDate, String frequency, int points, String status) {
        this.choreId = choreId;
        this.householdId = householdId;
        this.assignedTo = assignedTo;
        this.title = title;
        this.description = description;
        this.dueDate = dueDate;
        this.frequency = frequency;
        this.points = points;
        this.status = status;
    }

    public boolean isDone() {
        return STATUS_DONE.equals(status);
    }

    public boolean isRecurring() {
        return ChoreScheduler.isRecurring(frequency);
    }

    public boolean isOverdue(Date now) {
        return !isDone() && dueDate != null && ChoreScheduler.classify(dueDate, now) == ChoreScheduler.Due.OVERDUE;
    }

    public String getChoreId() {
        return choreId;
    }

    public void setChoreId(String choreId) {
        this.choreId = choreId;
    }

    public String getHouseholdId() {
        return householdId;
    }

    public void setHouseholdId(String householdId) {
        this.householdId = householdId;
    }

    public String getAssignedTo() {
        return assignedTo;
    }

    public void setAssignedTo(String assignedTo) {
        this.assignedTo = assignedTo;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public Date getDueDate() {
        return dueDate;
    }

    public void setDueDate(Date dueDate) {
        this.dueDate = dueDate;
    }

    public String getFrequency() {
        return frequency;
    }

    public void setFrequency(String frequency) {
        this.frequency = frequency;
    }

    public int getPoints() {
        return points;
    }

    public void setPoints(int points) {
        this.points = points;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(String createdBy) {
        this.createdBy = createdBy;
    }

    public String getCompletedBy() {
        return completedBy;
    }

    public void setCompletedBy(String completedBy) {
        this.completedBy = completedBy;
    }

    public Date getCompletedAt() {
        return completedAt;
    }

    public void setCompletedAt(Date completedAt) {
        this.completedAt = completedAt;
    }
}
