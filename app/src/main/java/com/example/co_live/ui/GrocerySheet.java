package com.example.co_live.ui;

import android.content.Intent;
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
import com.example.co_live.BillBaseActivity;
import com.example.co_live.BillDetailActivity;
import com.example.co_live.R;
import com.example.co_live.data.GroceryRepository;
import com.example.co_live.model.GroceryItem;
import com.google.android.gms.tasks.Task;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import java.util.ArrayList;
import java.util.List;

/** One grocery item: edit the name, quantity and shared flag, or take the next step in its life. */
public class GrocerySheet extends BottomSheetDialogFragment {
    private static final String TAG = "grocery";
    private static final String ARG_ID = "itemId";
    private static final String STATE_QUANTITY = "quantity";

    private final GroceryRepository repository = new GroceryRepository();
    private SessionViewModel session;
    private boolean busy;
    private boolean filled;
    private int quantity = 1;

    public static void open(FragmentManager fm, String itemId) {
        if (fm.findFragmentByTag(TAG) != null) return;
        GrocerySheet sheet = new GrocerySheet();
        Bundle args = new Bundle();
        args.putString(ARG_ID, itemId);
        sheet.setArguments(args);
        sheet.show(fm, TAG);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.sheet_grocery, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        session = new ViewModelProvider(requireActivity()).get(SessionViewModel.class);
        if (savedInstanceState != null) {
            // The text fields restore themselves; only the counter needs help.
            filled = true;
            quantity = savedInstanceState.getInt(STATE_QUANTITY, 1);
        }
        view.findViewById(R.id.sheetGroceryLess).setOnClickListener(v -> setQuantity(view, quantity - 1));
        view.findViewById(R.id.sheetGroceryMore).setOnClickListener(v -> setQuantity(view, quantity + 1));
        session.state().observe(getViewLifecycleOwner(), state -> bind(view, state));
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(STATE_QUANTITY, quantity);
    }

    private void bind(View view, HouseholdState state) {
        GroceryItem item = find(state);
        if (item == null) {
            // Removed on another phone while open.
            dismissAllowingStateLoss();
            return;
        }
        boolean bought = item.isPurchased();
        boolean mine = item.isClaimed() && state.myUid.equals(item.getClaimedBy());
        boolean someoneElse = state.claimedByOther(item);

        ((TextView) view.findViewById(R.id.sheetGroceryHeading)).setText(bought ? item.getName() : getString(R.string.grocery_edit));
        ((TextView) view.findViewById(R.id.sheetGroceryStatus)).setText(status(state, item, mine, someoneElse));
        view.findViewById(R.id.sheetGroceryForm).setVisibility(bought ? View.GONE : View.VISIBLE);
        if (!filled && !bought) {
            filled = true;
            ((TextInputEditText) view.findViewById(R.id.sheetGroceryName)).setText(item.getName());
            ((MaterialSwitch) view.findViewById(R.id.sheetGroceryShared)).setChecked(item.isShared());
            quantity = Math.max(1, item.getQuantity());
        }
        setQuantity(view, quantity);

        MaterialButton save = view.findViewById(R.id.sheetGrocerySave);
        MaterialButton boughtIt = view.findViewById(R.id.sheetGroceryBought);
        MaterialButton claim = view.findViewById(R.id.sheetGroceryClaim);
        MaterialButton remove = view.findViewById(R.id.sheetGroceryRemove);
        boolean canClear = state.amAdmin() || state.myUid.equals(item.getPurchasedBy()) || state.myUid.equals(item.getAddedBy());

        if (bought) {
            save.setVisibility(item.isOnBill() ? View.VISIBLE : View.GONE);
            save.setText(R.string.grocery_open_bill);
            save.setOnClickListener(v -> startActivity(new Intent(requireContext(), BillDetailActivity.class)
                    .putExtra(BillBaseActivity.EXTRA_HOUSEHOLD, state.householdId)
                    .putExtra(BillBaseActivity.EXTRA_BILL, item.getBillId())));
        } else {
            save.setVisibility(View.VISIBLE);
            save.setText(R.string.save);
            save.setOnClickListener(v -> save(view, state, item));
        }
        boughtIt.setVisibility(!bought && !someoneElse ? View.VISIBLE : View.GONE);
        boughtIt.setOnClickListener(v -> {
            List<String> ids = new ArrayList<>();
            ids.add(item.getItemId());
            dismissAllowingStateLoss();
            CheckoutSheet.open(getParentFragmentManager(), ids);
        });
        claim.setVisibility(!bought && !someoneElse ? View.VISIBLE : View.GONE);
        claim.setText(mine ? R.string.grocery_unclaim : R.string.grocery_claim);
        claim.setIconResource(mine ? R.drawable.ic_cart : R.drawable.ic_cart_add);
        claim.setOnClickListener(v -> run(mine ? repository.unclaim(state.householdId, item.getItemId())
                : repository.claim(state.householdId, item.getItemId()),
                mine ? getString(R.string.grocery_unclaimed) : getString(R.string.grocery_claimed, item.getName())));
        remove.setVisibility(!bought || canClear ? View.VISIBLE : View.GONE);
        remove.setText(bought ? R.string.grocery_clear : R.string.grocery_remove);
        remove.setOnClickListener(v -> new MaterialAlertDialogBuilder(requireContext())
                .setTitle(bought ? R.string.grocery_clear_title : R.string.grocery_remove_title)
                .setMessage(getString(bought ? R.string.grocery_clear_message : R.string.grocery_remove_message, item.getName()))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(bought ? R.string.grocery_clear : R.string.grocery_remove, (d, w) ->
                        run(bought ? repository.clear(state.householdId, item.getItemId())
                                : repository.remove(state.householdId, item.getItemId()),
                                getString(R.string.grocery_removed, item.getName())))
                .show());
        setEnabled(view, !busy);
    }

