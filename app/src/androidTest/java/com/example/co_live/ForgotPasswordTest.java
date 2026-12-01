package com.example.co_live;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import org.junit.Test;
import org.junit.runner.RunWith;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public class ForgotPasswordTest {
    @Test
    public void rejectsMissingAndMalformedEmailAndCanReturn() {
        try (ActivityScenario<ForgotPasswordActivity> scenario =
                     ActivityScenario.launch(ForgotPasswordActivity.class)) {
            scenario.onActivity(activity -> {
                TextInputLayout emailLayout = activity.findViewById(R.id.emailLayout);
                TextInputEditText emailInput = activity.findViewById(R.id.emailInput);

                activity.findViewById(R.id.submitButton).performClick();
                assertEquals(activity.getString(R.string.error_required), emailLayout.getError());

                emailInput.setText("invalid-email");
                activity.findViewById(R.id.submitButton).performClick();
                assertEquals(activity.getString(R.string.error_email), emailLayout.getError());

                activity.findViewById(R.id.navigationButton).performClick();
                assertTrue(activity.isFinishing());
            });
        }
    }
}
