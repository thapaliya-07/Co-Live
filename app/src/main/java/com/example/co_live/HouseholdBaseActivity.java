package com.example.co_live;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.lifecycle.ViewModelProvider;
import com.google.android.gms.tasks.Task;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestoreException;
import com.example.co_live.data.HouseholdRepository;

public abstract class HouseholdBaseActivity extends AppCompatActivity {
    protected final HouseholdRepository repository = new HouseholdRepository();
    protected FirebaseAuth auth;
    private HouseholdRequestViewModel state;
    private boolean redirecting;
    private final FirebaseAuth.AuthStateListener authListener = firebaseAuth -> {
        if (firebaseAuth.getCurrentUser() == null) openLogin();
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        auth = FirebaseAuth.getInstance();
        state = new ViewModelProvider(this).get(HouseholdRequestViewModel.class);
        if (auth.getCurrentUser() == null) openLogin();
    }

    protected void configureWindow(int layout) {
        EdgeToEdge.enable(this);
        setContentView(layout);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.householdRoot), (view, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout() | WindowInsetsCompat.Type.ime());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (isFinishing()) return;
        if (auth.getCurrentUser() == null) {
            openLogin();
            return;
        }
        auth.addAuthStateListener(authListener);
        if (state.request != null) {
            setLoading(true);
            observe(state.request);
        }
    }

    @Override
    protected void onStop() {
        auth.removeAuthStateListener(authListener);
        super.onStop();
    }

    protected boolean busy() {
        return state.request != null;
    }

    protected void submit(Task<Void> request) {
        state.request = request;
        showError("");
        setLoading(true);
        observe(request);
    }

    private void observe(Task<Void> request) {
        request.addOnCompleteListener(this, task -> {
            if (state.request != task) return;
            state.request = null;
            setLoading(false);
            if (isFinishing() || auth.getCurrentUser() == null) return;
            if (task.isSuccessful()) {
                onHouseholdChanged();
            } else {
                showFailure(task.getException());
            }
        });
    }

    protected void onHouseholdChanged() {
        startActivity(new Intent(this, HouseholdDashboardActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        finish();
    }

    protected void showFailure(Exception error) {
        int message = R.string.household_error;
        if (error instanceof FirebaseFirestoreException) {
            FirebaseFirestoreException e = (FirebaseFirestoreException) error;
            switch (e.getCode()) {
                case ALREADY_EXISTS: message = R.string.household_already_member; break;
                case NOT_FOUND: message = R.string.household_not_found; break;
                case UNAVAILABLE:
                case DEADLINE_EXCEEDED: message = R.string.household_connection_error; break;
                case UNAUTHENTICATED: message = R.string.household_sign_in_again; break;
                case RESOURCE_EXHAUSTED: message = R.string.auth_error_rate_limit; break;
                case INVALID_ARGUMENT: message = R.string.household_invalid_input; break;
                case FAILED_PRECONDITION: message = R.string.household_action_changed; break;
                case PERMISSION_DENIED: message = R.string.household_permission_error; break;
                default: break;
            }
        }
        showError(getString(message));
    }

    protected void showError(String message) {
        ((TextView) findViewById(R.id.householdError)).setText(message);
    }

    private void setLoading(boolean loading) {
        enable(findViewById(R.id.householdContent), !loading);
        findViewById(R.id.householdProgress).setVisibility(loading ? View.VISIBLE : View.GONE);
        onLoadingChanged(loading);
    }

    protected void onLoadingChanged(boolean loading) {
        // Screens can restore additional role-based controls after a request completes.
    }

    private void enable(View view, boolean enabled) {
        view.setEnabled(enabled);
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) enable(group.getChildAt(i), enabled);
        }
    }

    private void openLogin() {
        if (redirecting) return;
        redirecting = true;
        startActivity(new Intent(this, LoginActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        finish();
    }
}

