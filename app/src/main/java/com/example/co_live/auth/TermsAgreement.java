package com.example.co_live.auth;

import android.app.Activity;
import android.content.Intent;
import android.view.View;
import android.widget.TextView;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import com.example.co_live.GuidelinesActivity;
import com.example.co_live.R;
import com.google.android.material.checkbox.MaterialCheckBox;

/**
 * "I agree to the Co-Live Terms and Community Guidelines." Tapping the link opens the full text;
 * its "I agree" button ticks the box here, the way large apps ask for consent.
 */
public final class TermsAgreement {
    private final MaterialCheckBox check;
    private final TextView error;
    private final ActivityResultLauncher<Intent> guidelines;

    /** Call from onCreate: the result launcher must be registered before the screen starts. */
    public TermsAgreement(AppCompatActivity activity) {
        check = activity.findViewById(R.id.termsCheck);
        error = activity.findViewById(R.id.termsError);
        TextView text = activity.findViewById(R.id.termsText);
        guidelines = activity.registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
            if (result.getResultCode() == Activity.RESULT_OK) check.setChecked(true);
        });
        AuthScreen.link(text, R.string.agree_terms, R.string.terms_link, () ->
                guidelines.launch(GuidelinesActivity.intent(activity, true)));
        check.setContentDescription(activity.getString(R.string.agree_terms, activity.getString(R.string.terms_link)));
        check.setOnCheckedChangeListener((button, checked) -> {
            if (checked) error.setVisibility(View.GONE);
        });
    }

    public boolean isAgreed() {
        return check.isChecked();
    }

    public void showError() {
        error.setText(R.string.error_must_agree);
        error.setVisibility(View.VISIBLE);
    }

    public View view() {
        return check;
    }
}
