package com.example.co_live;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.google.android.material.card.MaterialCardView;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.QuerySnapshot;
import com.example.co_live.data.BillRepository;
import com.example.co_live.data.BillSplitter;
import java.util.Map;

/** Lists the household's bills with what the user owes or is owed on each. */
public class BillsActivity extends BillBaseActivity {
    private String householdId;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (isFinishing()) return;
        configureWindow(R.layout.activity_bills);
        findViewById(R.id.addBillButton).setOnClickListener(view -> open(AddBillActivity.class));
        findViewById(R.id.paymentsButton).setOnClickListener(view -> open(PaymentsActivity.class));
        findViewById(R.id.householdBack).setOnClickListener(view -> finish());
        findViewById(R.id.householdRetry).setOnClickListener(view -> load());
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (!isFinishing() && auth.getCurrentUser() != null) load();
    }

    private void load() {
        setActionsEnabled(false);
        showError("");
        findViewById(R.id.householdRetry).setVisibility(View.GONE);
        bills.currentHouseholdId().addOnCompleteListener(this, task -> {
            if (isFinishing()) return;
            if (!task.isSuccessful()) {
                showFailure(task.getException());
                findViewById(R.id.householdRetry).setVisibility(View.VISIBLE);
                return;
            }
            householdId = task.getResult();
            setActionsEnabled(true);
            // Activity-scoped listener: removed automatically in onStop.
            bills.bills(householdId).orderBy("createdAt", Query.Direction.DESCENDING)
                    .addSnapshotListener(this, (snapshot, error) -> {
                        if (error != null) {
                            showFailure(error);
                            findViewById(R.id.householdRetry).setVisibility(View.VISIBLE);
                        } else if (snapshot != null) {
                            render(snapshot);
                        }
                    });
        });
    }

    private void render(QuerySnapshot snapshot) {
        LinearLayout list = findViewById(R.id.billList);
        list.removeAllViews();
        showEmptyText(findViewById(R.id.billEmpty), snapshot.isEmpty());
        long owe = 0;
        long owed = 0;
        for (DocumentSnapshot bill : snapshot.getDocuments()) {
            boolean payer = uid().equals(bill.getString("paidBy"));
            long mine = 0;
            if (payer) {
                for (Map.Entry<String, Object> entry : BillRepository.shares(bill).entrySet()) {
                    if (!entry.getKey().equals(uid())) mine += remaining(asMap(entry.getValue()));
                }
                owed += mine;
            } else {
                mine = remaining(BillRepository.share(bill, uid()));
                owe += mine;
            }
            String position = mine == 0 ? getString(R.string.bill_all_square)
                    : getString(payer ? R.string.bill_you_are_owed : R.string.bill_you_owe, BillSplitter.format(mine));
            MaterialCardView card = addCard(list, getString(R.string.bill_row,
                    bill.getString("title"), BillSplitter.format(BillRepository.cents(bill.getData(), "totalCents")),
                    bill.getString("category"), formatDate(bill.getTimestamp("dueDate")),
                    statusLabel(bill.getString("status")), position));
            card.setOnClickListener(view -> startActivity(new Intent(this, BillDetailActivity.class)
                    .putExtra(EXTRA_HOUSEHOLD, householdId).putExtra(EXTRA_BILL, bill.getId())));
        }
        ((TextView) findViewById(R.id.billBalance)).setText(getString(R.string.bill_balance_summary,
                BillSplitter.format(owe), BillSplitter.format(owed)));
    }

    /** Roommate.viewBalance(): what is unpaid on a share; pending payments count until confirmed. */
    static long remaining(Map<String, Object> share) {
        if (share == null) return 0;
        return Math.max(0, BillRepository.cents(share, "amountCents") - BillRepository.cents(share, "paidCents"));
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> asMap(Object value) {
        return value instanceof Map ? (Map<String, Object>) value : null;
    }

    String statusLabel(String status) {
        return getString(BillRepository.SETTLED.equals(status) ? R.string.bill_status_settled : R.string.bill_status_open);
    }

    private void setActionsEnabled(boolean enabled) {
        findViewById(R.id.addBillButton).setEnabled(enabled);
        findViewById(R.id.paymentsButton).setEnabled(enabled);
    }

    private void open(Class<?> screen) {
        if (householdId == null) return;
        startActivity(new Intent(this, screen).putExtra(EXTRA_HOUSEHOLD, householdId));
    }
}
