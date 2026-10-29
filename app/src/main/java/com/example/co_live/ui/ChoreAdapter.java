package com.example.co_live.ui;

import android.content.Context;
import android.graphics.Paint;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;
import com.example.co_live.R;
import com.example.co_live.model.Chore;
import com.example.co_live.model.Roommate;
import com.google.android.material.checkbox.MaterialCheckBox;
import java.util.Date;
import java.util.List;
import java.util.Objects;

/** Chore cards: tick the circle (or swipe) to finish, tap the card for details. */
public class ChoreAdapter extends ListAdapter<Chore, ChoreAdapter.Holder> {
    public interface Listener {
        void onComplete(Chore chore);

        void onOpen(Chore chore);
    }

    private static final Object REFRESH = new Object();
    private final Listener listener;
    private HouseholdState state;

    public ChoreAdapter(Listener listener) {
        super(DIFF);
        this.listener = listener;
        setHasStableIds(true);
    }

    public void submit(List<Chore> chores, HouseholdState state) {
        boolean stateChanged = this.state != state;
        this.state = state;
        submitList(chores);
        // Names, avatars and permissions come from the household, not the chore itself.
        // A payload rebinds in place, so this refresh never flickers.
        if (stateChanged) notifyItemRangeChanged(0, getItemCount(), REFRESH);
    }

    public Chore choreAt(int position) {
        return getItem(position);
    }

    public boolean canComplete(int position) {
        return state != null && position >= 0 && position < getItemCount() && state.canComplete(getItem(position));
    }

    @Override
    public long getItemId(int position) {
        return getItem(position).getChoreId().hashCode();
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new Holder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_chore, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
        holder.bind(getItem(position));
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position, @NonNull List<Object> payloads) {
        holder.bind(getItem(position));
    }

    class Holder extends RecyclerView.ViewHolder {
        private final MaterialCheckBox check;
        private final TextView title;
        private final TextView meta;
        private final TextView avatar;
        private final TextView points;

        Holder(View view) {
            super(view);
            check = view.findViewById(R.id.choreCheck);
            // The round check (drawable/check_circle) brings its own colors; don't tint it flat.
            check.setButtonTintList(null);
            title = view.findViewById(R.id.choreTitle);
            meta = view.findViewById(R.id.choreMeta);
            avatar = view.findViewById(R.id.choreAvatar);
            points = view.findViewById(R.id.chorePoints);
        }

        void bind(Chore chore) {
            Context context = itemView.getContext();
            boolean done = chore.isDone();
            boolean canComplete = state != null && state.canComplete(chore);
            Roommate assignee = state == null ? null : state.roommate(chore.getAssignedTo());
            Date now = new Date();

            title.setText(chore.getTitle());
            title.setPaintFlags(done ? title.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG
                    : title.getPaintFlags() & ~Paint.STRIKE_THRU_TEXT_FLAG);

            String who = assignee == null
                    ? context.getString(R.string.chore_up_for_grabs)
                    : (assignee.getUserId().equals(state.myUid) ? context.getString(R.string.chore_you) : assignee.getFirstName());
            String when = done ? context.getString(R.string.chore_done) : Ui.dueLabel(context, chore, now);
            String repeat = chore.isRecurring() ? " · " + Ui.frequencyLabel(context, chore.getFrequency()) : "";
            meta.setText(context.getString(R.string.chore_meta, when, who) + repeat);
            boolean overdue = chore.isOverdue(now);
            meta.setTextColor(ContextCompat.getColor(context,
                    overdue ? R.color.colive_owe : R.color.colive_on_surface_variant));

            Ui.bindAvatar(avatar, assignee, chore.getAssignedTo());
            avatar.setVisibility(assignee == null ? View.INVISIBLE : View.VISIBLE);
            points.setText(Ui.pointsLabel(context, chore.getPoints()));

            check.setOnCheckedChangeListener(null);
            check.setChecked(done);
            check.setEnabled(!done && canComplete);
            check.setContentDescription(context.getString(R.string.chore_mark_done, chore.getTitle()));
            check.setOnCheckedChangeListener((button, checked) -> {
                if (checked && !chore.isDone()) {
                    Ui.confirmTap(button);
                    listener.onComplete(chore);
                }
            });
            itemView.setAlpha(done ? 0.6f : 1f);
            itemView.setOnClickListener(v -> listener.onOpen(chore));
        }
    }

    private static final DiffUtil.ItemCallback<Chore> DIFF = new DiffUtil.ItemCallback<Chore>() {
        @Override
        public boolean areItemsTheSame(@NonNull Chore a, @NonNull Chore b) {
            return a.getChoreId().equals(b.getChoreId());
        }

        @Override
        public boolean areContentsTheSame(@NonNull Chore a, @NonNull Chore b) {
            return Objects.equals(a.getTitle(), b.getTitle()) && Objects.equals(a.getStatus(), b.getStatus())
                    && Objects.equals(a.getAssignedTo(), b.getAssignedTo()) && Objects.equals(a.getDueDate(), b.getDueDate())
                    && Objects.equals(a.getFrequency(), b.getFrequency()) && a.getPoints() == b.getPoints();
        }
    };
}
