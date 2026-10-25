package com.example.co_live;

import android.content.Intent;
import android.os.Bundle;
import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.splashscreen.SplashScreen;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;
import androidx.lifecycle.ViewModelProvider;
import com.example.co_live.ui.BillsFragment;
import com.example.co_live.ui.ChoresFragment;
import com.example.co_live.ui.HomeFragment;
import com.example.co_live.ui.RoommatesFragment;
import com.example.co_live.ui.SessionViewModel;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.firebase.auth.FirebaseAuth;

/**
 * App shell and launcher: routes to login while the splash screen is up, then hosts the tabs.
 * Each teammate's feature lives in its own fragment, so adding a screen means adding a tab here.
 */
public class MainActivity extends AppCompatActivity {
    private static final String[] TAGS = {"home", "chores", "roommates", "bills"};

    private FirebaseAuth auth;
    private SessionViewModel session;
    private BottomNavigationView nav;
    private boolean redirecting;
    private final FirebaseAuth.AuthStateListener authListener = firebaseAuth -> {
        if (firebaseAuth.getCurrentUser() == null) openLogin();
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        SplashScreen.installSplashScreen(this);
        super.onCreate(savedInstanceState);
        auth = FirebaseAuth.getInstance();
        if (auth.getCurrentUser() == null) {
            openLogin();
            return;
        }
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_main);
        session = new ViewModelProvider(this).get(SessionViewModel.class);
        nav = findViewById(R.id.bottomNav);
        nav.setOnItemSelectedListener(item -> {
            show(tagFor(item.getItemId()));
            return true;
        });
        // Tapping the current tab again does nothing instead of reloading it.
        nav.setOnItemReselectedListener(item -> { });
        show(tagFor(nav.getSelectedItemId()));
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (redirecting) return;
        auth.addAuthStateListener(authListener);
        if (auth.getCurrentUser() != null) session.start();
    }

    @Override
    protected void onStop() {
        if (!redirecting) {
            auth.removeAuthStateListener(authListener);
            session.stop();
        }
        super.onStop();
    }

    /** Lets a tab send the user to another tab, e.g. "See all chores" on Home. */
    public void openTab(int menuId) {
        if (nav != null) nav.setSelectedItemId(menuId);
    }

    public void signOut() {
        if (session != null) session.stop();
        auth.signOut();
    }

    private void show(String tag) {
        FragmentManager fm = getSupportFragmentManager();
        FragmentTransaction tx = fm.beginTransaction()
                .setReorderingAllowed(true)
                .setCustomAnimations(R.anim.fade_in, R.anim.fade_out);
        for (String other : TAGS) {
            Fragment fragment = fm.findFragmentByTag(other);
            if (fragment != null && !other.equals(tag) && !fragment.isHidden()) tx.hide(fragment);
        }
        Fragment target = fm.findFragmentByTag(tag);
        if (target == null) tx.add(R.id.mainContainer, create(tag), tag);
        else tx.show(target);
        tx.commit();
    }

    private static String tagFor(int menuId) {
        if (menuId == R.id.nav_chores) return "chores";
        if (menuId == R.id.nav_roommates) return "roommates";
        if (menuId == R.id.nav_bills) return "bills";
        return "home";
    }

    private static Fragment create(String tag) {
        switch (tag) {
            case "chores": return new ChoresFragment();
            case "roommates": return new RoommatesFragment();
            case "bills": return new BillsFragment();
            default: return new HomeFragment();
        }
    }

    private void openLogin() {
        if (redirecting) return;
        redirecting = true;
        if (auth != null) auth.removeAuthStateListener(authListener);
        startActivity(new Intent(this, LoginActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        finish();
    }
}
