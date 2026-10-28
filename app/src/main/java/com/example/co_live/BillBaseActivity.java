package com.example.co_live;

import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.card.MaterialCardView;
import com.google.firebase.Timestamp;
import com.google.firebase.firestore.FirebaseFirestoreException;
import com.example.co_live.data.BillRepository;
import java.text.DateFormat;
import java.util.TimeZone;

/** Shared request handling and list rows for the bill and payment screens. */
public abstract class BillBaseActivity extends HouseholdBaseActivity {
    public static final String EXTRA_HOUSEHOLD = "householdId";
    public static final String EXTRA_BILL = "billId";

    protected final BillRepository bills = new BillRepository();

    @Override
    protected void onHouseholdChanged() {
        // Snapshot listeners redraw the screen; nothing to navigate to.
        showError("");
    }

    @Override
    protected void showFailure(Exception error) {
        if (error instanceof FirebaseFirestoreException) {
            FirebaseFirestoreException.Code code = ((FirebaseFirestoreException) error).getCode();
            if (code == FirebaseFirestoreException.Code.INVALID_ARGUMENT
                    || code == FirebaseFirestoreException.Code.FAILED_PRECONDITION
                    || code == FirebaseFirestoreException.Code.NOT_FOUND) {
                // Messages from BillRepository already explain what to fix.
                showError(error.getMessage());
                return;
            }
        }
        super.showFailure(error);
    }

    /** Every bill screen has a top bar whose back arrow closes it. */
    protected void configureBillWindow(int layout) {
        configureWindow(layout);
        ((MaterialToolbar) findViewById(R.id.billToolbar)).setNavigationOnClickListener(view -> finish());
    }

    protected String uid() {
        return auth.getCurrentUser() == null ? "" : auth.getCurrentUser().getUid();
    }

    /** Due dates come from the date picker as UTC midnight, so show them in UTC. */
    protected static String formatDate(Timestamp date) {
        if (date == null) return "";
        DateFormat format = DateFormat.getDateInstance(DateFormat.MEDIUM);
        format.setTimeZone(TimeZone.getTimeZone("UTC"));
        return format.format(date.toDate());
    }

    protected MaterialCardView addCard(LinearLayout list, CharSequence text) {
        MaterialCardView card = new MaterialCardView(this);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(12);
        card.setLayoutParams(params);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(16), dp(16), dp(16), dp(16));
        TextView label = new TextView(this);
        label.setTextAppearance(R.style.TextAppearance_CoLive_BodyLarge);
        label.setLineSpacing(dp(2), 1f);
        label.setText(text);
        body.addView(label);
        card.addView(body);
        list.addView(card);
        return card;
    }

    protected LinearLayout cardBody(MaterialCardView card) {
        return (LinearLayout) card.getChildAt(0);
    }

    protected void showEmptyText(TextView empty, boolean visible) {
        empty.setVisibility(visible ? View.VISIBLE : View.GONE);
    }

    protected int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