    private String status(HouseholdState state, GroceryItem item, boolean mine, boolean someoneElse) {
        if (item.isPurchased()) {
            String line = getString(R.string.grocery_bought_by, Ui.who(requireContext(), state, item.getPurchasedBy()),
                    Ui.money(item.getPriceCents()));
            return line + "\n" + getString(item.isOnBill() ? R.string.grocery_on_bill_long : R.string.grocery_archived_long);
        }
        if (mine) return getString(R.string.grocery_in_your_cart);
        if (someoneElse) return getString(R.string.grocery_getting_it, Ui.who(requireContext(), state, item.getClaimedBy()));
        return getString(R.string.grocery_added_by, Ui.who(requireContext(), state, item.getAddedBy()));
    }

    private void setQuantity(View view, int value) {
        quantity = Math.max(1, Math.min(GroceryItem.MAX_QUANTITY, value));
        ((TextView) view.findViewById(R.id.sheetGroceryQuantity)).setText(String.valueOf(quantity));
        view.findViewById(R.id.sheetGroceryLess).setEnabled(!busy && quantity > 1);
        view.findViewById(R.id.sheetGroceryMore).setEnabled(!busy && quantity < GroceryItem.MAX_QUANTITY);
    }

    private void save(View view, HouseholdState state, GroceryItem item) {
        TextInputLayout nameLayout = view.findViewById(R.id.sheetGroceryNameLayout);
        TextInputEditText input = view.findViewById(R.id.sheetGroceryName);
        String name = input.getText() == null ? "" : input.getText().toString().trim();
        nameLayout.setError(null);
        if (name.isEmpty() || name.length() > GroceryItem.MAX_NAME) {
            nameLayout.setError(getString(R.string.grocery_name_error));
            return;
        }
        boolean shared = ((MaterialSwitch) view.findViewById(R.id.sheetGroceryShared)).isChecked();
        run(repository.edit(state.householdId, item.getItemId(), name, quantity, shared), getString(R.string.grocery_saved));
    }

    private GroceryItem find(HouseholdState state) {
        if (!state.isReady() || getArguments() == null) return null;
        return state.grocery(getArguments().getString(ARG_ID));
    }

    private void run(Task<Void> task, String doneMessage) {
        if (busy) return;
        busy = true;
        View view = getView();
        if (view != null) setEnabled(view, false);
        task.addOnCompleteListener(requireActivity(), result -> {
            busy = false;
            if (!isAdded()) return;
            if (result.isSuccessful()) {
                Toast.makeText(requireContext(), doneMessage, Toast.LENGTH_SHORT).show();
                dismissAllowingStateLoss();
            } else {
                View root = getView();
                if (root == null) return;
                setEnabled(root, true);
                TextView error = root.findViewById(R.id.sheetGroceryError);
                error.setText(Errors.message(requireContext(), result.getException()));
                error.setVisibility(View.VISIBLE);
            }
        });
    }

    private void setEnabled(View view, boolean enabled) {
        view.findViewById(R.id.sheetGrocerySave).setEnabled(enabled);
        view.findViewById(R.id.sheetGroceryBought).setEnabled(enabled);
        view.findViewById(R.id.sheetGroceryClaim).setEnabled(enabled);
        view.findViewById(R.id.sheetGroceryRemove).setEnabled(enabled);
        if (enabled) setQuantity(view, quantity);
    }
}
