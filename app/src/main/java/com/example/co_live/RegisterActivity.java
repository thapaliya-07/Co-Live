package com.example.co_live;

import android.os.Bundle;
import android.util.Patterns;

import androidx.activity.EdgeToEdge;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.co_live.data.Validation;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

public class RegisterActivity extends AuthActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_register);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.authRoot), (view, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout() | WindowInsetsCompat.Type.ime());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        findViewById(R.id.navigationButton).setOnClickListener(view ->
                finish());
        findViewById(R.id.submitButton).setOnClickListener(view -> validateForm());
    }

    private void validateForm() {
        if (isSubmitting()) {
            return;
        }
        TextInputLayout fullNameLayout = findViewById(R.id.fullNameLayout);
        fullNameLayout.setError(null);
        TextInputLayout emailLayout = findViewById(R.id.emailLayout);
        emailLayout.setError(null);
        TextInputLayout phoneLayout = findViewById(R.id.phoneLayout);
        phoneLayout.setError(null);
        TextInputLayout passwordLayout = findViewById(R.id.passwordLayout);
        passwordLayout.setError(null);
        TextInputLayout confirmPasswordLayout = findViewById(R.id.confirmPasswordLayout);
        confirmPasswordLayout.setError(null);
        boolean valid = true;
        if (text(R.id.fullNameInput).trim().isEmpty()) {
            fullNameLayout.setError(getString(R.string.error_required));
            valid = false;
        } else if (!Validation.fullName(text(R.id.fullNameInput).trim())) {
            fullNameLayout.setError(getString(R.string.error_name_length));
            valid = false;
        }
        if (text(R.id.phoneInput).trim().isEmpty()) {
            phoneLayout.setError(getString(R.string.error_required));
            valid = false;
        } else if (!Validation.phoneLength(text(R.id.phoneInput).trim())
                || !Patterns.PHONE.matcher(text(R.id.phoneInput).trim()).matches()) {
            phoneLayout.setError(getString(R.string.error_phone));
            valid = false;
        }
        String email = text(R.id.emailInput).trim();
        if (email.isEmpty()) {
            emailLayout.setError(getString(R.string.error_required));
            valid = false;
        } else if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            emailLayout.setError(getString(R.string.error_email));
            valid = false;
        }
        String password = text(R.id.passwordInput);
        if (password.isEmpty()) {
            passwordLayout.setError(getString(R.string.error_required));
            valid = false;
        } else if (!Validation.password(password)) {
            passwordLayout.setError(getString(R.string.error_password_length));
            valid = false;
        }
        String confirmation = text(R.id.confirmPasswordInput);
        if (confirmation.isEmpty()) {
            confirmPasswordLayout.setError(getString(R.string.error_required));
            valid = false;
        } else if (!password.equals(confirmation)) {
            confirmPasswordLayout.setError(getString(R.string.error_password_match));
            valid = false;
        }
        if (valid) {
            submitAuthentication(email, password, true,
                    text(R.id.fullNameInput).trim(), text(R.id.phoneInput).trim());
        }
    }

    private String text(int inputId) {
        TextInputEditText input = findViewById(inputId);
        return input.getText() == null ? "" : input.getText().toString();
    }
}

