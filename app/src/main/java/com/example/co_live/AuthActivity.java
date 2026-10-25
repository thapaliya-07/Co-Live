package com.example.co_live;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.FirebaseNetworkException;
import com.google.firebase.FirebaseTooManyRequestsException;
import com.google.firebase.auth.*;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.SetOptions;
import java.util.HashMap;
import java.util.Map;

/** Shared request UI and lifecycle handling for authentication forms. */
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

    protected void submitAuthentication(String email, String password, boolean register) {
        submitAuthentication(email, password, register, null, null);
    }

    /** Registration also saves the name and phone so roommates see a real name, not an email. */
    protected void submitAuthentication(String email, String password, boolean register,
            String fullName, String phone) {
        if (isSubmitting()) return;
        ((TextView) findViewById(R.id.authError)).setText("");
        setLoading(true);
        state.request = register
                ? auth.createUserWithEmailAndPassword(email, password)
                        .onSuccessTask(result -> saveProfile(result, fullName, phone))
                : auth.signInWithEmailAndPassword(email, password);
        observe(state.request);
    }

    private Task<AuthResult> saveProfile(AuthResult result, String fullName, String phone) {
        FirebaseUser user = result.getUser();
        if (user == null || fullName == null) return Tasks.forResult(result);
        Map<String, Object> profile = new HashMap<>();
        profile.put("uid", user.getUid());
        profile.put("displayName", fullName);
        profile.put("phone", phone);
        profile.put("updatedAt", FieldValue.serverTimestamp());
        Task<Void> name = user.updateProfile(new UserProfileChangeRequest.Builder().setDisplayName(fullName).build());
        Task<Void> saved = FirebaseFirestore.getInstance().collection("users").document(user.getUid())
                .set(profile, SetOptions.merge());
        // The account exists either way; a failed profile save must not look like a failed sign-up.
        return Tasks.whenAll(name, saved).continueWith(ignored -> result);
    }

    private void observe(Task<AuthResult> request) {
        // Removed automatically on stop; onStart reconnects to the retained task.
        request.addOnCompleteListener(this, task -> {
            if (state.request != task) return;
            state.request = null;
            setLoading(false);
            if (task.isSuccessful() && auth.getCurrentUser() != null) {
                openDashboard();
            } else {
                ((TextView) findViewById(R.id.authError)).setText(errorMessage(task.getException()));
            }
        });
    }

    private int errorMessage(Exception error) {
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

    private void setLoading(boolean loading) {
        enable(findViewById(R.id.authRoot), !loading);
        findViewById(R.id.authProgress).setVisibility(loading ? View.VISIBLE : View.GONE);
    }

    private void enable(View view, boolean enabled) {
        view.setEnabled(enabled);
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) enable(group.getChildAt(i), enabled);
        }
    }

    private void openDashboard() {
        startActivity(new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        finish();
    }
}

