package com.example.co_live;

import android.os.Bundle;
import android.util.Patterns;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.gms.tasks.Task;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.FirebaseNetworkException;
import com.google.firebase.FirebaseTooManyRequestsException;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthException;

public class ForgotPasswordActivity extends AppCompatActivity {
    public static class ResetState extends ViewModel {
        private Task<Void> request;
        private int message;
    }

    private ResetState state;
    private TextInputLayout emailLayout;
    private TextInputEditText emailInput;
    private TextView status;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_forgot_password);
        state = new ViewModelProvider(this).get(ResetState.class);
        emailLayout = findViewById(R.id.emailLayout);
        emailInput = findViewById(R.id.emailInput);
        status = findViewById(R.id.resetStatus);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.authRoot), (view, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout() | WindowInsetsCompat.Type.ime());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        findViewById(R.id.submitButton).setOnClickListener(view -> submit());
        findViewById(R.id.navigationButton).setOnClickListener(view -> finish());
        emailInput.setOnEditorActionListener((view, actionId, event) -> {
            if (actionId != EditorInfo.IME_ACTION_DONE) return false;
            submit();
            return true;
        });
    }

    @Override
    protected void onStart() {
        super.onStart();
        render();
        if (state.request != null) observe(state.request);
    }

    private void submit() {
        if (state.request != null) return;

        state.message = 0;
        render();
        String email = emailInput.getText() == null ? "" : emailInput.getText().toString().trim();
        if (email.isEmpty() || !Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            emailLayout.setError(getString(email.isEmpty() ? R.string.error_required : R.string.error_email));
            emailInput.requestFocus();
            return;
        }

        emailLayout.setError(null);
        WindowCompat.getInsetsController(getWindow(), emailInput).hide(WindowInsetsCompat.Type.ime());
        state.request = FirebaseAuth.getInstance().sendPasswordResetEmail(email);
        render();
        observe(state.request);
    }

    private void observe(Task<Void> request) {
        request.addOnCompleteListener(this, task -> {
            if (state.request != task) return;
            state.message = task.isSuccessful() ? R.string.reset_password_success : errorMessage(task.getException());
            state.request = null;
            render();
        });
    }

    private int errorMessage(Exception error) {
        if (error instanceof FirebaseNetworkException) return R.string.auth_error_network;
        if (error instanceof FirebaseTooManyRequestsException) return R.string.auth_error_rate_limit;
        if (error instanceof FirebaseAuthException) {
            String code = ((FirebaseAuthException) error).getErrorCode();
            if ("ERROR_USER_NOT_FOUND".equals(code)) return R.string.reset_password_success;
            if ("ERROR_INVALID_EMAIL".equals(code)) return R.string.error_email;
            if ("ERROR_OPERATION_NOT_ALLOWED".equals(code)) return R.string.auth_error_unavailable;
        }
        return R.string.reset_password_error;
    }

    private void render() {
        boolean loading = state.request != null;
        emailLayout.setEnabled(!loading);
        findViewById(R.id.submitButton).setEnabled(!loading);
        findViewById(R.id.authProgress).setVisibility(loading ? View.VISIBLE : View.GONE);
        int color = state.message == R.string.reset_password_success
                ? com.google.android.material.R.attr.colorOnSurface
                : com.google.android.material.R.attr.colorError;
        status.setTextColor(MaterialColors.getColor(status, color));
        status.setText(state.message == 0 ? "" : getString(state.message));
        status.setVisibility(state.message == 0 ? View.GONE : View.VISIBLE);
    }
}
