package com.example.co_live;

import android.content.Intent;
import android.os.Bundle;
import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import android.os.Handler;
import android.os.Looper;
import android.view.animation.AccelerateInterpolator;
import androidx.core.splashscreen.SplashScreen;
import androidx.core.splashscreen.SplashScreenViewProvider;
import com.example.co_live.auth.ProfileGate;
import com.example.co_live.ui.Motion;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;
import androidx.lifecycle.ViewModelProvider;
import com.example.co_live.ui.BillsFragment;
import com.example.co_live.ui.BoardSeen;
import com.example.co_live.ui.ChoresFragment;
import com.example.co_live.ui.GroceryFragment;
import com.example.co_live.ui.HouseholdState;
import com.example.co_live.ui.HomeFragment;
import com.example.co_live.ui.RoommatesFragment;
import com.example.co_live.ui.SessionViewModel;
import com.google.android.material.badge.BadgeDrawable;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.firebase.auth.FirebaseAuth;

/**
 * App shell and launcher: routes to login while the splash screen is up, then hosts the tabs.
 * Each teammate's feature lives in its own fragment, so adding a screen means adding a tab here.
 */
public class MainActivity extends AppCompatActivity {
    private static final String[] TAGS = {"home", "chores", "grocery", "bills", "roommates"};

    private FirebaseAuth auth;
    private SessionViewModel session;
    private BottomNavigationView nav;
    private boolean redirecting;
    private final FirebaseAuth.AuthStateListener authListener = firebaseAuth -> {
        if (firebaseAuth.getCurrentUser() == null) openLogin();
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        SplashScreen splash = SplashScreen.installSplashScreen(this);
        super.onCreate(savedInstanceState);
        auth = FirebaseAuth.getInstance();
        if (auth.getCurrentUser() == null) {
            openLogin();
            return;
        }
        splash.setOnExitAnimationListener(this::fadeOutSplash);
        if (savedInstanceState == null) checkProfile(splash, auth.getCurrentUser().getUid());
        // Signed in already means they know the app; signing out later goes straight to sign in.
        if (!WelcomeActivity.seen(this)) WelcomeActivity.markSeen(this);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_main);
        session = new ViewModelProvider(this).get(SessionViewModel.class);
        nav = findViewById(R.id.bottomNav);
        nav.setOnItemSelectedListener(item -> {
            show(tagFor(item.getItemId()));
            nav.post(() -> updateBadges(session.current()));
            return true;
        });
        // Tapping the current tab again does nothing instead of reloading it.
        nav.setOnItemReselectedListener(item -> { });
        show(tagFor(nav.getSelectedItemId()));
        session.state().observe(this, this::updateBadges);
    }

    /** A dot for new board posts on Home, and a count of payments waiting for me on Bills. */
    private void updateBadges(HouseholdState state) {
        // Home shows the newest posts itself, so it only needs the dot while another tab is open.
        boolean onHome = nav.getSelectedItemId() == R.id.nav_home;
        badge(R.id.nav_home, onHome ? 0 : BoardSeen.unseen(this, state), false);
        badge(R.id.nav_bills, state.isReady() ? state.paymentsToConfirm : 0, true);
    }

    private void badge(int menuId, int count, boolean showNumber) {
        if (count <= 0) {
            nav.removeBadge(menuId);
            return;
        }
        BadgeDrawable badge = nav.getOrCreateBadge(menuId);
        if (showNumber) badge.setNumber(count);
        else badge.clearNumber();
        badge.setContentDescriptionNumberless(getString(R.string.badge_new));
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
        if (menuId == R.id.nav_grocery) return "grocery";
        if (menuId == R.id.nav_roommates) return "roommates";
        if (menuId == R.id.nav_bills) return "bills";
        return "home";
    }

    private static Fragment create(String tag) {
        switch (tag) {
            case "chores": return new ChoresFragment();
            case "grocery": return new GroceryFragment();
            case "roommates": return new RoommatesFragment();
            case "bills": return new BillsFragment();
            default: return new HomeFragment();
        }
    }

    /**
     * Older accounts, or everyone after the guidelines change, are asked for the missing details
     * once. The splash stays up while the (usually cached) profile is read, never more than 1.2 s.
     */
    private void checkProfile(SplashScreen splash, String uid) {
        final boolean[] waiting = {true};
        splash.setKeepOnScreenCondition(() -> waiting[0]);
        new Handler(Looper.getMainLooper()).postDelayed(() -> waiting[0] = false, 1200);
        ProfileGate.check(this, uid, (needsCompletion, hasBirthDate) -> {
            waiting[0] = false;
            if (needsCompletion && !isFinishing()) openCompleteProfile(hasBirthDate);
        });
    }

    /** The splash icon lifts and fades while the home screen shows through. */
    private void fadeOutSplash(SplashScreenViewProvider provider) {
        if (!Motion.enabled(this)) {
            provider.remove();
            return;
        }
        float lift = 24 * getResources().getDisplayMetrics().density;
        try {
            provider.getIconView().animate().translationY(-lift).scaleX(0.9f).scaleY(0.9f)
                    .setDuration(Motion.SETTLE).setInterpolator(new AccelerateInterpolator()).start();
        } catch (RuntimeException ignored) {
            // Some launchers start without an icon view; the fade below is enough.
        }
        provider.getView().animate().alpha(0f).setDuration(Motion.SETTLE).withEndAction(provider::remove).start();
    }

    @SuppressWarnings("deprecation")
    private void openCompleteProfile(boolean hasBirthDate) {
        if (redirecting) return;
        auth.removeAuthStateListener(authListener);
        if (session != null) session.stop();
        redirecting = true;
        startActivity(CompleteProfileActivity.intent(this, hasBirthDate)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        overridePendingTransition(R.anim.fade_in, R.anim.fade_out);
        finish();
    }

    @SuppressWarnings("deprecation")
    private void openLogin() {
        if (redirecting) return;
        redirecting = true;
        if (auth != null) auth.removeAuthStateListener(authListener);
        // First-time visitors get a short welcome; everyone after that goes straight to sign in.
        Class<?> next = LaunchRoute.pick(false, WelcomeActivity.seen(this)) == LaunchRoute.WELCOME
                ? WelcomeActivity.class : LoginActivity.class;
        startActivity(new Intent(this, next)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        // A cross-fade from the pine splash into the pine hero reads as one continuous screen.
        overridePendingTransition(R.anim.fade_in, R.anim.fade_out);
        finish();
    }
}
