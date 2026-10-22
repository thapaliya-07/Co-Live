package com.example.co_live;

import android.os.Bundle;
import java.util.Locale;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

public class JoinHouseholdActivity extends HouseholdBaseActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (isFinishing()) return;
        configureWindow(R.layout.activity_join_household);
        findViewById(R.id.householdSubmit).setOnClickListener(view -> submitForm());
        findViewById(R.id.householdBack).setOnClickListener(view -> finish());
    }

    private void submitForm() {
        if (busy()) return;
        TextInputLayout codeLayout = findViewById(R.id.inviteCodeLayout);
        String code = text(R.id.inviteCodeInput).toUpperCase(Locale.ROOT);
        codeLayout.setError(null);
        if (!code.matches("[A-F0-9]{64}")) {
            codeLayout.setError(getString(R.string.household_code_error));
            return;
        }
        submit(repository.join(code));
    }

    private String text(int id) {
        TextInputEditText input = findViewById(id);
        return input.getText() == null ? "" : input.getText().toString().trim();
    }
}

