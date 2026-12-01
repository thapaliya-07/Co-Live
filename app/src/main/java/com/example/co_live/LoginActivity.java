package com.example.co_live;

import android.content.Intent;
import android.os.Bundle;
import android.view.inputmethod.EditorInfo;
import androidx.core.app.ActivityOptionsCompat;
import com.example.co_live.auth.AuthForms;
import com.example.co_live.auth.AuthScreen;
import com.example.co_live.ui.ForgotPasswordSheet;
import com.example.co_live.ui.Motion;
import com.google.android.material.textfield.TextInputEditText;
import java.util.Map;

public class LoginActivity extends AuthActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_login);
        AuthScreen.setUp(this, savedInstanceState, true);

        findViewById(R.id.navigationButton).setOnClickListener(view -> openRegister());
        findViewById(R.id.submitButton).setOnClickListener(view -> validateForm());
        findViewById(R.id.forgotButton).setOnClickListener(view -> {
            if (getSupportFragmentManager().findFragmentByTag(ForgotPasswordSheet.TAG) == null) {
                ForgotPasswordSheet.newInstance(text(R.id.emailInput).trim())
                        .show(getSupportFragmentManager(), ForgotPasswordSheet.TAG);
            }
        });
        AuthScreen.link(findViewById(R.id.termsNotice), R.string.login_terms_notice, R.string.terms_link,
                () -> startActivity(GuidelinesActivity.intent(this, false)));
        // "Done" on the keyboard logs in, so nobody has to reach for the button.
        ((TextInputEditText) findViewById(R.id.passwordInput)).setOnEditorActionListener((view, action, event) -> {
            if (action != EditorInfo.IME_ACTION_DONE) return false;
            validateForm();
            return true;
        });
    }

    /** The logo glides from here into the sign-up header instead of jumping. */
    private void openRegister() {
        Intent intent = new Intent(this, RegisterActivity.class);
        if (Motion.enabled(this)) {
            intent.putExtra(RegisterActivity.EXTRA_SHARED_LOGO, true);
            ActivityOptionsCompat options = ActivityOptionsCompat.makeSceneTransitionAnimation(this,
                    findViewById(R.id.authLogo), getString(R.string.transition_logo));
            startActivity(intent, options.toBundle());
        } else {
            startActivity(intent);
        }
    }

    private void validateForm() {
        if (isSubmitting()) return;
        clearErrors(R.id.emailLayout, R.id.passwordLayout);
        String email = text(R.id.emailInput);
        String password = text(R.id.passwordInput);
        Map<AuthForms.Field, AuthForms.Problem> problems = AuthForms.checkLogin(email, password);
        if (problems.isEmpty()) submitLogin(email, password);
        else showProblems(problems);
    }
}
