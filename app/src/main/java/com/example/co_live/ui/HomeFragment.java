package com.example.co_live.ui;

import android.content.Intent;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.example.co_live.CreateHouseholdActivity;
import com.example.co_live.HouseholdDashboardActivity;
import com.example.co_live.JoinHouseholdActivity;
import com.example.co_live.MainActivity;
import com.example.co_live.R;
import com.example.co_live.data.ChoreRepository;
import com.example.co_live.model.Announcement;
import com.example.co_live.model.Chore;
import com.example.co_live.model.Roommate;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Home: a calm summary of today, the user's next chores and the household at a glance. */
public class HomeFragment extends Fragment implements ChoreAdapter.Listener {
    private static final int UP_NEXT = 3;
    private static final int BOARD_PREVIEW = 2;

    private final ChoreRepository repository = new ChoreRepository();
    private SessionViewModel session;
    private ChoreAdapter adapter;
    private AnnouncementAdapter board;
    // Posts newer than this keep their "New" tag while Home is on screen.
    private long boardSeenUpTo = Long.MAX_VALUE;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_home, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        Ui.padForStatusBar(view.findViewById(R.id.homeContent));
        session = new ViewModelProvider(requireActivity()).get(SessionViewModel.class);
        adapter = new ChoreAdapter(this);
        RecyclerView chores = view.findViewById(R.id.homeChores);
        chores.setLayoutManager(new LinearLayoutManager(requireContext()));
        chores.setAdapter(adapter);
        board = new AnnouncementAdapter(post -> BoardSheet.open(getChildFragmentManager()), 4);
        RecyclerView boardList = view.findViewById(R.id.homeBoard);
        boardList.setLayoutManager(new LinearLayoutManager(requireContext()));
        boardList.setAdapter(board);

