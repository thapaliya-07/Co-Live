package com.example.co_live;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.TextView;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import com.example.co_live.auth.AuthForms;
import com.example.co_live.auth.AuthScreen;
import com.example.co_live.auth.BirthDateField;
import com.example.co_live.auth.PasswordStrength;
import com.example.co_live.auth.TermsAgreement;
import com.example.co_live.ui.Motion;
import com.google.android.material.textfield.TextInputEditText;
import java.util.Map;

public class RegisterActivity extends AuthActivity {
    static final String EXTRA_SHARED_LOGO = "shared_logo";
    private static final int[] BARS = {R.id.strength1, R.id.strength2, R.id.strength3, R.id.strength4};
    private static final int[] LABELS = {R.string.password_strength_0, R.string.password_strength_1,
            R.string.password_strength_2, R.string.password_strength_3, R.string.password_strength_4};

    private BirthDateField birthDate;
    private TermsAgreement terms;
    private int shownStrength = -1;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_register);
        AuthScreen.setUp(this, savedInstanceState, !getIntent().getBooleanExtra(EXTRA_SHARED_LOGO, false));
        birthDate = new BirthDateField(this, savedInstanceState);
        terms = new TermsAgreement(this);

        findViewById(R.id.backButton).setOnClickListener(view -> supportFinishAfterTransition());
        findViewById(R.id.navigationButton).setOnClickListener(view -> supportFinishAfterTransition());
        findViewById(R.id.submitButton).setOnClickListener(view -> validateForm());
        // Phone is the last typed field before the date: "Next" opens the calendar.
        ((TextInputEditText) findViewById(R.id.phoneInput)).setOnEditorActionListener((view, action, event) -> {
            if (action != EditorInfo.IME_ACTION_NEXT) return false;
            findViewById(R.id.birthDateInput).performClick();
            return true;
        });
        ((TextInputEditText) findViewById(R.id.passwordInput)).addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                showStrength(s.toString());
            }
        });
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        birthDate.save(outState);
    }

    /** Four bars fill in with the password's strength; each colour change fades instead of snapping. */
    private void showStrength(String password) {
        View row = findViewById(R.id.strengthRow);
        row.setVisibility(password.isEmpty() ? View.INVISIBLE : View.VISIBLE);
        int score = PasswordStrength.score(password);
        if (score == shownStrength) return;
        shownStrength = score;
        int on = ContextCompat.getColor(this, score <= PasswordStrength.WEAK ? R.color.colive_owe : R.color.colive_primary);
        int off = ContextCompat.getColor(this, R.color.colive_strength_off);
        for (int i = 0; i < BARS.length; i++) {
            View bar = findViewById(BARS[i]);
            int target = i < Math.max(score, 0) ? on : off;
            ColorStateList current = ViewCompat.getBackgroundTintList(bar);
            int from = current == null ? off : current.getDefaultColor();
            if (!Motion.enabled(this) || from == target) {
                ViewCompat.setBackgroundTintList(bar, ColorStateList.valueOf(target));
                continue;
            }
            ValueAnimator fade = ValueAnimator.ofObject(new ArgbEvaluator(), from, target);
            fade.setDuration(Motion.SHORT);
            fade.addUpdateListener(a -> ViewCompat.setBackgroundTintList(bar,
                    ColorStateList.valueOf((int) a.getAnimatedValue())));
            fade.start();
        }
        TextView label = findViewById(R.id.strengthLabel);
        label.setText(LABELS[score]);
        label.setTextColor(score <= PasswordStrength.WEAK ? on
                : ContextCompat.getColor(this, R.color.colive_primary));
        row.setContentDescription(getString(R.string.password_strength_description, getString(LABELS[score])));
    }

    private void validateForm() {
        if (isSubmitting()) return;
        clearErrors(R.id.fullNameLayout, R.id.emailLayout, R.id.phoneLayout, R.id.birthDateLayout, R.id.passwordLayout,
                R.id.confirmPasswordLayout);
        AuthForms.SignUp form = new AuthForms.SignUp();
        form.name = text(R.id.fullNameInput);
        form.email = text(R.id.emailInput);
        form.phone = text(R.id.phoneInput);
        form.birthDate = birthDate.value();
        form.password = text(R.id.passwordInput);
        form.confirmPassword = text(R.id.confirmPasswordInput);
        form.agreed = terms.isAgreed();
        Map<AuthForms.Field, AuthForms.Problem> problems = AuthForms.check(form, BirthDateField.today());
        if (problems.isEmpty()) submitSignUp(form);
        else showProblems(problems);
    }

    @Override
    protected View showProblem(AuthForms.Field field, AuthForms.Problem problem) {
        if (field != AuthForms.Field.TERMS) return super.showProblem(field, problem);
        terms.showError();
        return terms.view();
    }
}
