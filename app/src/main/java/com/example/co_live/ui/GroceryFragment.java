package com.example.co_live.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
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
import com.example.co_live.data.GroceryRepository;
import com.example.co_live.model.GroceryItem;
import com.google.android.gms.tasks.Task;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import java.util.ArrayList;
import java.util.List;

/**
 * Shared shopping list (UML Grocery Item). Type a name and press enter to add it; tap the cart to
 * say "I'll get it"; tick it (or check out the cart) to record the price. Shared items become a
 * Common goods bill automatically.
 */
public class GroceryFragment extends Fragment implements GroceryAdapter.Listener {
    private final GroceryRepository repository = new GroceryRepository();
    private SessionViewModel session;
    private GroceryAdapter adapter;
    private ChipGroup filter;
    private RecyclerView list;
    private View empty;
    private View loading;
    private View cart;
    private TextInputEditText quickAdd;
    private boolean animatedOnce;
    private boolean adding;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_grocery, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        Ui.padForStatusBar(view.findViewById(R.id.groceryContent));
        session = new ViewModelProvider(requireActivity()).get(SessionViewModel.class);
        filter = view.findViewById(R.id.groceryFilter);
        list = view.findViewById(R.id.groceryList);
        empty = view.findViewById(R.id.groceryEmpty);
        loading = view.findViewById(R.id.groceryLoading);
        cart = view.findViewById(R.id.groceryCart);
        quickAdd = view.findViewById(R.id.groceryQuickAddInput);