        ((TextView) view.findViewById(R.id.homeDate)).setText(DateFormat.format(
                DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEEdMMMM"), new Date()));
        view.findViewById(R.id.homeAvatar).setOnClickListener(v -> showProfile());
        view.findViewById(R.id.homeHouseCard).setOnClickListener(v -> {
            if (session.current().isReady()) openTab(R.id.nav_roommates);
        });
        view.findViewById(R.id.homeCreate).setOnClickListener(v ->
                startActivity(new Intent(requireContext(), CreateHouseholdActivity.class)));
        view.findViewById(R.id.homeJoin).setOnClickListener(v ->
                startActivity(new Intent(requireContext(), JoinHouseholdActivity.class)));
        view.findViewById(R.id.homeSeeAll).setOnClickListener(v -> openTab(R.id.nav_chores));
        view.findViewById(R.id.homeOweCard).setOnClickListener(v -> openTab(R.id.nav_bills));
        view.findViewById(R.id.homeGroceryCard).setOnClickListener(v -> openTab(R.id.nav_grocery));
        view.findViewById(R.id.homeBoardSeeAll).setOnClickListener(v -> BoardSheet.open(getChildFragmentManager()));
        view.findViewById(R.id.homeBoardPost).setOnClickListener(v -> PostSheet.open(getChildFragmentManager(), null));
        view.findViewById(R.id.homeAddChore).setOnClickListener(v -> {
            if (getChildFragmentManager().findFragmentByTag(AddChoreSheet.TAG) == null) {
                new AddChoreSheet().show(getChildFragmentManager(), AddChoreSheet.TAG);
            }
        });
        session.state().observe(getViewLifecycleOwner(), state -> render(view, state));
    }

    private void render(View view, HouseholdState state) {
        if (state == null) return;
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        Roommate me = state.me();
        String firstName = me != null ? me.getFirstName() : firstName(user);
        ((TextView) view.findViewById(R.id.homeGreeting)).setText(firstName.isEmpty()
                ? getString(greeting()) : getString(R.string.home_greeting_name, getString(greeting()), firstName));
        TextView avatar = view.findViewById(R.id.homeAvatar);
        if (me != null) {
            Ui.bindAvatar(avatar, me, me.getUserId());
        } else {
            Ui.bindAvatar(avatar, null, user == null ? null : user.getUid());
            avatar.setText(firstName.isEmpty() ? "?" : firstName.substring(0, 1).toUpperCase());
        }

        boolean ready = state.isReady();
        TextView houseName = view.findViewById(R.id.homeHouseName);
        TextView houseInfo = view.findViewById(R.id.homeHouseInfo);
        view.findViewById(R.id.homeSetupActions).setVisibility(
                state.status == HouseholdState.Status.NO_HOUSEHOLD ? View.VISIBLE : View.GONE);
        if (ready) {
            houseName.setText(state.name);
            int count = state.roommates.size();
            String info = getResources().getQuantityString(R.plurals.roommate_count, count, count);
            houseInfo.setText(state.offline ? info + " · " + getString(R.string.offline_short) : info);
        } else if (state.status == HouseholdState.Status.NO_HOUSEHOLD) {
            houseName.setText(R.string.home_setup_title);
            houseInfo.setText(R.string.home_setup_body);
        } else if (state.status == HouseholdState.Status.ERROR) {
            houseName.setText(R.string.empty_error_title);
            houseInfo.setText(R.string.empty_error_body);
        } else {
            houseName.setText(R.string.loading);
            houseInfo.setText("");
        }

        int visible = ready ? View.VISIBLE : View.GONE;
        view.findViewById(R.id.homeStats).setVisibility(visible);
        view.findViewById(R.id.homeStats2).setVisibility(visible);
        view.findViewById(R.id.homeBoardHeader).setVisibility(visible);
        view.findViewById(R.id.homeUpNextHeader).setVisibility(visible);
        view.findViewById(R.id.homeAddChore).setVisibility(visible);
        if (!ready) {
            adapter.submit(new ArrayList<>(), state);
            board.submit(new ArrayList<>(), state, boardSeenUpTo);
            view.findViewById(R.id.homeNothingDue).setVisibility(View.GONE);
            view.findViewById(R.id.homeBoardEmpty).setVisibility(View.GONE);
            return;
        }
        ((TextView) view.findViewById(R.id.homePoints)).setText(String.valueOf(me == null ? 0 : me.getChorePoints()));
        ((TextView) view.findViewById(R.id.homeOpen)).setText(String.valueOf(state.openChores().size()));
        List<Chore> mine = state.openChoresFor(state.myUid);
        List<Chore> upNext = mine.subList(0, Math.min(UP_NEXT, mine.size()));
        adapter.submit(new ArrayList<>(upNext), state);
        view.findViewById(R.id.homeNothingDue).setVisibility(upNext.isEmpty() ? View.VISIBLE : View.GONE);

        long owe = state.iOweCents();
        long owed = state.owedToMeCents();
        ((TextView) view.findViewById(R.id.homeOwe)).setText(Ui.money(owe > 0 ? owe : owed));
        ((TextView) view.findViewById(R.id.homeOweLabel)).setText(owe > 0 ? R.string.stat_you_owe : R.string.stat_owed_to_you);
        ((TextView) view.findViewById(R.id.homeToBuy)).setText(String.valueOf(state.toBuy().size()));

        if (boardSeenUpTo == Long.MAX_VALUE) boardSeenUpTo = BoardSeen.seenUpTo(requireContext(), state.householdId);
        List<Announcement> posts = state.announcements.subList(0, Math.min(BOARD_PREVIEW, state.announcements.size()));
        board.submit(new ArrayList<>(posts), state, boardSeenUpTo);
        view.findViewById(R.id.homeBoardEmpty).setVisibility(posts.isEmpty() ? View.VISIBLE : View.GONE);
        view.findViewById(R.id.homeBoardSeeAll).setVisibility(state.announcements.size() > BOARD_PREVIEW ? View.VISIBLE : View.GONE);
        if (!isHidden()) BoardSeen.markSeen(requireContext(), state.householdId, state.announcements);
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        HouseholdState state = session == null ? null : session.current();
        if (state == null || !state.isReady()) return;
        if (hidden) {
            // Next time Home opens, only posts after now are tagged "New".
            boardSeenUpTo = Long.MAX_VALUE;
        } else {
            View view = getView();
            if (view != null) render(view, state);
        }
    }

    private static int greeting() {
        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        if (hour < 12) return R.string.greeting_morning;
        if (hour < 18) return R.string.greeting_afternoon;
        return R.string.greeting_evening;
    }

    private static String firstName(FirebaseUser user) {
        if (user == null) return "";
        String name = user.getDisplayName();
        if (name == null || name.trim().isEmpty()) return "";
        String trimmed = name.trim();
        int space = trimmed.indexOf(' ');
        return space > 0 ? trimmed.substring(0, space) : trimmed;
    }

    private void showProfile() {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) return;
        String name = user.getDisplayName() == null || user.getDisplayName().isEmpty()
                ? getString(R.string.app_name) : user.getDisplayName();
        new MaterialAlertDialogBuilder(requireContext())
                .setIcon(R.drawable.ic_account)
                .setTitle(name)
                .setMessage(getString(R.string.profile_signed_in_as, user.getEmail()))
                .setNeutralButton(R.string.my_household, (d, w) ->
                        startActivity(new Intent(requireContext(), HouseholdDashboardActivity.class)))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.logout, (d, w) -> {
                    if (getActivity() instanceof MainActivity) ((MainActivity) getActivity()).signOut();
                })
                .show();
    }

    private void openTab(int id) {
        if (getActivity() instanceof MainActivity) ((MainActivity) getActivity()).openTab(id);
    }

    @Override
    public void onComplete(Chore chore) {
        HouseholdState state = session.current();
        if (!state.isReady()) return;
        repository.complete(state.householdId, chore.getChoreId(), state.memberUids())
                .addOnCompleteListener(requireActivity(), task -> {
                    View root = getView();
                    if (!isAdded() || root == null) return;
                    String message = task.isSuccessful()
                            ? getString(R.string.chore_completed, Ui.pointsLabel(requireContext(), chore.getPoints()))
                            : Errors.message(requireContext(), task.getException());
                    if (!task.isSuccessful()) adapter.notifyDataSetChanged();
                    Snackbar.make(root, message, Snackbar.LENGTH_SHORT).show();
                });
    }

    @Override
    public void onOpen(Chore chore) {
        ChoreDetailSheet.open(getChildFragmentManager(), chore.getChoreId());
    }
}
