package com.example.co_live;

import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.example.co_live.data.Validation;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.datepicker.MaterialDatePicker;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentSnapshot;
import com.example.co_live.data.BillRepository;
import com.example.co_live.data.BillSplitter;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Bill.addBill(): enter the bill, choose how to split it and preview each share. */
public class AddBillActivity extends BillBaseActivity {
    private static final String STATE_DUE = "dueDate";
    private final List<BillRepository.Member> members = new ArrayList<>();
    private final List<TextInputEditText> shareInputs = new ArrayList<>();
    private final Map<String, String> names = new HashMap<>();
    private String householdId;
    private long dueDateMillis;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (isFinishing()) return;
        householdId = getIntent().getStringExtra(EXTRA_HOUSEHOLD);
        if (householdId == null) {
            finish();
            return;
        }
        configureBillWindow(R.layout.activity_add_bill);
        dueDateMillis = savedInstanceState == null ? MaterialDatePicker.todayInUtcMilliseconds()
                : savedInstanceState.getLong(STATE_DUE);
        showDueDate();
        MaterialAutoCompleteTextView category = findViewById(R.id.billCategory);
        category.setSimpleItems(getResources().getStringArray(R.array.bill_categories));
        findViewById(R.id.billDueDate).setOnClickListener(view -> pickDueDate());
        ((ChipGroup) findViewById(R.id.billSplitType)).setOnCheckedStateChangeListener((group, ids) -> buildShareInputs());
        ((TextInputEditText) findViewById(R.id.billAmount)).addTextChangedListener(previewWatcher);
        findViewById(R.id.householdSubmit).setOnClickListener(view -> submitForm());
        findViewById(R.id.householdSubmit).setEnabled(false);
        loadMembers();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putLong(STATE_DUE, dueDateMillis);
    }

    @Override
    protected void onHouseholdChanged() {
        finish();
    }

    /** Sequence step 3: getMemberCount(householdId). */
    private void loadMembers() {
        bills.members(householdId).orderBy("joinDate").get().addOnCompleteListener(this, task -> {
            if (isFinishing()) return;
            if (!task.isSuccessful()) {
                showFailure(task.getException());
                return;
            }
            members.clear();
            for (DocumentSnapshot member : task.getResult().getDocuments()) {
                String email = member.getString("email");
                members.add(new BillRepository.Member(member.getId(),
                        email == null || email.isEmpty() ? member.getId() : email));
                String name = member.getString("displayName");
                if (name != null && !name.trim().isEmpty()) names.put(member.getId(), name.trim());
            }
            findViewById(R.id.householdSubmit).setEnabled(!members.isEmpty());
            buildShareInputs();
        });
    }

    private BillSplitter.SplitType splitType() {
        int checked = ((ChipGroup) findViewById(R.id.billSplitType)).getCheckedChipId();
        if (checked == R.id.billSplitPercent) return BillSplitter.SplitType.PERCENT;
        if (checked == R.id.billSplitFixed) return BillSplitter.SplitType.FIXED;
        return BillSplitter.SplitType.EQUAL;
    }

    private void buildShareInputs() {
        LinearLayout container = findViewById(R.id.billShareInputs);
        container.removeAllViews();
        shareInputs.clear();
        BillSplitter.SplitType type = splitType();
        if (type != BillSplitter.SplitType.EQUAL) {
            int hint = type == BillSplitter.SplitType.PERCENT ? R.string.bill_share_percent_hint
                    : R.string.bill_share_amount_hint;
            for (BillRepository.Member member : members) {
                TextInputLayout layout = new TextInputLayout(this, null,
                        com.google.android.material.R.attr.textInputOutlinedStyle);
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                params.bottomMargin = dp(8);
                layout.setLayoutParams(params);
                layout.setHint(getString(hint, label(member)));
                TextInputEditText input = new TextInputEditText(layout.getContext());
                input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
                input.setMaxLines(1);
                input.addTextChangedListener(previewWatcher);
                layout.addView(input);
                container.addView(layout);
                shareInputs.add(input);
            }
        }
        container.setVisibility(shareInputs.isEmpty() ? View.GONE : View.VISIBLE);
        updatePreview();
    }

    private final TextWatcher previewWatcher = new TextWatcher() {
        @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
        @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
        @Override public void afterTextChanged(Editable s) { updatePreview(); }
    };

    /** Sequence step 10: show split summary. */
    private void updatePreview() {
        TextView preview = findViewById(R.id.billPreview);
        long total = BillSplitter.parseCents(text(R.id.billAmount));
        if (members.isEmpty() || total <= 0) {
            preview.setText("");
            return;
        }
        try {
            long[] shares = BillSplitter.split(splitType(), total, members.size(), shareValues());
            StringBuilder summary = new StringBuilder(getString(R.string.bill_split_summary));
            for (int i = 0; i < members.size(); i++) {
                summary.append("\n").append(label(members.get(i))).append(": ")
                        .append(BillSplitter.format(shares[i]));
            }
            preview.setText(summary);
        } catch (IllegalArgumentException e) {
            preview.setText(e.getMessage());
        }
    }

    /** Percentages in hundredths or amounts in cents; -1 marks an invalid entry. */
    private long[] shareValues() {
        if (shareInputs.isEmpty()) return null;
        long[] values = new long[shareInputs.size()];
        for (int i = 0; i < values.length; i++) {
            Editable value = shareInputs.get(i).getText();
            String text = value == null ? "" : value.toString().trim();
            values[i] = text.isEmpty() ? 0 : BillSplitter.parseCents(text);
            if (values[i] < 0) throw new IllegalArgumentException(getString(R.string.bill_share_invalid));
        }
        return values;
    }

    private String label(BillRepository.Member member) {
        String name = names.get(member.uid);
        if (member.uid.equals(uid())) return getString(R.string.share_you, name != null ? name : member.email);
        return name != null ? name : member.email;
    }

    private void pickDueDate() {
        MaterialDatePicker<Long> picker = MaterialDatePicker.Builder.datePicker()
                .setTitleText(R.string.bill_due_date).setSelection(dueDateMillis).build();
        picker.addOnPositiveButtonClickListener(selection -> {
            dueDateMillis = selection;
            showDueDate();
        });
        picker.show(getSupportFragmentManager(), "dueDate");
    }

    private void showDueDate() {
        ((TextView) findViewById(R.id.billDueDate)).setText(getString(R.string.bill_due_on,
                formatDate(new Timestamp(new Date(dueDateMillis)))));
    }

    private void submitForm() {
        if (busy() || members.isEmpty()) return;
        TextInputLayout titleLayout = findViewById(R.id.billTitleLayout);
        TextInputLayout categoryLayout = findViewById(R.id.billCategoryLayout);
        TextInputLayout amountLayout = findViewById(R.id.billAmountLayout);
        titleLayout.setError(null);
        categoryLayout.setError(null);
        amountLayout.setError(null);
        String title = text(R.id.billTitle);
        String category = text(R.id.billCategory);
        long total = BillSplitter.parseCents(text(R.id.billAmount));
        boolean valid = true;
        if (!Validation.billTitle(title)) {
            titleLayout.setError(getString(R.string.bill_title_error));
            valid = false;
        }
        if (!Validation.billCategory(category)) {
            categoryLayout.setError(getString(R.string.bill_category_error));
            valid = false;
        }
        if (total <= 0) {
            amountLayout.setError(getString(R.string.bill_amount_error));
            valid = false;
        }
        if (!valid) return;
        long[] shares;
        try {
            shares = BillSplitter.split(splitType(), total, members.size(), shareValues());
        } catch (IllegalArgumentException e) {
            showError(e.getMessage());
            return;
        }
        submit(bills.addBill(householdId, title, category, total, new Date(dueDateMillis),
                splitType(), new ArrayList<>(members), shares));
    }

    private String text(int id) {
        TextView input = findViewById(id);
        return input.getText() == null ? "" : input.getText().toString().trim();
    }
}
