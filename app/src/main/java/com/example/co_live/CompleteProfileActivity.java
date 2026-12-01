package com.example.co_live;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;
import com.example.co_live.auth.AgePolicy;
import com.example.co_live.auth.AuthScreen;
import com.example.co_live.auth.BirthDate;
import com.example.co_live.auth.BirthDateField;
import com.example.co_live.auth.ProfileFields;
import com.example.co_live.auth.TermsAgreement;
import com.example.co_live.ui.Motion;
import com.google.android.gms.tasks.Task;
import com.google.firebase.FirebaseNetworkException;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreException;
import com.google.firebase.firestore.SetOptions;

/**
 * One more step for accounts made before Co-Live asked for a date of birth, or after the
 * guidelines change: pick the date (if missing), agree, continue. Saved in users/{uid}.
 */
public class CompleteProfileActivity extends AppCompatActivity {
    private static final String EXTRA_HAS_BIRTH_DATE = "has_birth_date";

    private AuthRequestViewModel state;
    private BirthDateField birthDate;
    private TermsAgreement terms;
    private boolean needsBirthDate;

    public static Intent intent(Context context, boolean hasBirthDate) {
        return new Intent(context, CompleteProfileActivity.class).putExtra(EXTRA_HAS_BIRTH_DATE, hasBirthDate);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (FirebaseAuth.getInstance().getCurrentUser() == null) {
            openNext(LoginActivity.class);
            return;
        }
        setContentView(R.layout.activity_complete_profile);
        needsBirthDate = !getIntent().getBooleanExtra(EXTRA_HAS_BIRTH_DATE, false);
        findViewById(R.id.birthDateLayout).setVisibility(needsBirthDate ? View.VISIBLE : View.GONE);
        AuthScreen.setUp(this, savedInstanceState, true);
        state = new ViewModelProvider(this).get(AuthRequestViewModel.class);
        birthDate = new BirthDateField(this, savedInstanceState);
        terms = new TermsAgreement(this);
        findViewById(R.id.submitButton).setOnClickListener(v -> submit());
        findViewById(R.id.navigationButton).setOnClickListener(v -> {
            FirebaseAuth.getInstance().signOut();
            openNext(LoginActivity.class);
        });
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (state != null && state.request != null) {
            setLoading(true);
            observe(state.request);
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (birthDate != null) birthDate.save(outState);
    }

    private void submit() {
        if (state.request != null) return;
        birthDate.layout().setError(null);
        View firstProblem = null;
        BirthDate chosen = needsBirthDate ? birthDate.value() : null;
        if (needsBirthDate) {
            AgePolicy.Result age = AgePolicy.check(chosen, BirthDateField.today());
            if (age != AgePolicy.Result.OK) {
                birthDate.layout().setError(getString(age == AgePolicy.Result.MISSING ? R.string.error_required
                        : age == AgePolicy.Result.TOO_YOUNG ? R.string.error_too_young : R.string.error_birth_date));
                firstProblem = birthDate.layout();
            }
        }
        if (!terms.isAgreed()) {
            terms.showError();
            if (firstProblem == null) firstProblem = terms.view();
        }
        if (firstProblem != null) {
            Motion.shake(firstProblem);
            return;
        }
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) {
            openNext(LoginActivity.class);
            return;
        }
        ((TextView) findViewById(R.id.authError)).setText("");
        setLoading(true);
        state.request = FirebaseFirestore.getInstance().collection("users").document(user.getUid())
                .set(ProfileFields.completion(user.getUid(), chosen, FieldValue.serverTimestamp()), SetOptions.merge());
        observe(state.request);
    }

    private void observe(Task<?> request) {
        request.addOnCompleteListener(this, task -> {
            if (state.request != task) return;
            state.request = null;
            setLoading(false);
            if (task.isSuccessful()) {
                Motion.confirm(findViewById(R.id.submitButton));
                openNext(MainActivity.class);
                return;
            }
            Exception error = task.getException();
            boolean offline = error instanceof FirebaseNetworkException || (error instanceof FirebaseFirestoreException
                    && ((FirebaseFirestoreException) error).getCode() == FirebaseFirestoreException.Code.UNAVAILABLE);
            TextView message = findViewById(R.id.authError);
            message.setText(offline ? R.string.error_offline : R.string.error_generic);
            Motion.shake(message);
        });
    }

    private void setLoading(boolean loading) {
        enable(findViewById(R.id.authSheet), !loading);
        findViewById(R.id.authProgress).setVisibility(loading ? View.VISIBLE : View.GONE);
    }

    private static void enable(View view, boolean enabled) {
        view.setEnabled(enabled);
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) enable(group.getChildAt(i), enabled);
        }
    }

    @SuppressWarnings("deprecation")
    private void openNext(Class<?> next) {
        startActivity(new Intent(this, next).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        overridePendingTransition(R.anim.fade_in, R.anim.fade_out);
        finish();
    }
}
