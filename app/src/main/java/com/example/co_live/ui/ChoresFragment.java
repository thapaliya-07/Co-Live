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
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.example.co_live.HouseholdDashboardActivity;
import com.example.co_live.R;
import com.example.co_live.data.ChoreRepository;
import com.example.co_live.model.Chore;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton;
import com.google.android.material.snackbar.Snackbar;
import java.util.ArrayList;
import java.util.List;

/** Chore list (UML Chore + Roommate.viewMyChores): Mine, All and Done, with add, finish and take. */
public class ChoresFragment extends Fragment implements ChoreAdapter.Listener {
    private SessionViewModel session;
    private final ChoreRepository repository = new ChoreRepository();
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
        list.setLayoutManager(new LinearLayoutManager(requireContext()));
        list.setAdapter(adapter);
        attachSwipeToComplete();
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
        List<Chore> shown = choresFor(state);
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

    private void attachSwipeToComplete() {
        new ItemTouchHelper(new ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.END) {
            @Override
            public int getSwipeDirs(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder holder) {
                return adapter.canComplete(holder.getBindingAdapterPosition()) ? ItemTouchHelper.END : 0;
            }

            @Override
            public boolean onMove(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder from,
                    @NonNull RecyclerView.ViewHolder to) {
                return false;
            }

            @Override
            public void onSwiped(@NonNull RecyclerView.ViewHolder holder, int direction) {
                int position = holder.getBindingAdapterPosition();
                if (position == RecyclerView.NO_POSITION) return;
                Chore chore = adapter.choreAt(position);
                // Put the card back; the live list moves it once Firestore confirms.
                adapter.notifyItemChanged(position);
                Ui.confirmTap(holder.itemView);
                onComplete(chore);
            }
        }).attachToRecyclerView(list);
    }

    @Override
    public void onComplete(Chore chore) {
        HouseholdState state = session.current();
        if (!state.isReady()) return;
        repository.complete(state.householdId, chore.getChoreId(), state.memberUids())
                .addOnCompleteListener(requireActivity(), task -> {
                    if (!isAdded()) return;
                    if (task.isSuccessful()) {
                        snack(getString(R.string.chore_completed, Ui.pointsLabel(requireContext(), chore.getPoints())));
                    } else {
                        adapter.notifyDataSetChanged();
                        snack(Errors.message(requireContext(), task.getException()));
                    }
                });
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

    private void snack(String message) {
        View root = getView();
        if (root == null) return;
        Snackbar.make(root, message, Snackbar.LENGTH_SHORT).setAnchorView(addButton).show();
    }
}
