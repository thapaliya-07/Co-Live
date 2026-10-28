package com.example.co_live.ui;

import android.content.Context;
import android.graphics.Paint;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;
import com.example.co_live.R;
import com.example.co_live.model.GroceryItem;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.checkbox.MaterialCheckBox;
import java.util.List;
import java.util.Objects;

/** Shopping list rows: tick when bought, tap the cart to say "I'll get it", tap the row to edit. */
public class GroceryAdapter extends ListAdapter<GroceryItem, GroceryAdapter.Holder> {
    public interface Listener {
        void onBought(GroceryItem item);

        void onToggleClaim(GroceryItem item);

        void onOpen(GroceryItem item);
    }

    private final Listener listener;
    private HouseholdState state;

    public GroceryAdapter(Listener listener) {
        super(DIFF);
        this.listener = listener;
        setHasStableIds(true);
    }

    public void submit(List<GroceryItem> items, HouseholdState state) {
        boolean stateChanged = this.state != state;
        this.state = state;
        submitList(items);
        // Names and "who is getting it" come from the household; rebind in place without flicker.
        if (stateChanged) notifyItemRangeChanged(0, getItemCount(), Boolean.TRUE);
    }

    @Override
    public long getItemId(int position) {
        return getItem(position).getItemId().hashCode();
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new Holder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_grocery, parent, false));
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
        private final TextView name;
        private final TextView quantity;
        private final TextView meta;
        private final MaterialButton claim;

        Holder(View view) {
            super(view);
            check = view.findViewById(R.id.groceryCheck);
            name = view.findViewById(R.id.groceryName);
            quantity = view.findViewById(R.id.groceryQuantity);
            meta = view.findViewById(R.id.groceryMeta);
            claim = view.findViewById(R.id.groceryClaim);
        }

        void bind(GroceryItem item) {
            Context context = itemView.getContext();
            boolean bought = item.isPurchased();
            boolean someoneElse = state != null && state.claimedByOther(item);
            boolean mine = item.isClaimed() && state != null && state.myUid.equals(item.getClaimedBy());

            name.setText(item.getName());
            name.setPaintFlags(bought ? name.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG
                    : name.getPaintFlags() & ~Paint.STRIKE_THRU_TEXT_FLAG);
            quantity.setVisibility(item.getQuantity() > 1 ? View.VISIBLE : View.GONE);
            quantity.setText(context.getString(R.string.grocery_quantity_short, item.getQuantity()));
            meta.setText(meta(context, item, mine, someoneElse));

            check.setOnCheckedChangeListener(null);
            check.setChecked(bought);
            check.setEnabled(!bought && !someoneElse);
            check.setContentDescription(context.getString(R.string.grocery_mark_bought, item.getName()));
            check.setOnCheckedChangeListener((button, checked) -> {
                if (checked && !item.isPurchased()) {
                    Ui.confirmTap(button);
                    // The checkout sheet asks for the price; the tick only sticks once it is saved.
                    button.setChecked(false);
                    listener.onBought(item);
                }
            });

            claim.setVisibility(bought || someoneElse ? View.INVISIBLE : View.VISIBLE);
            claim.setIconResource(mine ? R.drawable.ic_cart : R.drawable.ic_cart_add);
            claim.setContentDescription(context.getString(mine ? R.string.grocery_unclaim_named : R.string.grocery_claim_named,
                    item.getName()));
            claim.setOnClickListener(v -> {
                Ui.confirmTap(v);
                listener.onToggleClaim(item);
            });
            itemView.setAlpha(bought ? 0.6f : 1f);
            itemView.setOnClickListener(v -> listener.onOpen(item));
        }

        private String meta(Context context, GroceryItem item, boolean mine, boolean someoneElse) {
            String kind = context.getString(item.isShared() ? R.string.grocery_kind_shared : R.string.grocery_kind_personal);
            if (item.isPurchased()) {
                String buyer = state == null ? "" : Ui.who(context, state, item.getPurchasedBy());
                String line = context.getString(R.string.grocery_bought_by, buyer, Ui.money(item.getPriceCents()));
                return line + " · " + context.getString(item.isOnBill() ? R.string.grocery_on_bill : R.string.grocery_kind_personal_archived);
            }
            if (mine) return kind + " · " + context.getString(R.string.grocery_in_your_cart);
            if (someoneElse) return kind + " · " + context.getString(R.string.grocery_getting_it, Ui.who(context, state, item.getClaimedBy()));
            String adder = state == null ? "" : Ui.who(context, state, item.getAddedBy());
            return kind + " · " + context.getString(R.string.grocery_added_by, adder);
        }
    }

    private static final DiffUtil.ItemCallback<GroceryItem> DIFF = new DiffUtil.ItemCallback<GroceryItem>() {
        @Override
        public boolean areItemsTheSame(@NonNull GroceryItem a, @NonNull GroceryItem b) {
            return a.getItemId().equals(b.getItemId());
        }

        @Override
        public boolean areContentsTheSame(@NonNull GroceryItem a, @NonNull GroceryItem b) {
            return Objects.equals(a.getName(), b.getName()) && a.getQuantity() == b.getQuantity()
                    && a.isShared() == b.isShared() && Objects.equals(a.getStatus(), b.getStatus())
                    && Objects.equals(a.getClaimedBy(), b.getClaimedBy()) && a.getPriceCents() == b.getPriceCents()
                    && Objects.equals(a.getBillId(), b.getBillId());
        }
    };
}
