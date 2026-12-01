package com.example.co_live.ui;

import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.FragmentManager;
import androidx.lifecycle.ViewModelProvider;
import com.example.co_live.AuthActivity;
import com.example.co_live.R;
import com.example.co_live.auth.AuthForms;
import com.example.co_live.auth.ProfileEdits;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.UserProfileChangeRequest;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.SetOptions;
import com.google.firebase.firestore.WriteBatch;

/**
 * Edit profile (test case PRO-02 TC2/TC3): changes your name on the account, in users/{uid}, and
 * on your household membership, so roommates see the new name straight away. Photo and phone are
 * not part of the profile (no Firebase Storage; phone was dropped from sign-up).
 */
public class EditProfileSheet extends BottomSheetDialogFragment {
    public static final String TAG = "edit_profile";
    /** HomeFragment listens for this to refresh the greeting. */
    public static final String RESULT = "profile_changed";

    private boolean saving;

    public static void open(FragmentManager fm) {
        if (fm.findFragmentByTag(TAG) == null) new EditProfileSheet().show(fm, TAG);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.sheet_edit_profile, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) {
            dismiss();
            return;
        }
        TextInputEditText input = view.findViewById(R.id.editNameInput);
        if (savedInstanceState == null) {
            HouseholdState state = new ViewModelProvider(requireActivity()).get(SessionViewModel.class).current();
            String name = state != null && state.me() != null ? state.me().getDisplayName() : user.getDisplayName();
            input.setText(name);
            if (name != null) input.setSelection(name.length());
        }
        view.findViewById(R.id.editNameSave).setOnClickListener(v -> save(view));
        input.setOnEditorActionListener((v, action, event) -> {
            if (action != EditorInfo.IME_ACTION_DONE) return false;
            save(view);
            return true;
        });
    }

    private void save(View view) {
        if (saving) return;
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) return;
        TextInputLayout layout = view.findViewById(R.id.editNameLayout);
        TextView error = view.findViewById(R.id.editNameError);
        layout.setError(null);
        error.setText("");
        TextInputEditText input = view.findViewById(R.id.editNameInput);
        String name = input.getText() == null ? "" : input.getText().toString();
        AuthForms.Problem problem = ProfileEdits.nameProblem(name);
        if (problem != null) {
            layout.setError(getString(AuthActivity.messageFor(problem)));
            Motion.shake(layout);
            return;
        }
        String clean = name.trim();
        setSaving(view, true);

        FirebaseFirestore db = FirebaseFirestore.getInstance();
        WriteBatch batch = db.batch();
        batch.set(db.collection("users").document(user.getUid()),
                ProfileEdits.nameChange(clean, FieldValue.serverTimestamp()), SetOptions.merge());
        HouseholdState state = new ViewModelProvider(requireActivity()).get(SessionViewModel.class).current();
        if (state != null && state.householdId != null && state.me() != null) {
            // The rules let you change only your own displayName on your membership.
            batch.update(db.collection("households").document(state.householdId)
                    .collection("members").document(user.getUid()), "displayName", clean);
        }
        Task<Void> account = user.updateProfile(new UserProfileChangeRequest.Builder().setDisplayName(clean).build());
        Tasks.whenAll(account, batch.commit()).addOnCompleteListener(requireActivity(), task -> {
            if (!isAdded()) return;
            setSaving(view, false);
            if (!task.isSuccessful()) {
                Exception failure = account.getException() != null ? account.getException() : task.getException();
                Log.w(TAG, "Profile was not saved", failure);
                error.setText(account.getException() != null
                        ? getString(AuthActivity.errorMessage(account.getException()))
                        : Errors.message(requireContext(), unwrap(task.getException())));
                Motion.shake(error);
                return;
            }
            getParentFragmentManager().setFragmentResult(RESULT, new Bundle());
            Toast.makeText(requireContext(), R.string.profile_saved, Toast.LENGTH_SHORT).show();
            dismiss();
        });
    }

    private static Exception unwrap(Exception error) {
        // Tasks.whenAll wraps the first failure; Errors wants the Firestore exception itself.
        return error != null && error.getCause() instanceof Exception ? (Exception) error.getCause() : error;
    }

    private void setSaving(View view, boolean on) {
        saving = on;
        view.findViewById(R.id.editNameSave).setEnabled(!on);
        view.findViewById(R.id.editNameLayout).setEnabled(!on);
    }
}