        adapter = new GroceryAdapter(this);
        list.setLayoutManager(new LinearLayoutManager(requireContext()));
        list.setAdapter(adapter);
        filter.setOnCheckedStateChangeListener((group, ids) -> render(view, session.current()));
        ((TextInputLayout) view.findViewById(R.id.groceryQuickAdd)).setEndIconOnClickListener(v -> quickAdd());
        quickAdd.setOnEditorActionListener((v, actionId, event) -> {
            boolean enter = event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER
                    && event.getAction() == KeyEvent.ACTION_DOWN;
            if (actionId == EditorInfo.IME_ACTION_DONE || enter) {
                quickAdd();
                return true;
            }
            return false;
        });
        view.findViewById(R.id.groceryCheckout).setOnClickListener(v -> {
            List<String> ids = new ArrayList<>();
            for (GroceryItem item : session.current().myCart()) ids.add(item.getItemId());
            CheckoutSheet.open(getChildFragmentManager(), ids);
        });
        session.state().observe(getViewLifecycleOwner(), state -> render(view, state));
    }

    private void render(View view, HouseholdState state) {
        if (state == null) return;
        loading.setVisibility(state.status == HouseholdState.Status.LOADING ? View.VISIBLE : View.GONE);
        boolean ready = state.isReady();
        view.findViewById(R.id.groceryQuickAdd).setVisibility(ready ? View.VISIBLE : View.GONE);
        filter.setVisibility(ready ? View.VISIBLE : View.GONE);
        TextView subtitle = view.findViewById(R.id.grocerySubtitle);
        if (!ready) {
            adapter.submit(new ArrayList<>(), state);
            cart.setVisibility(View.GONE);
            subtitle.setText("");
            if (state.status == HouseholdState.Status.NO_HOUSEHOLD) {
                showEmpty(R.drawable.ic_settings_home, R.string.empty_no_household_title, R.string.empty_no_household_body,
                        R.string.set_up_household, v -> startActivity(new Intent(requireContext(), HouseholdDashboardActivity.class)));
            } else if (state.status == HouseholdState.Status.ERROR) {
                showEmpty(R.drawable.ic_cart, R.string.empty_error_title, R.string.empty_error_body,
                        R.string.try_again, v -> session.retry());
            } else {
                empty.setVisibility(View.GONE);
            }
            return;
        }
        int toBuy = state.toBuy().size();
        int inCart = state.myCart().size();
        subtitle.setText(inCart == 0
                ? getResources().getQuantityString(R.plurals.grocery_to_buy, toBuy, toBuy)
                : getString(R.string.grocery_subtitle_cart,
                        getResources().getQuantityString(R.plurals.grocery_to_buy, toBuy, toBuy),
                        getResources().getQuantityString(R.plurals.grocery_in_cart, inCart, inCart)));

        boolean showBought = filter.getCheckedChipId() == R.id.filterBought;
        List<GroceryItem> shown = showBought ? state.bought() : state.toBuy();
        adapter.submit(shown, state);
        if (!animatedOnce && !shown.isEmpty()) {
            animatedOnce = true;
            list.scheduleLayoutAnimation();
        }
        Ui.fade(cart, inCart > 0 && !showBought);
        if (inCart > 0) {
            ((TextView) view.findViewById(R.id.groceryCartText)).setText(
                    getResources().getQuantityString(R.plurals.grocery_in_cart, inCart, inCart));
        }
        if (!shown.isEmpty()) {
            Ui.fade(empty, false);
        } else if (state.partial) {
            showEmpty(R.drawable.ic_cart, R.string.empty_partial_title, R.string.empty_partial_body,
                    R.string.try_again, v -> session.retry());
        } else if (showBought) {
            showEmpty(R.drawable.ic_check, R.string.empty_bought_title, R.string.empty_bought_body, 0, null);
        } else {
            showEmpty(R.drawable.ic_cart, R.string.empty_grocery_title, R.string.empty_grocery_body, 0, null);
        }
    }

    /** Type, press enter, done: one item on the shared list. Details can be changed by tapping it. */
    private void quickAdd() {
        HouseholdState state = session.current();
        String name = quickAdd.getText() == null ? "" : quickAdd.getText().toString().trim();
        if (name.isEmpty() || adding || !state.isReady()) return;
        if (name.length() > GroceryItem.MAX_NAME) name = name.substring(0, GroceryItem.MAX_NAME);
        adding = true;
        String added = name;
        // Clear straight away so the next item can be typed; Firestore shows it instantly offline too.
        quickAdd.setText("");
        repository.add(state.householdId, added, 1, true).addOnCompleteListener(requireActivity(), task -> {
            adding = false;
            if (!isAdded()) return;
            if (!task.isSuccessful()) {
                if (quickAdd.getText() == null || quickAdd.getText().length() == 0) quickAdd.setText(added);
                snack(Errors.message(requireContext(), task.getException()));
            }
        });
        if (filter.getCheckedChipId() != R.id.filterToBuy) filter.check(R.id.filterToBuy);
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
    public void onBought(GroceryItem item) {
        List<String> ids = new ArrayList<>();
        ids.add(item.getItemId());
        CheckoutSheet.open(getChildFragmentManager(), ids);
    }

    @Override
    public void onToggleClaim(GroceryItem item) {
        HouseholdState state = session.current();
        if (!state.isReady()) return;
        boolean mine = item.isClaimed() && state.myUid.equals(item.getClaimedBy());
        Task<Void> task = mine ? repository.unclaim(state.householdId, item.getItemId())
                : repository.claim(state.householdId, item.getItemId());
        task.addOnCompleteListener(requireActivity(), result -> {
            if (!isAdded()) return;
            if (!result.isSuccessful()) snack(Errors.message(requireContext(), result.getException()));
            else if (!mine) snack(getString(R.string.grocery_claimed, item.getName()));
        });
    }

    @Override
    public void onOpen(GroceryItem item) {
        GrocerySheet.open(getChildFragmentManager(), item.getItemId());
    }

    private void snack(String message) {
        View root = getView();
        if (root == null) return;
        Snackbar snackbar = Snackbar.make(root, message, Snackbar.LENGTH_SHORT);
        if (cart.getVisibility() == View.VISIBLE) snackbar.setAnchorView(cart);
        snackbar.show();
    }
}
