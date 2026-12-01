package com.example.co_live.ui;

import android.view.View;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import com.example.co_live.R;
import com.example.co_live.data.ChoreRepository;
import com.example.co_live.model.Chore;
import com.google.android.material.snackbar.BaseTransientBottomBar;
import com.google.android.material.snackbar.Snackbar;
import java.util.List;

/**
 * Finishing a chore with a moment to take it back. The chore leaves the list at once and a
 * snackbar offers Undo; it is only saved when the snackbar goes, or when the screen is left.
 */
public final class ChoreCompleter {
    private final Fragment host;
    private final SessionViewModel session;
    private final Runnable refresh;
    private final ChoreRepository repository = new ChoreRepository();
    private final PendingActions<String> pending = new PendingActions<>();
    @Nullable private Snackbar snackbar;

    public ChoreCompleter(Fragment host, SessionViewModel session, Runnable refresh) {
        this.host = host;
        this.session = session;
        this.refresh = refresh;
    }

    public boolean isPending(Chore chore) {
        return pending.isPending(chore.getChoreId());
    }

    /** The list as the user should see it: chores waiting for Undo are already gone. */
    public List<Chore> visible(List<Chore> chores) {
        if (pending.isEmpty()) return chores;
        List<Chore> shown = new java.util.ArrayList<>();
        for (Chore chore : chores) if (!isPending(chore)) shown.add(chore);
        return shown;
    }

    /** False when nothing happened (no household yet, or already waiting), so the card can go back. */
    public boolean complete(Chore chore, @Nullable View anchor) {
        HouseholdState state = session.current();
        View root = host.getView();
        if (state == null || !state.isReady() || root == null) return false;
        String id = chore.getChoreId();
        String householdId = state.householdId;
        List<String> members = state.memberUids();
        if (!pending.add(id, () -> save(chore, householdId, members))) return false;
        refresh.run();

        // Another finished chore saves the one before it, so only one Undo is ever on screen.
        if (snackbar != null) snackbar.dismiss();
        snackbar = Snackbar.make(root, host.getString(R.string.chore_completed,
                Ui.pointsLabel(host.requireContext(), chore.getPoints())), Snackbar.LENGTH_LONG)
                .setAction(R.string.undo, v -> {
                    if (pending.cancel(id)) refresh.run();
                })
                .addCallback(new BaseTransientBottomBar.BaseCallback<Snackbar>() {
                    @Override
                    public void onDismissed(Snackbar bar, int event) {
                        pending.commit(id);
                        if (snackbar == bar) snackbar = null;
                    }
                });
        if (anchor != null && anchor.getVisibility() == View.VISIBLE) snackbar.setAnchorView(anchor);
        snackbar.show();
        return true;
    }

    /** Saves anything still waiting; call when the screen is hidden or stopped. */
    public void flush() {
        pending.flushAll();
        if (snackbar != null) {
            snackbar.dismiss();
            snackbar = null;
        }
    }

    private void save(Chore chore, String householdId, List<String> members) {
        repository.complete(householdId, chore.getChoreId(), members).addOnCompleteListener(task -> {
            if (task.isSuccessful() || !host.isAdded()) return;
            refresh.run();
            View root = host.getView();
            if (root != null) {
                Snackbar.make(root, Errors.message(host.requireContext(), task.getException()), Snackbar.LENGTH_SHORT).show();
            }
        });
    }
}
