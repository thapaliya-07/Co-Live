package com.example.co_live;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.Espresso.pressBack;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.action.ViewActions.closeSoftKeyboard;
import static androidx.test.espresso.action.ViewActions.replaceText;
import static androidx.test.espresso.action.ViewActions.scrollTo;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.RootMatchers.isDialog;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.hamcrest.CoreMatchers.allOf;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import android.app.Activity;
import android.view.View;
import androidx.test.core.app.ActivityScenario;
import androidx.test.espresso.PerformException;
import androidx.test.espresso.ViewInteraction;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry;
import androidx.test.runner.lifecycle.Stage;
import com.example.co_live.data.InviteCodes;
import com.example.co_live.testing.Emulators;
import com.example.co_live.testing.Wait;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.auth.FirebaseAuth;
import java.util.UUID;
import org.hamcrest.Description;
import org.hamcrest.Matcher;
import org.hamcrest.TypeSafeMatcher;
import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * The whole app the way a first-time user meets it, tapping real screens on the device:
 * sign up, set up a home, look around every tab, add a chore, log out, log back in.
 * Needs the Firebase emulators running (see testing/Emulators).
 */
@RunWith(AndroidJUnit4.class)
public class AppJourneyTest {
    @BeforeClass
    public static void connect() throws Exception {
        Emulators.connect();
    }

    @Before
    public void signedOut() {
        Emulators.signOut();
    }

