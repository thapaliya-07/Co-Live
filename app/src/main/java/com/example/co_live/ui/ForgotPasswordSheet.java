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
import com.example.co_live.R;
import com.example.co_live.auth.AuthForms;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.FirebaseNetworkException;
import com.google.firebase.FirebaseTooManyRequestsException;
import com.google.firebase.auth.FirebaseAuth;

/**
 * Forgot password: Firebase emails a reset link. The confirmation reads the same whether or not
 * the email has an account, so nobody can use this sheet to find out who uses Co-Live.
 */
public class ForgotPasswordSheet extends BottomSheetDialogFragment {
    public static final String TAG = "forgot_password";
    private static final String ARG_EMAIL = "email";
    private static final String STATE_SENT_TO = "sent_to";

    private String sentTo;
    private boolean sending;

    public static ForgotPasswordSheet newInstance(String email) {
        ForgotPasswordSheet sheet = new ForgotPasswordSheet();
        Bundle args = new Bundle();
        args.putString(ARG_EMAIL, email);
        sheet.setArguments(args);
        return sheet;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.sheet_forgot_password, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        TextInputEditText input = view.findViewById(R.id.forgotEmailInput);
        if (savedInstanceState == null && getArguments() != null) input.setText(getArguments().getString(ARG_EMAIL));
        view.findViewById(R.id.forgotSend).setOnClickListener(v -> onButton(view));
        input.setOnEditorActionListener((v, action, event) -> {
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
        TextInputLayout layout = view.findViewById(R.id.forgotEmailLayout);
        TextView error = view.findViewById(R.id.forgotError);
        layout.setError(null);
        error.setText("");
        TextInputEditText input = view.findViewById(R.id.forgotEmailInput);
        String email = input.getText() == null ? "" : input.getText().toString().trim();
        AuthForms.Problem problem = AuthForms.emailProblem(email);
        if (problem != null) {
            layout.setError(getString(problem == AuthForms.Problem.REQUIRED ? R.string.error_required : R.string.error_email));
            Motion.shake(layout);
            return;
        }
        setSending(view, true);
        FirebaseAuth.getInstance().sendPasswordResetEmail(email).addOnCompleteListener(requireActivity(), task -> {
            if (!isAdded()) return;
            setSending(view, false);
            Exception failure = task.getException();
            // The screen hides "no such account" on purpose; Logcat still shows the real reason.
            if (failure != null) Log.w(TAG, "Password reset email was not sent", failure);
            else Log.i(TAG, "Firebase accepted the password reset request");
            if (failure instanceof FirebaseNetworkException) {
                error.setText(R.string.auth_error_network);
                Motion.shake(error);
            } else if (failure instanceof FirebaseTooManyRequestsException) {
                error.setText(R.string.auth_error_rate_limit);
                Motion.shake(error);
            } else {
                // Success, and "no such user", look the same on purpose.
                sentTo = email;
                showSent(view, true);
            }
        });
    }

    private void setSending(View view, boolean on) {
        sending = on;
        view.findViewById(R.id.forgotSend).setEnabled(!on);
        view.findViewById(R.id.forgotEmailLayout).setEnabled(!on);
    }

    /** The field folds away and the message turns into the confirmation, in place. */
    private void showSent(View view, boolean animate) {
        View field = view.findViewById(R.id.forgotEmailLayout);
        TextView body = view.findViewById(R.id.forgotBody);
        ImageView icon = view.findViewById(R.id.forgotIcon);
        MaterialButton button = view.findViewById(R.id.forgotSend);
        body.setText(getString(R.string.forgot_sent, sentTo));
        icon.setImageResource(R.drawable.ic_mark_email);
        button.setText(R.string.forgot_done);
        if (animate && Motion.enabled(view.getContext())) {
            field.animate().alpha(0f).setDuration(Motion.SHORT).withEndAction(() -> field.setVisibility(View.GONE)).start();
            Motion.pop(icon, 0);
            Motion.confirm(button);
        } else {
            field.setVisibility(View.GONE);
        }
    }
}
