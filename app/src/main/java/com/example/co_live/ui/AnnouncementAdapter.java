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
import com.example.co_live.model.Announcement;
import com.example.co_live.model.Roommate;
import java.util.Date;
import java.util.List;
import java.util.Objects;

/** House board cards: who posted, when, the message, and a pin for what matters most. */
public class AnnouncementAdapter extends ListAdapter<Announcement, AnnouncementAdapter.Holder> {
    public interface Listener {
        void onOpen(Announcement post);
    }

    private final Listener listener;
    private final int maxLines;
    private HouseholdState state;
    private long seenUpTo = Long.MAX_VALUE;

    /** @param maxLines lines of each message to show; 0 shows all of it. */
    public AnnouncementAdapter(Listener listener, int maxLines) {
        super(DIFF);
        this.listener = listener;
        this.maxLines = maxLines;
        setHasStableIds(true);
    }

    /** @param seenUpTo posts by others after this time get a "New" tag. */
    public void submit(List<Announcement> posts, HouseholdState state, long seenUpTo) {
        boolean changed = this.state != state || this.seenUpTo != seenUpTo;
        this.state = state;
        this.seenUpTo = seenUpTo;
        submitList(posts);
        if (changed) notifyItemRangeChanged(0, getItemCount(), Boolean.TRUE);
    }

    @Override
    public long getItemId(int position) {
        return getItem(position).getAnnouncementId().hashCode();
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new Holder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_announcement, parent, false));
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
        private final TextView meta;
        private final TextView fresh;
        private final View pinned;
        private final TextView message;

        Holder(View view) {
            super(view);
            avatar = view.findViewById(R.id.postAvatar);
            meta = view.findViewById(R.id.postMeta);
            fresh = view.findViewById(R.id.postNew);
            pinned = view.findViewById(R.id.postPinned);
            message = view.findViewById(R.id.postMessage);
        }

        void bind(Announcement post) {
            Context context = itemView.getContext();
            Roommate author = state == null ? null : state.roommate(post.getPostedBy());
            Ui.bindAvatar(avatar, author, post.getPostedBy());
            String who = state == null ? "" : Ui.who(context, state, post.getPostedBy());
            CharSequence when = Ui.timeAgo(context, post.getCreatedAt(), new Date());
            String line = context.getString(R.string.chore_meta, who, when);
            meta.setText(post.isEdited() ? line + " · " + context.getString(R.string.board_edited) : line);
            boolean mine = state != null && state.myUid.equals(post.getPostedBy());
            boolean isNew = !mine && post.getCreatedAt() != null && post.getCreatedAt().getTime() > seenUpTo;
            fresh.setVisibility(isNew ? View.VISIBLE : View.GONE);
            pinned.setVisibility(post.isPinned() ? View.VISIBLE : View.GONE);
            message.setText(post.getMessage());
            message.setMaxLines(maxLines > 0 ? maxLines : Integer.MAX_VALUE);
            itemView.setOnClickListener(v -> listener.onOpen(post));
        }
    }

    private static final DiffUtil.ItemCallback<Announcement> DIFF = new DiffUtil.ItemCallback<Announcement>() {
        @Override
        public boolean areItemsTheSame(@NonNull Announcement a, @NonNull Announcement b) {
            return a.getAnnouncementId().equals(b.getAnnouncementId());
        }

        @Override
        public boolean areContentsTheSame(@NonNull Announcement a, @NonNull Announcement b) {
            return Objects.equals(a.getMessage(), b.getMessage()) && a.isPinned() == b.isPinned()
                    && Objects.equals(a.getCreatedAt(), b.getCreatedAt()) && Objects.equals(a.getEditedAt(), b.getEditedAt());
        }
    };
}
