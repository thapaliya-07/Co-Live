package com.example.co_live.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.example.co_live.HouseholdDashboardActivity;
import com.example.co_live.R;
import com.example.co_live.data.InviteCodes;
import com.google.android.material.button.MaterialButton;

/** Roommates tab (UML Roommate): who lives here, their chore points and how to invite more. */
public class RoommatesFragment extends Fragment {
    private SessionViewModel session;
    private RoommateAdapter adapter;
    private RecyclerView list;
    private boolean animatedOnce;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_roommates, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        Ui.padForStatusBar(view.findViewById(R.id.roommatesContent));
        session = new ViewModelProvider(requireActivity()).get(SessionViewModel.class);
        list = view.findViewById(R.id.roommatesList);
        adapter = new RoommateAdapter(roommate -> RoommateSheet.open(getChildFragmentManager(), roommate.getUserId()));
        list.setLayoutManager(new LinearLayoutManager(requireContext()));
        list.setAdapter(adapter);
        view.findViewById(R.id.shareInvite).setOnClickListener(v -> shareInvite(session.current()));
        view.findViewById(R.id.manageHousehold).setOnClickListener(v -> openHousehold());
        session.state().observe(getViewLifecycleOwner(), state -> render(view, state));
    }

    private void render(View view, HouseholdState state) {
        if (state == null) return;
        view.findViewById(R.id.roommatesLoading)
                .setVisibility(state.status == HouseholdState.Status.LOADING ? View.VISIBLE : View.GONE);
        View scroll = view.findViewById(R.id.roommatesScroll);
        View empty = view.findViewById(R.id.roommatesEmpty);
        if (!state.isReady()) {
            scroll.setVisibility(View.GONE);
            if (state.status == HouseholdState.Status.NO_HOUSEHOLD) {
                showEmpty(empty, R.string.empty_no_household_title, R.string.empty_no_household_body,
                        R.string.set_up_household, v -> openHousehold());
            } else if (state.status == HouseholdState.Status.ERROR) {
                showEmpty(empty, R.string.empty_error_title, R.string.empty_error_body, R.string.try_again,
                        v -> session.retry());
            } else {
                empty.setVisibility(View.GONE);
            }
            return;
        }
        empty.setVisibility(View.GONE);
        Ui.fade(scroll, true);
        int count = state.roommates.size();
        ((TextView) view.findViewById(R.id.roommatesSubtitle)).setText(
                getResources().getQuantityString(R.plurals.roommates_subtitle, count, state.name, count));
        ((TextView) view.findViewById(R.id.inviteCode)).setText(InviteCodes.format(state.inviteCode));
        boolean admin = state.amAdmin();
        // Only the admin can share the code; everyone else sees who to ask.
        view.findViewById(R.id.inviteCode).setVisibility(admin ? View.VISIBLE : View.GONE);
        view.findViewById(R.id.shareInvite).setVisibility(admin ? View.VISIBLE : View.GONE);
        ((TextView) view.findViewById(R.id.inviteHint)).setText(admin ? R.string.invite_card_body : R.string.invite_card_member);
        adapter.submit(state);
        if (!animatedOnce) {
            animatedOnce = true;
            list.scheduleLayoutAnimation();
        }
    }

    private void showEmpty(View empty, int title, int body, int action, View.OnClickListener onAction) {
        ((ImageView) empty.findViewById(R.id.emptyIcon)).setImageResource(R.drawable.ic_people);
        ((TextView) empty.findViewById(R.id.emptyTitle)).setText(title);
        ((TextView) empty.findViewById(R.id.emptyBody)).setText(body);
        MaterialButton button = empty.findViewById(R.id.emptyAction);
        button.setVisibility(View.VISIBLE);
        button.setText(action);
        button.setOnClickListener(onAction);
        Ui.fade(empty, true);
    }

    private void shareInvite(HouseholdState state) {
        if (!state.isReady() || !state.amAdmin() || state.inviteCode == null) return;
        Intent share = new Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, getString(R.string.household_share_message, InviteCodes.format(state.inviteCode)));
        startActivity(Intent.createChooser(share, getString(R.string.share_invite)));
    }

    private void openHousehold() {
        startActivity(new Intent(requireContext(), HouseholdDashboardActivity.class));
    }
}
