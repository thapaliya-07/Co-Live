package com.example.co_live;

import android.os.Bundle;
import com.example.co_live.data.Validation;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

public class CreateHouseholdActivity extends HouseholdBaseActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (isFinishing()) return;
        configureWindow(R.layout.activity_create_household);
        findViewById(R.id.householdSubmit).setOnClickListener(view -> submitForm());
        findViewById(R.id.householdBack).setOnClickListener(view -> finish());
    }

    private void submitForm() {
        if (busy()) return;
        TextInputLayout nameLayout = findViewById(R.id.householdNameLayout);
        TextInputLayout addressLayout = findViewById(R.id.householdAddressLayout);
        String name = text(R.id.householdName);
        String address = text(R.id.householdAddress);
        nameLayout.setError(null);
        addressLayout.setError(null);
        boolean valid = true;
        if (!Validation.householdName(name)) {
            nameLayout.setError(getString(R.string.household_name_error));
            valid = false;
        }
        if (!Validation.address(address)) {
            addressLayout.setError(getString(R.string.household_address_error));
            valid = false;
        }
        if (valid) submit(repository.create(name, address));
    }

    private String text(int id) {
        TextInputEditText input = findViewById(id);
        return input.getText() == null ? "" : input.getText().toString().trim();
    }
}

