package com.example.co_live.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.FragmentManager;
import androidx.lifecycle.ViewModelProvider;
import com.example.co_live.HouseholdDashboardActivity;
import com.example.co_live.MainActivity;
import com.example.co_live.R;
import com.example.co_live.model.Roommate;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

/** Your profile (UML User): name and email, with edit profile, change email, household and log out. */
public class ProfileSheet extends BottomSheetDialogFragment {
    public static final String TAG = "profile";

    public static void open(FragmentManager fm) {
        if (fm.findFragmentByTag(TAG) == null) new ProfileSheet().show(fm, TAG);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.sheet_profile, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) {
            dismiss();
            return;
        }
        SessionViewModel session = new ViewModelProvider(requireActivity()).get(SessionViewModel.class);
        HouseholdState state = session.current();
        Roommate me = state == null ? null : state.me();
        String name = me != null ? me.getLabel() : user.getDisplayName();
        if (name == null || name.trim().isEmpty()) name = getString(R.string.app_name);

        TextView avatar = view.findViewById(R.id.profileAvatar);
        Ui.bindAvatar(avatar, me, user.getUid());
        if (me == null) avatar.setText(name.substring(0, 1).toUpperCase());
        ((TextView) view.findViewById(R.id.profileName)).setText(name);
        ((TextView) view.findViewById(R.id.profileEmail)).setText(user.getEmail());

        // The sheets open from the parent so they outlive this one closing.
        FragmentManager parent = getParentFragmentManager();
        view.findViewById(R.id.profileEdit).setOnClickListener(v -> {
            dismiss();
            EditProfileSheet.open(parent);
        });
        view.findViewById(R.id.profileChangeEmail).setOnClickListener(v -> {
            dismiss();
            ChangeEmailSheet.open(parent);
        });
        view.findViewById(R.id.profileHousehold).setOnClickListener(v -> {
            dismiss();
            startActivity(new Intent(requireContext(), HouseholdDashboardActivity.class));
        });
        view.findViewById(R.id.profileLogout).setOnClickListener(v -> {
            dismiss();
            if (getActivity() instanceof MainActivity) ((MainActivity) getActivity()).signOut();
        });
    }
}
