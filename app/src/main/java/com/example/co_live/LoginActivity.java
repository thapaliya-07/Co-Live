package com.example.co_live;

import android.content.Intent;
import android.os.Bundle;
import android.util.Patterns;
import android.view.inputmethod.EditorInfo;

import androidx.activity.EdgeToEdge;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

public class LoginActivity extends AuthActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_login);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.authRoot), (view, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout() | WindowInsetsCompat.Type.ime());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        findViewById(R.id.navigationButton).setOnClickListener(view ->
                startActivity(new Intent(this, RegisterActivity.class)));
        findViewById(R.id.submitButton).setOnClickListener(view -> validateForm());
        // "Done" on the keyboard logs in, so nobody has to reach for the button.
        ((TextInputEditText) findViewById(R.id.passwordInput)).setOnEditorActionListener((view, action, event) -> {
            if (action != EditorInfo.IME_ACTION_DONE) return false;
            validateForm();
            return true;
        });
    }

    private void validateForm() {
        if (isSubmitting()) {
            return;
        }
        TextInputLayout emailLayout = findViewById(R.id.emailLayout);
        emailLayout.setError(null);
        TextInputLayout passwordLayout = findViewById(R.id.passwordLayout);
        passwordLayout.setError(null);
        boolean valid = true;
        String email = text(R.id.emailInput).trim();
        if (email.isEmpty()) {
            emailLayout.setError(getString(R.string.error_required));
            valid = false;
        } else if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            emailLayout.setError(getString(R.string.error_email));
            valid = false;
        }
        String password = text(R.id.passwordInput);
        // Length rules belong to sign-up; Firebase decides whether an existing password is right.
        if (password.isEmpty()) {
            passwordLayout.setError(getString(R.string.error_required));
            valid = false;
        }
        if (valid) {
            submitAuthentication(email, password, false);
        }
    }

    private String text(int inputId) {
        TextInputEditText input = findViewById(inputId);
        return input.getText() == null ? "" : input.getText().toString();
    }
}

