package com.example.co_live.model;

import java.util.Date;

public class Bill {
    private int billId;
    private int householdId;
    private String title;
    private String category;
    private double totalAmount;
    private Date dueDate;
    private int paidBy;
    private String splitType;
    private double shareAmount;
    private double amountPaid;
    private String status;

    public Bill() {
    }

    public Bill(int billId, int householdId, String title, String category, double totalAmount, Date dueDate, int paidBy, String splitType, double shareAmount, double amountPaid, String status) {
        this.billId = billId;
        this.householdId = householdId;
        this.title = title;
        this.category = category;
        this.totalAmount = totalAmount;
        this.dueDate = dueDate;
        this.paidBy = paidBy;
        this.splitType = splitType;
        this.shareAmount = shareAmount;
        this.amountPaid = amountPaid;
        this.status = status;
    }

    public int getBillId() {
        return billId;
    }

    public void setBillId(int billId) {
        this.billId = billId;
    }

    public int getHouseholdId() {
        return householdId;
    }

    public void setHouseholdId(int householdId) {
        this.householdId = householdId;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getCategory() {
        return category;
    }

    public void setCategory(String category) {
        this.category = category;
    }

    public double getTotalAmount() {
        return totalAmount;
    }

    public void setTotalAmount(double totalAmount) {
        this.totalAmount = totalAmount;
    }

    public Date getDueDate() {
        return dueDate;
    }

    public void setDueDate(Date dueDate) {
        this.dueDate = dueDate;
    }

    public int getPaidBy() {
        return paidBy;
    }

    public void setPaidBy(int paidBy) {
        this.paidBy = paidBy;
    }

    public String getSplitType() {
        return splitType;
    }

    public void setSplitType(String splitType) {
        this.splitType = splitType;
    }

    public double getShareAmount() {
        return shareAmount;
    }

    public void setShareAmount(double shareAmount) {
        this.shareAmount = shareAmount;
    }

    public double getAmountPaid() {
        return amountPaid;
    }

    public void setAmountPaid(double amountPaid) {
        this.amountPaid = amountPaid;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }
}