    @After
    public void closeEverything() {
        Emulators.signOut();
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            for (Stage stage : Stage.values()) {
                if (stage == Stage.DESTROYED) continue;
                for (Activity activity : ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(stage)) {
                    activity.finish();
                }
            }
        });
    }

    @Test
    public void openingTheAppSignedOutShowsLogin() throws Exception {
        ActivityScenario.launch(MainActivity.class);
        Wait.until(() -> onView(withId(R.id.submitButton)).check(matches(isDisplayed())));
        onView(withId(R.id.emailInput)).check(matches(isDisplayed()));
    }

    @Test
    public void loginPointsOutMissingDetailsWithoutCallingTheServer() throws Exception {
        ActivityScenario.launch(LoginActivity.class);
        tap(R.id.submitButton);
        onView(withId(R.id.emailLayout)).check(matches(hasError(R.string.error_required)));
        onView(withId(R.id.passwordLayout)).check(matches(hasError(R.string.error_required)));
        assertNull(FirebaseAuth.getInstance().getCurrentUser());
    }

    @Test
    public void signUpCatchesMismatchedPasswords() throws Exception {
        ActivityScenario.launch(LoginActivity.class);
        tap(R.id.navigationButton);
        Wait.until(() -> onView(withId(R.id.confirmPasswordInput)).check(matches(isDisplayed())));
        fillRegistration("Sam Sample", newEmail("sam"), Emulators.PASSWORD, Emulators.PASSWORD + "x");
        tap(R.id.submitButton);
        onView(withId(R.id.confirmPasswordLayout)).check(matches(hasError(R.string.error_password_match)));
        assertNull(FirebaseAuth.getInstance().getCurrentUser());
    }

    @Test
    public void aWrongPasswordGetsAFriendlyMessage() throws Exception {
        Emulators.Account account = Emulators.signUp("Riley Returning");
        Emulators.signOut();
        ActivityScenario.launch(LoginActivity.class);
        type(R.id.emailInput, account.email);
        type(R.id.passwordInput, "not-the-password");
        tap(R.id.submitButton);
        Wait.until(() -> onView(withId(R.id.authError)).check(matches(withText(R.string.auth_error_credentials))));
        assertNull(FirebaseAuth.getInstance().getCurrentUser());
    }

    @Test
    public void aReturningUserLogsInAndOut() throws Exception {
        Emulators.Account account = Emulators.signUp("Riley Returning");
        Emulators.signOut();
        ActivityScenario.launch(LoginActivity.class);
        type(R.id.emailInput, "  " + account.email + " ");
        type(R.id.passwordInput, Emulators.PASSWORD);
        tap(R.id.submitButton);

        Wait.until(() -> onView(withId(R.id.homeGreeting)).check(matches(isDisplayed())));
        assertEquals(account.uid, FirebaseAuth.getInstance().getCurrentUser().getUid());
        // No household yet, so Home offers to create or join one.
        Wait.until(() -> onView(withId(R.id.homeCreate)).check(matches(isDisplayed())));
        onView(withId(R.id.homeJoin)).check(matches(isDisplayed()));

        logOut();
    }

    @Test
    public void aNewUserSignsUpSetsUpAHomeAndFindsTheirWayAround() throws Exception {
        ActivityScenario.launch(LoginActivity.class);
        tap(R.id.navigationButton);
        Wait.until(() -> onView(withId(R.id.fullNameInput)).check(matches(isDisplayed())));
        fillRegistration("Jordan First", newEmail("jordan"), Emulators.PASSWORD, Emulators.PASSWORD);
        tap(R.id.submitButton);

        // Signed up: straight into the app, with a nudge to set up a household.
        Wait.until(() -> onView(withId(R.id.homeCreate)).check(matches(isDisplayed())));
        assertNotNull(FirebaseAuth.getInstance().getCurrentUser());
        tap(R.id.homeCreate);

        Wait.until(() -> onView(withId(R.id.householdName)).check(matches(isDisplayed())));
        type(R.id.householdName, "Espresso House");
        type(R.id.householdAddress, "7 Test Lane");
        tap(R.id.householdSubmit);

        // The household screen shows the new home; going back lands on Home with it filled in.
        Wait.until(() -> onView(withId(R.id.householdDetails)).check(matches(isDisplayed())));
        pressBack();
        Wait.until(() -> onView(withId(R.id.homeHouseName)).check(matches(withText("Espresso House"))));

        // Every tab opens.
        onView(withId(R.id.nav_chores)).perform(click());
        Wait.until(() -> onView(withId(R.id.addChoreButton)).check(matches(isDisplayed())));
        onView(withId(R.id.nav_grocery)).perform(click());
        Wait.until(() -> onView(withId(R.id.groceryQuickAddInput)).check(matches(isDisplayed())));
        onView(withId(R.id.nav_bills)).perform(click());
        Wait.until(() -> onView(withId(R.id.addBillButton)).check(matches(isDisplayed())));
        onView(withId(R.id.nav_roommates)).perform(click());

        // As the admin, Roommates shows the invite code to share, matching the one saved.
        String uid = FirebaseAuth.getInstance().getCurrentUser().getUid();
        String hid = Emulators.read("users/" + uid).getString("householdId");
        String code = Emulators.read("households/" + hid).getString("inviteCode");
        Wait.until(() -> onView(withId(R.id.inviteCode)).check(matches(withText(InviteCodes.format(code)))));
        onView(withId(R.id.shareInvite)).check(matches(isDisplayed()));

        // Add a chore from the Chores tab; it is ours, because we are the only roommate.
        onView(withId(R.id.nav_chores)).perform(click());
        Wait.until(() -> onView(withId(R.id.addChoreButton)).check(matches(isDisplayed())));
        onView(withId(R.id.addChoreButton)).perform(click());
        Wait.until(() -> onView(withId(R.id.choreTitleInput)).check(matches(isDisplayed())));
        onView(withId(R.id.choreTitleInput)).perform(replaceText("Water the plants"), closeSoftKeyboard());
        tap(R.id.saveChoreButton);
        Wait.until(() -> onView(allOf(withText("Water the plants"), isDisplayed())).check(matches(isDisplayed())));

        onView(withId(R.id.nav_home)).perform(click());
        logOut();
    }

    private static void logOut() throws Exception {
        onView(withId(R.id.nav_home)).perform(click());
        Wait.until(() -> onView(withId(R.id.homeAvatar)).check(matches(isDisplayed())));
        onView(withId(R.id.homeAvatar)).perform(click());
        onView(withText(R.string.logout)).inRoot(isDialog()).perform(click());
        Wait.until(() -> onView(withId(R.id.submitButton)).check(matches(isDisplayed())));
        assertNull(FirebaseAuth.getInstance().getCurrentUser());
    }

    private static void fillRegistration(String name, String email, String password, String confirmation) {
        type(R.id.fullNameInput, name);
        type(R.id.emailInput, email);
        type(R.id.phoneInput, "555 0100");
        type(R.id.passwordInput, password);
        type(R.id.confirmPasswordInput, confirmation);
    }

    private static String newEmail(String name) {
        return name + "-" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
    }

    private static void type(int id, String text) {
        reveal(onView(withId(id))).perform(replaceText(text), closeSoftKeyboard());
    }

    private static void tap(int id) {
        reveal(onView(withId(id))).perform(click());
    }

    /** Scrolls a field or button into view on small screens; views outside a scroll view are left as they are. */
    private static ViewInteraction reveal(ViewInteraction view) {
        try {
            view.perform(scrollTo());
        } catch (PerformException notInAScrollView) {
            // Already on screen.
        }
        return view;
    }

    private static Matcher<View> hasError(int message) {
        return new TypeSafeMatcher<View>() {
            @Override
            protected boolean matchesSafely(View view) {
                if (!(view instanceof TextInputLayout)) return false;
                CharSequence error = ((TextInputLayout) view).getError();
                return error != null && error.toString().equals(view.getResources().getString(message));
            }

            @Override
            public void describeTo(Description description) {
                description.appendText("a field showing the error text with id " + message);
            }
        };
    }
}
