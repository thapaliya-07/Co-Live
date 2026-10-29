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
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.example.co_live.CreateHouseholdActivity;
import com.example.co_live.HouseholdDashboardActivity;
import com.example.co_live.JoinHouseholdActivity;
import com.example.co_live.MainActivity;
import com.example.co_live.R;
import com.example.co_live.model.Announcement;
import com.example.co_live.model.Chore;
import com.example.co_live.model.Roommate;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Home: a calm summary of today. The balance sits on a slow wave, numbers count up once, and the
 * next chores can be swiped away right here.
 */
public class HomeFragment extends Fragment implements ChoreAdapter.Listener {
    private static final int UP_NEXT = 3;
    private static final int BOARD_PREVIEW = 2;

    private SessionViewModel session;
    private ChoreCompleter completer;
    private boolean rose;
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
        completer = new ChoreCompleter(this, session, () -> {
            View root = getView();
            if (root != null) render(root, session.current());
        });
        RecyclerView chores = view.findViewById(R.id.homeChores);
        chores.setLayoutManager(new LinearLayoutManager(requireContext()));
        chores.setAdapter(adapter);
        ChoreSwipe.attach(chores, adapter, chore -> completer.complete(chore, null));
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
        view.findViewById(R.id.homePointsCard).setOnClickListener(v -> openTab(R.id.nav_roommates));
        view.findViewById(R.id.homeOpenCard).setOnClickListener(v -> openTab(R.id.nav_chores));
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
        view.findViewById(R.id.homeOweCard).setVisibility(visible);
        view.findViewById(R.id.homeWave).setVisibility(visible);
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
        if (!rose) {
            // The first time Home has data, the numbers count up and the cards rise in, once.
            rose = true;
            Motion.rise(view.findViewById(R.id.homeHouseCard), 60);
            Motion.rise(view.findViewById(R.id.homeStats), 120);
        }
        Motion.Format count = String::valueOf;
        Motion.countTo(view.findViewById(R.id.homePoints), me == null ? 0 : me.getChorePoints(), count);
        Motion.countTo(view.findViewById(R.id.homeOpen), state.openChores().size(), count);
        Motion.countTo(view.findViewById(R.id.homeToBuy), state.toBuy().size(), count);
        List<Chore> mine = completer.visible(state.openChoresFor(state.myUid));
        List<Chore> upNext = mine.subList(0, Math.min(UP_NEXT, mine.size()));
        adapter.submit(new ArrayList<>(upNext), state);
        view.findViewById(R.id.homeNothingDue).setVisibility(upNext.isEmpty() ? View.VISIBLE : View.GONE);
        view.findViewById(R.id.homeSwipeHint).setVisibility(upNext.isEmpty() ? View.GONE : View.VISIBLE);
        renderBalance(view, BalanceSummary.of(state.iOweCents(), state.owedToMeCents()));

        if (boardSeenUpTo == Long.MAX_VALUE) boardSeenUpTo = BoardSeen.seenUpTo(requireContext(), state.householdId);
        List<Announcement> posts = state.announcements.subList(0, Math.min(BOARD_PREVIEW, state.announcements.size()));
        board.submit(new ArrayList<>(posts), state, boardSeenUpTo);
        view.findViewById(R.id.homeBoardEmpty).setVisibility(posts.isEmpty() ? View.VISIBLE : View.GONE);
        view.findViewById(R.id.homeBoardSeeAll).setVisibility(state.announcements.size() > BOARD_PREVIEW ? View.VISIBLE : View.GONE);
        if (!isHidden()) BoardSeen.markSeen(requireContext(), state.householdId, state.announcements);
    }

    /** The big number: what I owe first, otherwise what is coming back, otherwise all square. */
    private void renderBalance(View view, BalanceSummary balance) {
        TextView label = view.findViewById(R.id.homeOweLabel);
        TextView sub = view.findViewById(R.id.homeOweSub);
        WaveView wave = view.findViewById(R.id.homeWave);
        int accent = ContextCompat.getColor(requireContext(),
                balance.kind == BalanceSummary.Kind.YOU_OWE ? R.color.colive_owe : R.color.colive_primary);
        switch (balance.kind) {
            case YOU_OWE:
                label.setText(R.string.home_balance_owe);
                sub.setText(balance.otherCents > 0
                        ? getString(R.string.home_balance_owe_also, Ui.money(balance.otherCents))
                        : getString(R.string.home_balance_owe_sub));
                break;
            case OWED_TO_YOU:
                label.setText(R.string.home_balance_owed);
                sub.setText(R.string.home_balance_owed_sub);
                break;
            default:
                label.setText(R.string.home_balance_square);
                sub.setText(R.string.home_balance_square_sub);
        }
        sub.setTextColor(accent);
        wave.setColor(accent);
        // A settled house gets a calmer sea.
        wave.setIntensity(balance.kind == BalanceSummary.Kind.ALL_SQUARE ? 0.45f : 1f);
        Motion.countTo(view.findViewById(R.id.homeOwe), balance.amountCents, Ui::money);
    }

    @Override
    public void onStop() {
        if (completer != null) completer.flush();
        super.onStop();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (hidden && completer != null) completer.flush();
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
        // Ticked the circle: if it didn't count, untick it again.
        if (!completer.complete(chore, null)) adapter.notifyDataSetChanged();
    }

    @Override
    public void onOpen(Chore chore) {
        ChoreDetailSheet.open(getChildFragmentManager(), chore.getChoreId());
    }
}
