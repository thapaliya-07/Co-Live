package com.example.co_live;

import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.core.content.ContextCompat;
import com.example.co_live.ui.Motion;
import com.example.co_live.ui.SwipeButton;
import com.example.co_live.ui.Ui;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentSnapshot;
import com.example.co_live.data.BillRepository;
import com.example.co_live.data.BillSplitter;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

/** One bill: every roommate's share, sliding to pay my share, and editing the bill. */
public class BillDetailActivity extends BillBaseActivity {
    private String householdId;
    private String billId;
    private DocumentSnapshot bill;
    private SwipeButton payButton;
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
        payButton = findViewById(R.id.payShareButton);
        payButton.setOnConfirmListener(button -> payRemaining());
        findViewById(R.id.payOtherAmountButton).setOnClickListener(view -> askPaymentAmount());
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
        String payer = bill.getString("paidBy");
        String payerName = nameOf(payer, bill.getString("paidByEmail"));
        boolean settled = BillRepository.SETTLED.equals(bill.getString("status"));
        ((TextView) findViewById(R.id.billDetailTitle)).setText(bill.getString("title"));
        ((TextView) findViewById(R.id.billDetailMeta)).setText(getString(R.string.bill_detail_meta,
                bill.getString("category"), formatDate(bill.getTimestamp("dueDate"))));

        Map<String, Object> mine = BillRepository.share(bill, uid());
        boolean iPaidTheBill = uid().equals(payer);
        TextView shareLabel = findViewById(R.id.billShareLabel);
        TextView shareAmount = findViewById(R.id.billShareAmount);
        if (iPaidTheBill || mine == null) {
            shareLabel.setText(R.string.bill_total_label);
            Motion.countTo(shareAmount, total, Ui::money);
        } else {
            long myPending = BillRepository.cents(mine, "pendingCents");
            shareLabel.setText(myPending > 0 && myRemaining() <= 0 ? R.string.bill_your_share_pending : R.string.bill_your_share);
            Motion.countTo(shareAmount, BillRepository.cents(mine, "amountCents"), Ui::money);
        }
        String split = splitLabel(bill.getString("splitType"));
        String paidBy = iPaidTheBill ? getString(R.string.bill_you_paid) : getString(R.string.bill_paid_by_name, payerName);
        ((TextView) findViewById(R.id.billShareSub)).setText(iPaidTheBill || mine == null
                ? getString(R.string.bill_share_sub, split, paidBy)
                : getString(R.string.bill_share_sub_of, BillSplitter.format(total), split, paidBy));

        LinearLayout list = findViewById(R.id.billShareList);
        list.removeAllViews();
        LayoutInflater inflater = getLayoutInflater();
        int shares = 0;
        int square = 0;
        for (Map.Entry<String, Object> entry : BillRepository.shares(bill).entrySet()) {
            Map<String, Object> share = BillRepository.asMap(entry.getValue());
            long amount = BillRepository.cents(share, "amountCents");
            long sharePaid = BillRepository.cents(share, "paidCents");
            long pending = BillRepository.cents(share, "pendingCents");
            boolean isPayer = entry.getKey().equals(payer);
            boolean paid = isPayer || sharePaid >= amount;
            shares++;
            if (paid) square++;
            String state = isPayer ? getString(R.string.share_paid_bill)
                    : sharePaid >= amount ? getString(R.string.share_paid)
                    : pending > 0 ? getString(R.string.share_pending, BillSplitter.format(pending))
                    : getString(R.string.share_owes, BillSplitter.format(amount - sharePaid));
            int stateColor = paid ? R.color.colive_primary
                    : pending > 0 ? R.color.colive_on_surface_variant : R.color.colive_owe;
            String who = nameOf(entry.getKey(), share == null ? entry.getKey() : String.valueOf(share.get("email")));
            if (entry.getKey().equals(uid())) who = getString(R.string.share_you, who);

            if (list.getChildCount() > 0) {
                View line = new View(this);
                line.setBackgroundColor(ContextCompat.getColor(this, R.color.colive_hairline));
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, dp(1) / 2));
                params.setMarginStart(dp(60));
                list.addView(line, params);
            }
            View row = inflater.inflate(R.layout.row_share, list, false);
            TextView avatar = row.findViewById(R.id.shareAvatar);
            Ui.bindAvatar(avatar, null, entry.getKey());
            avatar.setText(who.isEmpty() ? "?" : who.substring(0, 1).toUpperCase());
            ((TextView) row.findViewById(R.id.shareName)).setText(who);
            ((TextView) row.findViewById(R.id.shareDetail)).setText(getString(R.string.share_detail,
                    BillSplitter.format(amount), BillSplitter.format(sharePaid)));
            TextView stateView = row.findViewById(R.id.shareState);
            stateView.setText(state);
            stateView.setTextColor(ContextCompat.getColor(this, stateColor));
            list.addView(row);
        }

        LinearProgressIndicator progress = findViewById(R.id.billProgress);
        int target = shares == 0 ? 0 : Math.round(1000f * square / shares);
        progress.setProgressCompat(settled ? 1000 : target, Motion.enabled(this));
        ((TextView) findViewById(R.id.billProgressLabel)).setText(settled
                ? getString(R.string.bill_progress_settled)
                : getResources().getQuantityString(R.plurals.bill_progress, shares, square, shares));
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
        long remaining = myRemaining();
        boolean canPay = open && !payer && remaining > 0;
        // After a slide the bar stays, showing the payment went through, until the screen closes.
        findViewById(R.id.payBar).setVisibility(canPay || payButton.isDone() ? View.VISIBLE : View.GONE);
        if (canPay && !payButton.isDone()) {
            payButton.setText(getString(R.string.slide_to_pay, BillSplitter.format(remaining)),
                    getString(R.string.slide_to_pay_done, nameOf(bill.getString("paidBy"), bill.getString("paidByEmail"))));
        }
        payButton.setEnabled((canPay && !busy()) || payButton.isDone());
        findViewById(R.id.payOtherAmountButton).setVisibility(canPay && !payButton.isDone() ? View.VISIBLE : View.GONE);
        findViewById(R.id.payOtherAmountButton).setEnabled(canPay && !busy());
        findViewById(R.id.editBillButton).setVisibility(payer ? View.VISIBLE : View.GONE);
        findViewById(R.id.editBillButton).setEnabled(payer && !busy());
    }

    /** Slide to pay: records a payment for everything I still owe on this bill. */
    private void payRemaining() {
        long remaining = bill == null ? 0 : myRemaining();
        if (remaining <= 0 || busy()) {
            payButton.reset();
            return;
        }
        submit(bills.makePayment(householdId, billId, remaining));
    }

    @Override
    protected void showFailure(Exception error) {
        super.showFailure(error);
        // The slide didn't stick: put the thumb back so it can be tried again.
        if (payButton != null && payButton.isDone()) {
            payButton.reset();
            if (bill != null) updateActions();
        }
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
