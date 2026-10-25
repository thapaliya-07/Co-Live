package com.example.co_live;

import android.os.Bundle;
import android.widget.LinearLayout;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.QuerySnapshot;
import com.example.co_live.data.BillRepository;
import com.example.co_live.data.BillSplitter;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.List;

/**
 * Payment.viewHistory(): payments the user made or received. Payments waiting for
 * this user's confirmation are listed first with Confirm and Reject buttons.
 * With EXTRA_BILL only that bill's payments are shown.
 */
public class PaymentsActivity extends BillBaseActivity {
    private String householdId;
    private String billId;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (isFinishing()) return;
        householdId = getIntent().getStringExtra(EXTRA_HOUSEHOLD);
        billId = getIntent().getStringExtra(EXTRA_BILL);
        if (householdId == null) {
            finish();
            return;
        }
        configureWindow(R.layout.activity_payments);
        findViewById(R.id.householdBack).setOnClickListener(view -> finish());
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (isFinishing() || auth.getCurrentUser() == null) return;
        // Small per-household collection: filter and sort here to avoid composite indexes.
        bills.payments(householdId).addSnapshotListener(this, (snapshot, error) -> {
            if (error != null) {
                showFailure(error);
            } else if (snapshot != null) {
                render(snapshot);
            }
        });
    }

    private void render(QuerySnapshot snapshot) {
        List<DocumentSnapshot> payments = new ArrayList<>();
        for (DocumentSnapshot payment : snapshot.getDocuments()) {
            boolean mine = uid().equals(payment.getString("payerId")) || uid().equals(payment.getString("payeeId"));
            if (mine && (billId == null || billId.equals(payment.getString("billId")))) payments.add(payment);
        }
        payments.sort((a, b) -> {
            int waiting = Boolean.compare(awaitingMe(b), awaitingMe(a));
            return waiting != 0 ? waiting : Long.compare(millis(b), millis(a));
        });
        LinearLayout list = findViewById(R.id.paymentList);
        list.removeAllViews();
        showEmptyText(findViewById(R.id.paymentEmpty), payments.isEmpty());
        for (DocumentSnapshot payment : payments) {
            boolean sent = uid().equals(payment.getString("payerId"));
            String amount = BillSplitter.format(BillRepository.cents(payment.getData(), "amountCents"));
            String direction = sent ? getString(R.string.payment_sent, amount, payment.getString("payeeEmail"))
                    : getString(R.string.payment_received, amount, payment.getString("payerEmail"));
            MaterialCardView card = addCard(list, getString(R.string.payment_row, direction,
                    payment.getString("billTitle"), formatDateTime(payment.getTimestamp("paymentDate")),
                    statusLabel(payment.getString("status"))));
            if (awaitingMe(payment)) addDecisionButtons(cardBody(card), payment, amount);
        }
    }

    private boolean awaitingMe(DocumentSnapshot payment) {
        return BillRepository.PENDING.equals(payment.getString("status"))
                && uid().equals(payment.getString("payeeId"));
    }

    private void addDecisionButtons(LinearLayout body, DocumentSnapshot payment, String amount) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(8), 0, 0);
        MaterialButton confirm = new MaterialButton(this);
        confirm.setText(R.string.payment_confirm);
        MaterialButton reject = new MaterialButton(this, null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle);
        reject.setText(R.string.payment_reject);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1);
        params.setMarginEnd(dp(8));
        row.addView(confirm, params);
        row.addView(reject, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        body.addView(row);
        confirm.setEnabled(!busy());
        reject.setEnabled(!busy());
        confirm.setOnClickListener(view -> confirmDecision(payment, amount, true));
        reject.setOnClickListener(view -> confirmDecision(payment, amount, false));
    }

    private void confirmDecision(DocumentSnapshot payment, String amount, boolean confirm) {
        if (busy()) return;
        new MaterialAlertDialogBuilder(this)
                .setTitle(confirm ? R.string.payment_confirm : R.string.payment_reject)
                .setMessage(getString(confirm ? R.string.payment_confirm_message : R.string.payment_reject_message,
                        amount, payment.getString("payerEmail")))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(confirm ? R.string.payment_confirm : R.string.payment_reject, (dialog, which) -> {
                    if (busy()) return;
                    submit(confirm ? bills.confirmPayment(householdId, payment.getId())
                            : bills.rejectPayment(householdId, payment.getId()));
                }).show();
    }

    private String statusLabel(String status) {
        if (BillRepository.CONFIRMED.equals(status)) return getString(R.string.payment_status_confirmed);
        if (BillRepository.REJECTED.equals(status)) return getString(R.string.payment_status_rejected);
        return getString(R.string.payment_status_pending);
    }

    private static long millis(DocumentSnapshot payment) {
        Timestamp date = payment.getTimestamp("paymentDate");
        // A just-written payment has no server time yet; keep it at the top.
        return date == null ? Long.MAX_VALUE : date.toDate().getTime();
    }

    private static String formatDateTime(Timestamp date) {
        return date == null ? "" : DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                .format(date.toDate());
    }
}
