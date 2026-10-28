package com.example.co_live.ui;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;
import com.example.co_live.R;
import com.example.co_live.data.BillRepository;
import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentSnapshot;
import java.util.Date;
import java.util.List;
import java.util.Objects;

/** Bill cards: what it was, when it's due, and where I stand on it at a glance. */
public class BillAdapter extends ListAdapter<DocumentSnapshot, BillAdapter.Holder> {
    public interface Listener {
        void onOpen(DocumentSnapshot bill);
    }

    private final Listener listener;
    private HouseholdState state;

    public BillAdapter(Listener listener) {
        super(DIFF);
        this.listener = listener;
        setHasStableIds(true);
    }

    public void submit(List<DocumentSnapshot> bills, HouseholdState state) {
        boolean stateChanged = this.state != state;
        this.state = state;
        submitList(bills);
        if (stateChanged) notifyItemRangeChanged(0, getItemCount(), Boolean.TRUE);
    }

    @Override
    public long getItemId(int position) {
        return getItem(position).getId().hashCode();
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new Holder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_bill, parent, false));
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
        private final ImageView icon;
        private final TextView title;
        private final TextView meta;
        private final TextView total;
        private final TextView position;

        Holder(View view) {
            super(view);
            icon = view.findViewById(R.id.billIcon);
            title = view.findViewById(R.id.billTitle);
            meta = view.findViewById(R.id.billMeta);
            total = view.findViewById(R.id.billTotal);
            position = view.findViewById(R.id.billPosition);
        }

        void bind(DocumentSnapshot bill) {
            Context context = itemView.getContext();
            boolean open = BillRepository.OPEN.equals(bill.getString("status"));
            String category = bill.getString("category");
            icon.setImageResource(isGroceries(category) ? R.drawable.ic_cart : R.drawable.ic_bills);
            title.setText(bill.getString("title"));
            Timestamp due = bill.getTimestamp("dueDate");
            Date dueDate = due == null ? null : due.toDate();
            boolean overdue = open && Ui.utcDayPassed(dueDate, new Date());
            String when = overdue ? context.getString(R.string.due_overdue)
                    : context.getString(R.string.due_on, Ui.utcDay(dueDate));
            meta.setText(context.getString(R.string.chore_meta, category == null ? "" : category,
                    open ? when : context.getString(R.string.bill_status_settled)));
            meta.setTextColor(ContextCompat.getColor(context,
                    overdue ? R.color.colive_error : R.color.colive_on_surface_variant));
            total.setText(Ui.money(BillRepository.cents(bill.getData(), "totalCents")));

            long mine = state == null ? 0 : state.myPositionCents(bill);
            int color;
            if (!open || mine == 0) {
                position.setText(R.string.bill_all_square);
                color = R.color.colive_on_surface_variant;
            } else if (mine > 0) {
                position.setText(context.getString(R.string.bill_you_are_owed, Ui.money(mine)));
                color = R.color.colive_primary;
            } else {
                position.setText(context.getString(R.string.bill_you_owe, Ui.money(-mine)));
                color = R.color.colive_tertiary;
            }
            position.setTextColor(ContextCompat.getColor(context, color));
            itemView.setAlpha(open ? 1f : 0.7f);
            itemView.setOnClickListener(v -> listener.onOpen(bill));
        }
    }

    private static boolean isGroceries(String category) {
        return "Groceries".equalsIgnoreCase(category) || BillRepository.COMMON_GOODS.equalsIgnoreCase(category);
    }

    private static final DiffUtil.ItemCallback<DocumentSnapshot> DIFF = new DiffUtil.ItemCallback<DocumentSnapshot>() {
        @Override
        public boolean areItemsTheSame(@NonNull DocumentSnapshot a, @NonNull DocumentSnapshot b) {
            return a.getId().equals(b.getId());
        }

        @Override
        public boolean areContentsTheSame(@NonNull DocumentSnapshot a, @NonNull DocumentSnapshot b) {
            return Objects.equals(a.getData(), b.getData());
        }
    };
}
