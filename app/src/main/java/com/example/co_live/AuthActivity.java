package com.example.co_live;

import android.content.Intent;
import android.graphics.Rect;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;
import com.example.co_live.auth.AuthForms;
import com.example.co_live.auth.ProfileFields;
import com.example.co_live.ui.Motion;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.FirebaseNetworkException;
import com.google.firebase.FirebaseTooManyRequestsException;
import com.google.firebase.auth.*;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.SetOptions;
import java.util.Map;

/** Shared request UI and lifecycle handling for the log in and sign-up forms. */
public abstract class AuthActivity extends AppCompatActivity {
    private AuthRequestViewModel state;
    protected FirebaseAuth auth;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        auth = FirebaseAuth.getInstance();
        state = new ViewModelProvider(this).get(AuthRequestViewModel.class);
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (state.request != null) {
            setLoading(true);
            observe(state.request);
        } else if (auth.getCurrentUser() != null) {
            openDashboard();
        }
    }

    protected boolean isSubmitting() {
        return state.request != null;
    }

    protected void submitLogin(String email, String password) {
        start(auth.signInWithEmailAndPassword(email.trim(), password));
    }

    /** Creates the account, then saves the profile (name, phone, birth date, agreement) in users/{uid}. */
    protected void submitSignUp(AuthForms.SignUp form) {
        start(auth.createUserWithEmailAndPassword(form.email.trim(), form.password)
                .onSuccessTask(result -> saveProfile(result, form)));
    }

    private void start(Task<AuthResult> request) {
        if (isSubmitting()) return;
        ((TextView) findViewById(R.id.authError)).setText("");
        setLoading(true);
        state.request = request;
        observe(request);
    }

    private Task<AuthResult> saveProfile(AuthResult result, AuthForms.SignUp form) {
        FirebaseUser user = result.getUser();
        if (user == null) return Tasks.forResult(result);
        String email = user.getEmail() != null ? user.getEmail() : form.email;
        Map<String, Object> profile = ProfileFields.signUp(user.getUid(), form.name, form.phone, email,
                form.birthDate, FieldValue.serverTimestamp());
        Task<Void> name = user.updateProfile(new UserProfileChangeRequest.Builder()
                .setDisplayName(form.name.trim()).build());
        Task<Void> saved = FirebaseFirestore.getInstance().collection("users").document(user.getUid())
                .set(profile, SetOptions.merge());
        // The account exists either way. If the profile did not save, the app asks for the birth
        // date and agreement again on the next launch (ProfileGate), so nothing is lost.
        return Tasks.whenAll(name, saved).continueWith(ignored -> result);
    }

    private void observe(Task<?> request) {
        // Removed automatically on stop; onStart reconnects to the retained task.
        request.addOnCompleteListener(this, task -> {
            if (state.request != task) return;
            state.request = null;
            setLoading(false);
            if (task.isSuccessful() && auth.getCurrentUser() != null) {
                Motion.confirm(findViewById(R.id.submitButton));
                openDashboard();
            } else {
                TextView error = findViewById(R.id.authError);
                error.setText(errorMessage(task.getException()));
                Motion.shake(error);
            }
        });
    }

    static int errorMessage(Exception error) {
        if (error instanceof FirebaseNetworkException) return R.string.auth_error_network;
        if (error instanceof FirebaseTooManyRequestsException) return R.string.auth_error_rate_limit;
        if (error instanceof FirebaseAuthWeakPasswordException) return R.string.auth_error_weak_password;
        if (error instanceof FirebaseAuthUserCollisionException) return R.string.auth_error_email_in_use;
        if (error instanceof FirebaseAuthException) {
            String code = ((FirebaseAuthException) error).getErrorCode();
            if ("ERROR_USER_DISABLED".equals(code)) return R.string.auth_error_disabled;
            if ("ERROR_OPERATION_NOT_ALLOWED".equals(code)) return R.string.auth_error_unavailable;
            if ("ERROR_INVALID_EMAIL".equals(code)) return R.string.error_email;
            if (error instanceof FirebaseAuthInvalidCredentialsException
                    || "ERROR_USER_NOT_FOUND".equals(code)
                    || "ERROR_INVALID_LOGIN_CREDENTIALS".equals(code)) {
                return R.string.auth_error_credentials;
            }
        }
        return R.string.auth_error_generic;
    }

    /** Shows each problem under its field and shakes the first one into view. */
    protected void showProblems(Map<AuthForms.Field, AuthForms.Problem> problems) {
        View first = null;
        for (Map.Entry<AuthForms.Field, AuthForms.Problem> entry : problems.entrySet()) {
            View view = showProblem(entry.getKey(), entry.getValue());
            if (first == null) first = view;
        }
        if (first != null) {
            Motion.shake(first);
            first.requestFocus();
            first.requestRectangleOnScreen(new Rect(0, 0, first.getWidth(), first.getHeight()));
        }
    }

    /** Puts one problem on screen and returns the view that shows it. */
    protected View showProblem(AuthForms.Field field, AuthForms.Problem problem) {
        TextInputLayout layout = layoutFor(field);
        if (layout != null) layout.setError(getString(messageFor(problem)));
        return layout;
    }

    protected TextInputLayout layoutFor(AuthForms.Field field) {
        switch (field) {
            case NAME: return findViewById(R.id.fullNameLayout);
            case EMAIL: return findViewById(R.id.emailLayout);
            case PHONE: return findViewById(R.id.phoneLayout);
            case BIRTH_DATE: return findViewById(R.id.birthDateLayout);
            case PASSWORD: return findViewById(R.id.passwordLayout);
            case CONFIRM_PASSWORD: return findViewById(R.id.confirmPasswordLayout);
            default: return null;
        }
    }

    static int messageFor(AuthForms.Problem problem) {
        switch (problem) {
            case TOO_LONG: return R.string.error_name_length;
            case INVALID_EMAIL: return R.string.error_email;
            case INVALID_PHONE: return R.string.error_phone;
            case INVALID_DATE: return R.string.error_birth_date;
            case TOO_YOUNG: return R.string.error_too_young;
            case TOO_SHORT: return R.string.error_password_length;
            case PASSWORDS_DIFFER: return R.string.error_password_match;
            case MUST_AGREE: return R.string.error_must_agree;
            default: return R.string.error_required;
        }
    }

    protected void clearErrors(int... layoutIds) {
        for (int id : layoutIds) ((TextInputLayout) findViewById(id)).setError(null);
    }

    protected String text(int inputId) {
        TextInputEditText input = findViewById(inputId);
        return input.getText() == null ? "" : input.getText().toString();
    }

    private void setLoading(boolean loading) {
        enable(findViewById(R.id.authSheet), !loading);
        findViewById(R.id.authProgress).setVisibility(loading ? View.VISIBLE : View.GONE);
    }

    private void enable(View view, boolean enabled) {
        view.setEnabled(enabled);
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) enable(group.getChildAt(i), enabled);
        }
    }

    @SuppressWarnings("deprecation")
    private void openDashboard() {
        startActivity(new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        overridePendingTransition(R.anim.fade_in, R.anim.fade_out);
        finish();
    }
}
