package com.example.co_live;

import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentSnapshot;
import com.example.co_live.data.BillRepository;
import com.example.co_live.data.BillSplitter;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

/** One bill: every roommate's share, paying my share, and editing the bill. */
public class BillDetailActivity extends BillBaseActivity {
    private String householdId;
    private String billId;
    private DocumentSnapshot bill;
    // Roommates' names by uid; shares only store an email.
    private final Map<String, String> names = new HashMap<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (isFinishing()) return;
        householdId = getIntent().getStringExtra(EXTRA_HOUSEHOLD);
        billId = getIntent().getStringExtra(EXTRA_BILL);
        if (householdId == null || billId == null) {
            finish();
            return;
        }
        configureBillWindow(R.layout.activity_bill_detail);
        findViewById(R.id.payShareButton).setOnClickListener(view -> askPaymentAmount());
        findViewById(R.id.editBillButton).setOnClickListener(view -> editBill());
        findViewById(R.id.billPaymentsButton).setOnClickListener(view ->
                startActivity(new Intent(this, PaymentsActivity.class)
                        .putExtra(EXTRA_HOUSEHOLD, householdId).putExtra(EXTRA_BILL, billId)));
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (isFinishing() || auth.getCurrentUser() == null) return;
        bills.bills(householdId).document(billId).addSnapshotListener(this, (snapshot, error) -> {
            if (error != null) {
                showFailure(error);
            } else if (snapshot != null && snapshot.exists()) {
                bill = snapshot;
                render();
            }
        });
        bills.members(householdId).get().addOnSuccessListener(this, members -> {
            for (DocumentSnapshot member : members.getDocuments()) {
                String name = member.getString("displayName");
                if (name != null && !name.trim().isEmpty()) names.put(member.getId(), name.trim());
            }
            if (bill != null) render();
        });
    }

    @Override
    protected void onLoadingChanged(boolean loading) {
        if (bill != null) updateActions();
    }

    private void render() {
        long total = BillRepository.cents(bill.getData(), "totalCents");
        long paid = BillRepository.cents(bill.getData(), "amountPaidCents");
        ((TextView) findViewById(R.id.billDetailTitle)).setText(bill.getString("title"));
        ((TextView) findViewById(R.id.billDetailText)).setText(getString(R.string.bill_details,
                bill.getString("category"), BillSplitter.format(total), formatDate(bill.getTimestamp("dueDate")),
                nameOf(bill.getString("paidBy"), bill.getString("paidByEmail")), splitLabel(bill.getString("splitType")),
                BillSplitter.format(paid), BillSplitter.format(total - paid),
                getString(BillRepository.SETTLED.equals(bill.getString("status"))
                        ? R.string.bill_status_settled : R.string.bill_status_open)));

        LinearLayout list = findViewById(R.id.billShareList);
        list.removeAllViews();
        String payer = bill.getString("paidBy");
        for (Map.Entry<String, Object> entry : BillRepository.shares(bill).entrySet()) {
            Map<String, Object> share = BillRepository.asMap(entry.getValue());
            long amount = BillRepository.cents(share, "amountCents");
            long sharePaid = BillRepository.cents(share, "paidCents");
            long pending = BillRepository.cents(share, "pendingCents");
            String state = sharePaid >= amount ? getString(R.string.share_paid)
                    : pending > 0 ? getString(R.string.share_pending, BillSplitter.format(pending))
                    : getString(R.string.share_owes, BillSplitter.format(amount - sharePaid));
            if (entry.getKey().equals(payer)) state = getString(R.string.share_paid_bill);
            String who = nameOf(entry.getKey(), share == null ? entry.getKey() : String.valueOf(share.get("email")));
            if (entry.getKey().equals(uid())) who = getString(R.string.share_you, who);
            addCard(list, getString(R.string.share_row, who, BillSplitter.format(amount),
                    BillSplitter.format(sharePaid), state));
        }
        updateActions();
    }

    private String nameOf(String uid, String fallback) {
        String name = names.get(uid);
        return name != null ? name : fallback;
    }

    private long myRemaining() {
        Map<String, Object> share = BillRepository.share(bill, uid());
        if (share == null) return 0;
        return BillRepository.cents(share, "amountCents") - BillRepository.cents(share, "paidCents")
                - BillRepository.cents(share, "pendingCents");
    }

    private void updateActions() {
        boolean open = BillRepository.OPEN.equals(bill.getString("status"));
        boolean payer = uid().equals(bill.getString("paidBy"));
        boolean canPay = open && !payer && myRemaining() > 0;
        findViewById(R.id.payShareButton).setVisibility(canPay ? View.VISIBLE : View.GONE);
        findViewById(R.id.payShareButton).setEnabled(canPay && !busy());
        findViewById(R.id.editBillButton).setVisibility(payer ? View.VISIBLE : View.GONE);
        findViewById(R.id.editBillButton).setEnabled(payer && !busy());
    }

    /** Payment activity diagram: view my share, then make a payment (status = Pending). */
    private void askPaymentAmount() {
        if (bill == null || busy()) return;
        long remaining = myRemaining();
        if (remaining <= 0) return;
        TextInputLayout layout = dialogInput(R.string.payment_amount, BillSplitter.format(remaining).substring(1),
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        new MaterialAlertDialogBuilder(this).setTitle(R.string.pay_my_share)
                .setMessage(getString(R.string.payment_message, BillSplitter.format(remaining),
                        nameOf(bill.getString("paidBy"), bill.getString("paidByEmail"))))
                .setView(layout)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.pay_my_share, (dialog, which) -> {
                    long amount = BillSplitter.parseCents(dialogText(layout));
                    if (amount <= 0 || amount > remaining) {
                        showError(getString(R.string.payment_amount_error, BillSplitter.format(remaining)));
                    } else if (!busy()) {
                        submit(bills.makePayment(householdId, billId, amount));
                    }
                }).show();
    }

    private void editBill() {
        if (bill == null || busy()) return;
        LinearLayout fields = new LinearLayout(this);
        fields.setOrientation(LinearLayout.VERTICAL);
        TextInputLayout title = dialogInput(R.string.bill_title, bill.getString("title"), InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        TextInputLayout category = dialogInput(R.string.bill_category, bill.getString("category"),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        fields.addView(title);
        fields.addView(category);
        Timestamp due = bill.getTimestamp("dueDate");
        Date dueDate = due == null ? new Date() : due.toDate();
        new MaterialAlertDialogBuilder(this).setTitle(R.string.edit_bill)
                .setMessage(R.string.edit_bill_message)
                .setView(fields)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.save, (dialog, which) -> {
                    String newTitle = dialogText(title);
                    String newCategory = dialogText(category);
                    if (newTitle.isEmpty() || newTitle.length() > 100
                            || newCategory.isEmpty() || newCategory.length() > 50) {
                        showError(getString(R.string.bill_edit_error));
                    } else if (!busy()) {
                        submit(bills.editBill(householdId, billId, newTitle, newCategory, dueDate));
                    }
                }).show();
    }

    private TextInputLayout dialogInput(int hint, String value, int inputType) {
        TextInputLayout layout = new TextInputLayout(this, null,
                com.google.android.material.R.attr.textInputOutlinedStyle);
        layout.setHint(getString(hint));
        layout.setPadding(dp(24), dp(8), dp(24), 0);
        TextInputEditText input = new TextInputEditText(layout.getContext());
        input.setInputType(inputType);
        input.setMaxLines(1);
        input.setText(value);
        layout.addView(input);
        return layout;
    }

    private static String dialogText(TextInputLayout layout) {
        return layout.getEditText() == null || layout.getEditText().getText() == null ? ""
                : layout.getEditText().getText().toString().trim();
    }

    private String splitLabel(String type) {
        if (BillSplitter.SplitType.PERCENT.name().equals(type)) return getString(R.string.split_percent);
        if (BillSplitter.SplitType.FIXED.name().equals(type)) return getString(R.string.split_fixed);
        return getString(R.string.split_equal);
    }
}
