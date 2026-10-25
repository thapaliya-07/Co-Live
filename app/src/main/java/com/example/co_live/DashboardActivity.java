package com.example.co_live;

import android.content.Intent;
import android.os.Bundle;
import android.widget.TextView;
import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

public class DashboardActivity extends AppCompatActivity {
    private FirebaseAuth auth;
    private boolean redirecting;
    private final FirebaseAuth.AuthStateListener listener = firebaseAuth -> refreshSession();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        auth = FirebaseAuth.getInstance();
        if (auth.getCurrentUser() == null) {
            openLogin();
            return;
        }
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_dashboard);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.dashboardRoot), (view, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        findViewById(R.id.logoutButton).setOnClickListener(view -> {
            auth.signOut();
            openLogin();
        });
        findViewById(R.id.householdButton).setOnClickListener(view ->
                startActivity(new Intent(this, HouseholdDashboardActivity.class)));
        findViewById(R.id.billsButton).setOnClickListener(view ->
                startActivity(new Intent(this, BillsActivity.class)));
        refreshSession();
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (!redirecting) {
            refreshSession();
            auth.addAuthStateListener(listener);
        }
    }

    @Override
    protected void onStop() {
        auth.removeAuthStateListener(listener);
        super.onStop();
    }

    private void refreshSession() {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) {
            openLogin();
        } else if (!redirecting) {
            ((TextView) findViewById(R.id.welcomeMessage))
                    .setText(getString(R.string.dashboard_welcome, user.getEmail()));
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

