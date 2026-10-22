package com.example.co_live.model;

import java.util.Date;

public class Payment {
    private int paymentId;
    private int billId;
    private int payerId;
    private int payeeId;
    private double amount;
    private Date paymentDate;
    private String status;

    public Payment() {
    }

    public Payment(int paymentId, int billId, int payerId, int payeeId, double amount, Date paymentDate, String status) {
        this.paymentId = paymentId;
        this.billId = billId;
        this.payerId = payerId;
        this.payeeId = payeeId;
        this.amount = amount;
        this.paymentDate = paymentDate;
        this.status = status;
    }

    public int getPaymentId() {
        return paymentId;
    }

    public void setPaymentId(int paymentId) {
        this.paymentId = paymentId;
    }

    public int getBillId() {
        return billId;
    }

    public void setBillId(int billId) {
        this.billId = billId;
    }

    public int getPayerId() {
        return payerId;
    }

    public void setPayerId(int payerId) {
        this.payerId = payerId;
    }

    public int getPayeeId() {
        return payeeId;
    }

    public void setPayeeId(int payeeId) {
        this.payeeId = payeeId;
    }

    public double getAmount() {
        return amount;
    }

    public void setAmount(double amount) {
        this.amount = amount;
    }

    public Date getPaymentDate() {
        return paymentDate;
    }

    public void setPaymentDate(Date paymentDate) {
        this.paymentDate = paymentDate;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }
}

