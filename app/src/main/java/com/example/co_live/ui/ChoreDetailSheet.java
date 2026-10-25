package com.example.co_live.ui;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.FragmentManager;
import androidx.lifecycle.ViewModelProvider;
import com.example.co_live.R;
import com.example.co_live.data.ChoreRepository;
import com.example.co_live.model.Chore;
import com.example.co_live.model.Roommate;
import com.google.android.gms.tasks.Task;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.util.Date;

/** Chore details with the actions this user may take: finish, take it, or delete. */
public class ChoreDetailSheet extends BottomSheetDialogFragment {
    private static final String TAG = "choreDetail";
    private static final String ARG_ID = "choreId";

    private final ChoreRepository repository = new ChoreRepository();
    private SessionViewModel session;
    private boolean busy;

    public static void open(FragmentManager fm, String choreId) {
        if (fm.findFragmentByTag(TAG) != null) return;
        ChoreDetailSheet sheet = new ChoreDetailSheet();
        Bundle args = new Bundle();
        args.putString(ARG_ID, choreId);
        sheet.setArguments(args);
        sheet.show(fm, TAG);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.sheet_chore, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        session = new ViewModelProvider(requireActivity()).get(SessionViewModel.class);
        session.state().observe(getViewLifecycleOwner(), state -> bind(view, state));
    }

    private void bind(View view, HouseholdState state) {
        Chore chore = find(state);
        if (chore == null) {
            // Deleted or finished on another phone while open.
            dismissAllowingStateLoss();
            return;
        }
        Roommate assignee = state.roommate(chore.getAssignedTo());
        Date now = new Date();
        ((TextView) view.findViewById(R.id.sheetChoreTitle)).setText(chore.getTitle());
        TextView description = view.findViewById(R.id.sheetChoreDescription);
        boolean hasDescription = chore.getDescription() != null && !chore.getDescription().trim().isEmpty();
        description.setVisibility(hasDescription ? View.VISIBLE : View.GONE);
        description.setText(hasDescription ? chore.getDescription() : "");
        ((TextView) view.findViewById(R.id.sheetChoreDue)).setText(
                chore.isDone() ? getString(R.string.chore_done) : Ui.dueLabel(requireContext(), chore, now));
        ((TextView) view.findViewById(R.id.sheetChoreRepeat)).setText(Ui.frequencyLabel(requireContext(), chore.getFrequency()));
        ((TextView) view.findViewById(R.id.sheetChorePoints)).setText(Ui.pointsLabel(requireContext(), chore.getPoints()));
        TextView avatar = view.findViewById(R.id.sheetChoreAvatar);
        Ui.bindAvatar(avatar, assignee, chore.getAssignedTo());
        ((TextView) view.findViewById(R.id.sheetChoreAssignee)).setText(assignee == null
                ? getString(R.string.chore_up_for_grabs_long)
                : getString(R.string.chore_assigned_to, assignee.getUserId().equals(state.myUid)
                        ? getString(R.string.chore_you) : assignee.getLabel()));

        MaterialButton complete = view.findViewById(R.id.sheetChoreComplete);
        MaterialButton claim = view.findViewById(R.id.sheetChoreClaim);
        MaterialButton delete = view.findViewById(R.id.sheetChoreDelete);
        complete.setVisibility(state.canComplete(chore) ? View.VISIBLE : View.GONE);
        claim.setVisibility(state.isUpForGrabs(chore) ? View.VISIBLE : View.GONE);
        delete.setVisibility(state.canDelete(chore) ? View.VISIBLE : View.GONE);
        complete.setEnabled(!busy);
        claim.setEnabled(!busy);
        delete.setEnabled(!busy);
        complete.setOnClickListener(v -> run(repository.complete(state.householdId, chore.getChoreId(), state.memberUids()),
                getString(R.string.chore_completed, Ui.pointsLabel(requireContext(), chore.getPoints()))));
        claim.setOnClickListener(v -> run(repository.claim(state.householdId, chore.getChoreId()),
                getString(R.string.chore_claimed)));
        delete.setOnClickListener(v -> new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.delete_chore_title)
                .setMessage(getString(R.string.delete_chore_message, chore.getTitle()))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.delete, (dialog, which) ->
                        run(repository.delete(state.householdId, chore.getChoreId()), getString(R.string.chore_deleted)))
                .show());
        view.findViewById(R.id.sheetChoreError).setVisibility(View.GONE);
    }

    private Chore find(HouseholdState state) {
        if (!state.isReady() || getArguments() == null) return null;
        String id = getArguments().getString(ARG_ID);
        for (Chore c : state.chores) if (c.getChoreId().equals(id)) return c;
        return null;
    }

    private void run(Task<Void> task, String doneMessage) {
        if (busy) return;
        busy = true;
        setButtonsEnabled(false);
        task.addOnCompleteListener(requireActivity(), result -> {
            busy = false;
            if (!isAdded()) return;
            if (result.isSuccessful()) {
                Toast.makeText(requireContext(), doneMessage, Toast.LENGTH_SHORT).show();
                dismissAllowingStateLoss();
            } else {
                setButtonsEnabled(true);
                View view = getView();
                if (view == null) return;
                TextView error = view.findViewById(R.id.sheetChoreError);
                error.setText(Errors.message(requireContext(), result.getException()));
                error.setVisibility(View.VISIBLE);
            }
        });
    }

    private void setButtonsEnabled(boolean enabled) {
        View view = getView();
        if (view == null) return;
        view.findViewById(R.id.sheetChoreComplete).setEnabled(enabled);
        view.findViewById(R.id.sheetChoreClaim).setEnabled(enabled);
        view.findViewById(R.id.sheetChoreDelete).setEnabled(enabled);
    }
}
