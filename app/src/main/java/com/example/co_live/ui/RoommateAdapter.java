package com.example.co_live.ui;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;
import com.example.co_live.R;
import com.example.co_live.model.Roommate;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import java.util.List;
import java.util.Objects;

/** Roommate cards with each person's share of chore points as a gentle bar. */
public class RoommateAdapter extends ListAdapter<Roommate, RoommateAdapter.Holder> {
    public interface Listener {
        void onOpen(Roommate roommate);
    }

    private static final Object REFRESH = new Object();
    private final Listener listener;
    private HouseholdState state;

    public RoommateAdapter(Listener listener) {
        super(DIFF);
        this.listener = listener;
    }

    public void submit(HouseholdState state) {
        this.state = state;
        submitList(state.roommates);
        notifyItemRangeChanged(0, getItemCount(), REFRESH);
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new Holder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_roommate, parent, false));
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
        private final TextView avatar;
        private final TextView name;
        private final TextView role;
        private final TextView meta;
        private final TextView points;
        private final LinearProgressIndicator share;

        Holder(View view) {
            super(view);
            avatar = view.findViewById(R.id.roommateAvatar);
            name = view.findViewById(R.id.roommateName);
            role = view.findViewById(R.id.roommateRole);
            meta = view.findViewById(R.id.roommateMeta);
            points = view.findViewById(R.id.roommatePoints);
            share = view.findViewById(R.id.roommateShare);
        }

        void bind(Roommate roommate) {
            Context context = itemView.getContext();
            boolean isMe = state != null && roommate.getUserId().equals(state.myUid);
            Ui.bindAvatar(avatar, roommate, roommate.getUserId());
            name.setText(isMe ? context.getString(R.string.roommate_you, roommate.getLabel()) : roommate.getLabel());
            role.setVisibility(roommate.isAdmin() ? View.VISIBLE : View.GONE);
            int open = state == null ? 0 : state.openChoresFor(roommate.getUserId()).size();
            meta.setText(context.getResources().getQuantityString(R.plurals.open_chores, open, open));
            points.setText(Ui.pointsLabel(context, roommate.getChorePoints()));
            int top = state == null ? 0 : state.topPoints();
            int percent = top == 0 ? 0 : Math.round(100f * roommate.getChorePoints() / top);
            share.setProgressCompat(percent, true);
            itemView.setContentDescription(context.getString(R.string.roommate_summary, roommate.getLabel(),
                    Ui.pointsLabel(context, roommate.getChorePoints()), meta.getText()));
            itemView.setOnClickListener(v -> listener.onOpen(roommate));
        }
    }

    private static final DiffUtil.ItemCallback<Roommate> DIFF = new DiffUtil.ItemCallback<Roommate>() {
        @Override
        public boolean areItemsTheSame(@NonNull Roommate a, @NonNull Roommate b) {
            return a.getUserId().equals(b.getUserId());
        }

        @Override
        public boolean areContentsTheSame(@NonNull Roommate a, @NonNull Roommate b) {
            return Objects.equals(a.getLabel(), b.getLabel()) && Objects.equals(a.getRole(), b.getRole())
                    && a.getChorePoints() == b.getChorePoints();
        }
    };
}
