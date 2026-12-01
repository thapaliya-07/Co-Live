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
import com.example.co_live.model.Chore;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton;
import java.util.ArrayList;
import java.util.List;

/** Chore list (UML Chore + Roommate.viewMyChores): Mine, All and Done, with add, finish and take. */
public class ChoresFragment extends Fragment implements ChoreAdapter.Listener {
    private SessionViewModel session;
    private ChoreCompleter completer;
    private ChoreAdapter adapter;
    private ChipGroup filter;
    private RecyclerView list;
    private View empty;
    private View loading;
    private TextView subtitle;
    private ExtendedFloatingActionButton addButton;
    private boolean animatedOnce;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_chores, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        Ui.padForStatusBar(view.findViewById(R.id.choresContent));
        session = new ViewModelProvider(requireActivity()).get(SessionViewModel.class);
        filter = view.findViewById(R.id.choresFilter);
        list = view.findViewById(R.id.choresList);
        empty = view.findViewById(R.id.choresEmpty);
        loading = view.findViewById(R.id.choresLoading);
        subtitle = view.findViewById(R.id.choresSubtitle);
        addButton = view.findViewById(R.id.addChoreButton);

        adapter = new ChoreAdapter(this);
        completer = new ChoreCompleter(this, session, () -> render(session.current()));
        list.setLayoutManager(new LinearLayoutManager(requireContext()));
        list.setAdapter(adapter);
        ChoreSwipe.attach(list, adapter, chore -> completer.complete(chore, addButton));
        list.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                if (dy > 6) addButton.shrink();
                else if (dy < -6) addButton.extend();
            }
        });
        filter.setOnCheckedStateChangeListener((group, ids) -> render(session.current()));
        addButton.setOnClickListener(v -> openAddChore());
        session.state().observe(getViewLifecycleOwner(), this::render);
    }

    private void render(HouseholdState state) {
        if (state == null) return;
        loading.setVisibility(state.status == HouseholdState.Status.LOADING ? View.VISIBLE : View.GONE);
        if (!state.isReady()) {
            adapter.submit(new ArrayList<>(), state);
            addButton.hide();
            subtitle.setText("");
            if (state.status == HouseholdState.Status.NO_HOUSEHOLD) {
                showEmpty(R.drawable.ic_settings_home, R.string.empty_no_household_title, R.string.empty_no_household_body,
                        R.string.set_up_household, v -> startActivity(new Intent(requireContext(), HouseholdDashboardActivity.class)));
            } else if (state.status == HouseholdState.Status.ERROR) {
                showEmpty(R.drawable.ic_chores, R.string.empty_error_title, R.string.empty_error_body,
                        R.string.try_again, v -> session.retry());
            } else {
                empty.setVisibility(View.GONE);
            }
            return;
        }
        addButton.show();
        List<Chore> shown = completer.visible(choresFor(state));
        adapter.submit(shown, state);
        if (!animatedOnce && !shown.isEmpty()) {
            animatedOnce = true;
            list.scheduleLayoutAnimation();
        }
        int mine = state.openChoresFor(state.myUid).size();
        subtitle.setText(getResources().getQuantityString(R.plurals.chores_subtitle, mine, mine));
        if (!shown.isEmpty()) {
            Ui.fade(empty, false);
        } else if (filter.getCheckedChipId() == R.id.filterDone) {
            showEmpty(R.drawable.ic_check, R.string.empty_done_title, R.string.empty_done_body, 0, null);
        } else if (filter.getCheckedChipId() == R.id.filterMine && !state.openChores().isEmpty()) {
            showEmpty(R.drawable.ic_star, R.string.empty_mine_title, R.string.empty_mine_body, 0, null);
        } else {
            showEmpty(R.drawable.ic_chores, R.string.empty_chores_title, R.string.empty_chores_body,
                    R.string.add_chore, v -> openAddChore());
        }
    }

    private List<Chore> choresFor(HouseholdState state) {
        int checked = filter.getCheckedChipId();
        if (checked == R.id.filterDone) return state.doneChores();
        if (checked == R.id.filterAll) return state.openChores();
        List<Chore> mine = new ArrayList<>();
        for (Chore chore : state.openChores()) {
            if (state.myUid.equals(chore.getAssignedTo()) || state.isUpForGrabs(chore)) mine.add(chore);
        }
        return mine;
    }

    private void showEmpty(int icon, int title, int body, int action, View.OnClickListener onAction) {
        ((ImageView) empty.findViewById(R.id.emptyIcon)).setImageResource(icon);
        ((TextView) empty.findViewById(R.id.emptyTitle)).setText(title);
        ((TextView) empty.findViewById(R.id.emptyBody)).setText(body);
        MaterialButton button = empty.findViewById(R.id.emptyAction);
        button.setVisibility(action == 0 ? View.GONE : View.VISIBLE);
        if (action != 0) {
            button.setText(action);
            button.setOnClickListener(onAction);
        }
        Ui.fade(empty, true);
    }

    @Override
    public void onComplete(Chore chore) {
        // Ticked the circle: if it didn't count, untick it again.
        if (!completer.complete(chore, addButton)) adapter.notifyDataSetChanged();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (hidden && completer != null) completer.flush();
    }

    @Override
    public void onStop() {
        if (completer != null) completer.flush();
        super.onStop();
    }

    @Override
    public void onOpen(Chore chore) {
        ChoreDetailSheet.open(getChildFragmentManager(), chore.getChoreId());
    }

    private void openAddChore() {
        if (getChildFragmentManager().findFragmentByTag(AddChoreSheet.TAG) == null) {
            new AddChoreSheet().show(getChildFragmentManager(), AddChoreSheet.TAG);
        }
    }
}
