package com.example.co_live.ui;

import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.FragmentManager;
import com.example.co_live.AuthActivity;
import com.example.co_live.R;
import com.example.co_live.auth.AuthForms;
import com.example.co_live.auth.ProfileEdits;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.auth.EmailAuthProvider;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException;
import com.google.firebase.auth.FirebaseUser;
import java.util.Map;

/**
 * Change email (test case PRO-02 TC4). Firebase wants the current password first, then emails a
 * link to the new address; the email only changes once that link is tapped, so a typo can never
 * lock anyone out of their account.
 */
public class ChangeEmailSheet extends BottomSheetDialogFragment {
    public static final String TAG = "change_email";
    private static final String STATE_SENT_TO = "sent_to";

    private String sentTo;
    private boolean sending;

    public static void open(FragmentManager fm) {
        if (fm.findFragmentByTag(TAG) == null) new ChangeEmailSheet().show(fm, TAG);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.sheet_change_email, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        view.findViewById(R.id.changeEmailSave).setOnClickListener(v -> onButton(view));
        TextInputEditText password = view.findViewById(R.id.changeEmailPasswordInput);
        password.setOnEditorActionListener((v, action, event) -> {
            if (action != EditorInfo.IME_ACTION_SEND) return false;
            onButton(view);
            return true;
        });
        if (savedInstanceState != null) sentTo = savedInstanceState.getString(STATE_SENT_TO);
        if (sentTo != null) showSent(view, false);
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (sentTo != null) outState.putString(STATE_SENT_TO, sentTo);
    }

    private void onButton(View view) {
        if (sentTo != null) {
            dismiss();
            return;
        }
        if (sending) return;
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null || user.getEmail() == null) return;
        TextInputLayout emailLayout = view.findViewById(R.id.changeEmailNewLayout);
        TextInputLayout passwordLayout = view.findViewById(R.id.changeEmailPasswordLayout);
        TextView error = view.findViewById(R.id.changeEmailError);
        emailLayout.setError(null);
        passwordLayout.setError(null);
        error.setText("");
        String newEmail = text(view, R.id.changeEmailNewInput).trim();
        String password = text(view, R.id.changeEmailPasswordInput);
        Map<AuthForms.Field, AuthForms.Problem> problems =
                ProfileEdits.checkEmailChange(user.getEmail(), newEmail, password);
        if (!problems.isEmpty()) {
            AuthForms.Problem email = problems.get(AuthForms.Field.EMAIL);
            AuthForms.Problem pass = problems.get(AuthForms.Field.PASSWORD);
            if (email != null) emailLayout.setError(getString(AuthActivity.messageFor(email)));
            if (pass != null) passwordLayout.setError(getString(AuthActivity.messageFor(pass)));
            Motion.shake(email != null ? emailLayout : passwordLayout);
            return;
        }
        setSending(view, true);
        boolean[] passwordChecked = {false};
        user.reauthenticate(EmailAuthProvider.getCredential(user.getEmail(), password))
                .onSuccessTask(ignored -> {
                    passwordChecked[0] = true;
                    return user.verifyBeforeUpdateEmail(newEmail);
                })
                .addOnCompleteListener(requireActivity(), task -> {
                    if (!isAdded()) return;
                    setSending(view, false);
                    Exception failure = task.getException();
                    if (failure == null) {
                        Log.i(TAG, "Verification link sent to the new email");
                        sentTo = newEmail;
                        showSent(view, true);
                        return;
                    }
                    Log.w(TAG, "Email was not changed", failure);
                    if (!passwordChecked[0] && failure instanceof FirebaseAuthInvalidCredentialsException) {
                        passwordLayout.setError(getString(R.string.change_email_wrong_password));
                        Motion.shake(passwordLayout);
                    } else {
                        error.setText(AuthActivity.errorMessage(failure));
                        Motion.shake(error);
                    }
                });
    }

    private static String text(View view, int id) {
        TextInputEditText input = view.findViewById(id);
        return input.getText() == null ? "" : input.getText().toString();
    }

    private void setSending(View view, boolean on) {
        sending = on;
        view.findViewById(R.id.changeEmailSave).setEnabled(!on);
        view.findViewById(R.id.changeEmailNewLayout).setEnabled(!on);
        view.findViewById(R.id.changeEmailPasswordLayout).setEnabled(!on);
    }

    /** The fields fold away and the message becomes the "check your inbox" note, in place. */
    private void showSent(View view, boolean animate) {
        View[] fields = {view.findViewById(R.id.changeEmailNewLayout), view.findViewById(R.id.changeEmailPasswordLayout)};
        TextView body = view.findViewById(R.id.changeEmailBody);
        ImageView icon = view.findViewById(R.id.changeEmailIcon);
        MaterialButton button = view.findViewById(R.id.changeEmailSave);
        body.setText(getString(R.string.change_email_sent, sentTo));
        button.setText(R.string.change_email_done);
        for (View field : fields) {
            if (animate && Motion.enabled(view.getContext())) {
                field.animate().alpha(0f).setDuration(Motion.SHORT).withEndAction(() -> field.setVisibility(View.GONE)).start();
            } else {
                field.setVisibility(View.GONE);
            }
        }
        if (animate && Motion.enabled(view.getContext())) {
            Motion.pop(icon, 0);
            Motion.confirm(button);
        }
    }
}
