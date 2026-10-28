package com.example.co_live.ui;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.FragmentManager;
import androidx.lifecycle.ViewModelProvider;
import com.example.co_live.R;
import com.example.co_live.model.Chore;
import com.example.co_live.model.Roommate;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import java.text.DateFormat;
import java.util.Date;
import java.util.List;

/** One roommate's profile: points, open chores and balance (UML viewMyChores / viewBalance). */
public class RoommateSheet extends BottomSheetDialogFragment {
    private static final String TAG = "roommate";
    private static final String ARG_UID = "uid";

    public static void open(FragmentManager fm, String uid) {
        if (fm.findFragmentByTag(TAG) != null) return;
        RoommateSheet sheet = new RoommateSheet();
        Bundle args = new Bundle();
        args.putString(ARG_UID, uid);
        sheet.setArguments(args);
        sheet.show(fm, TAG);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.sheet_roommate, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        SessionViewModel session = new ViewModelProvider(requireActivity()).get(SessionViewModel.class);
        session.state().observe(getViewLifecycleOwner(), state -> bind(view, state));
    }

    private void bind(View view, HouseholdState state) {
        String uid = getArguments() == null ? null : getArguments().getString(ARG_UID);
        Roommate roommate = state.isReady() ? state.roommate(uid) : null;
        if (roommate == null) {
            dismissAllowingStateLoss();
            return;
        }
        Ui.bindAvatar(view.findViewById(R.id.sheetRoommateAvatar), roommate, uid);
        boolean isMe = uid.equals(state.myUid);
        ((TextView) view.findViewById(R.id.sheetRoommateName)).setText(
                isMe ? getString(R.string.roommate_you, roommate.getLabel()) : roommate.getLabel());
        ((TextView) view.findViewById(R.id.sheetRoommateEmail)).setText(roommate.getEmail() == null ? "" : roommate.getEmail());
        String role = getString(roommate.isAdmin() ? R.string.household_role_admin : R.string.household_role_member);
        ((TextView) view.findViewById(R.id.sheetRoommateJoined)).setText(roommate.getJoinDate() == null ? role
                : getString(R.string.roommate_joined, role,
                        DateFormat.getDateInstance(DateFormat.MEDIUM).format(roommate.getJoinDate())));
        ((TextView) view.findViewById(R.id.sheetRoommatePoints)).setText(String.valueOf(roommate.getChorePoints()));
        List<Chore> open = state.openChoresFor(uid);
        ((TextView) view.findViewById(R.id.sheetRoommateOpen)).setText(String.valueOf(open.size()));
        // Net position on open bills: "+" means the household owes them, "-" means they owe.
        long balance = Math.round(roommate.getBalance() * 100);
        ((TextView) view.findViewById(R.id.sheetRoommateBalance)).setText(
                balance > 0 ? "+" + Ui.money(balance) : Ui.money(balance));

        StringBuilder lines = new StringBuilder();
        Date now = new Date();
        for (Chore chore : open) {
            if (lines.length() > 0) lines.append('\n');
            lines.append("• ").append(chore.getTitle()).append("  ·  ").append(Ui.dueLabel(requireContext(), chore, now));
        }
        ((TextView) view.findViewById(R.id.sheetRoommateChores)).setText(
                lines.length() == 0 ? getString(R.string.roommate_no_chores) : lines.toString());
    }
}
