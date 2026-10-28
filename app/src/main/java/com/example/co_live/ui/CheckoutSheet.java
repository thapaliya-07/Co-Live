package com.example.co_live.ui;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.FragmentManager;
import androidx.lifecycle.ViewModelProvider;
import com.example.co_live.R;
import com.example.co_live.data.BillRepository;
import com.example.co_live.data.BillSplitter;
import com.example.co_live.data.GroceryRepository;
import com.example.co_live.model.GroceryItem;
import com.example.co_live.model.Roommate;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.TimeZone;

/**
 * "I bought these": enter what each item cost. Shared items are added up into one Common goods
 * bill split equally between roommates, with you as the one who paid (UML markPurchased(price)).
 */
public class CheckoutSheet extends BottomSheetDialogFragment {
    private static final String TAG = "checkout";
    private static final String ARG_IDS = "itemIds";

    private final GroceryRepository repository = new GroceryRepository();
    private final List<GroceryItem> items = new ArrayList<>();
    private final List<TextInputLayout> prices = new ArrayList<>();
    private SessionViewModel session;
    private boolean saving;

    public static void open(FragmentManager fm, List<String> itemIds) {
        if (itemIds.isEmpty() || fm.findFragmentByTag(TAG) != null) return;
        CheckoutSheet sheet = new CheckoutSheet();
        Bundle args = new Bundle();
        args.putStringArrayList(ARG_IDS, new ArrayList<>(itemIds));
        sheet.setArguments(args);
        sheet.show(fm, TAG);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.sheet_checkout, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        session = new ViewModelProvider(requireActivity()).get(SessionViewModel.class);
        HouseholdState state = session.current();
        List<String> ids = getArguments() == null ? null : getArguments().getStringArrayList(ARG_IDS);
        if (ids != null && state.isReady()) {
            for (String id : ids) {
                GroceryItem item = state.grocery(id);
                if (item != null && !item.isPurchased()) items.add(item);
            }
        }
        if (items.isEmpty()) {
            dismissAllowingStateLoss();
            return;
        }
        LinearLayout rows = view.findViewById(R.id.checkoutRows);
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        for (int i = 0; i < items.size(); i++) {
            GroceryItem item = items.get(i);
            View row = inflater.inflate(R.layout.row_checkout, rows, false);
            ((TextView) row.findViewById(R.id.checkoutName)).setText(item.getQuantity() > 1
                    ? getString(R.string.grocery_name_quantity, item.getName(), item.getQuantity()) : item.getName());
            ((TextView) row.findViewById(R.id.checkoutMeta)).setText(
                    item.isShared() ? R.string.grocery_kind_shared : R.string.grocery_kind_personal);
            TextInputLayout price = row.findViewById(R.id.checkoutPriceLayout);
            TextInputEditText input = row.findViewById(R.id.checkoutPrice);
            // Every row shares one view id, so Android must not restore one row's text into all of them.
            input.setSaveEnabled(false);
            input.addTextChangedListener(watcher);
            prices.add(price);
            rows.addView(row);
        }
        prices.get(0).getEditText().requestFocus();
        view.findViewById(R.id.checkoutSave).setOnClickListener(v -> save(view));
        updateSummary(view);
    }

    private final TextWatcher watcher = new TextWatcher() {
        @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
        @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
        @Override public void afterTextChanged(Editable s) {
            View view = getView();
            if (view != null) updateSummary(view);
        }
    };

    /** Empty means it cost nothing to share (a freebie, or you'd rather not split it); -1 is invalid. */
    private long cents(int index) {
        TextInputLayout layout = prices.get(index);
        String text = layout.getEditText() == null || layout.getEditText().getText() == null ? ""
                : layout.getEditText().getText().toString().trim();
        return text.isEmpty() ? 0 : BillSplitter.parseCents(text);
    }

    private void updateSummary(View view) {
        long shared = 0;
        long personal = 0;
        for (int i = 0; i < items.size(); i++) {
            long value = Math.max(0, cents(i));
            if (items.get(i).isShared()) shared += value;
            else personal += value;
        }
        int people = Math.max(1, session.current().roommates.size());
        StringBuilder summary = new StringBuilder();
        if (shared > 0) {
            long[] split = BillSplitter.split(BillSplitter.SplitType.EQUAL, shared, people, null);
            summary.append(people > 1
                    ? getString(R.string.checkout_summary_shared, Ui.money(shared), people, Ui.money(split[0]))
                    : getString(R.string.checkout_summary_alone, Ui.money(shared)));
        }
        if (personal > 0) {
            if (summary.length() > 0) summary.append('\n');
            summary.append(getString(R.string.checkout_summary_personal, Ui.money(personal)));
        }
        if (summary.length() == 0) summary.append(getString(R.string.checkout_summary_empty));
        ((TextView) view.findViewById(R.id.checkoutSummary)).setText(summary);
    }

    private void save(View view) {
        if (saving) return;
        HouseholdState state = session.current();
        List<GroceryRepository.Purchase> purchases = new ArrayList<>();
        List<String> sharedNames = new ArrayList<>();
        boolean valid = true;
        for (int i = 0; i < items.size(); i++) {
            long value = cents(i);
            prices.get(i).setError(null);
            if (value < 0) {
                prices.get(i).setError(getString(R.string.checkout_price_error));
                valid = false;
                continue;
            }
            GroceryItem item = items.get(i);
            purchases.add(new GroceryRepository.Purchase(item.getItemId(), value));
            if (item.isShared() && value > 0) sharedNames.add(item.getName());
        }
        if (!valid) return;
        if (!state.isReady()) {
            showError(view, getString(R.string.error_offline));
            return;
        }
        List<BillRepository.Member> members = new ArrayList<>();
        for (Roommate r : state.roommates) {
            String email = r.getEmail();
            members.add(new BillRepository.Member(r.getUserId(), email == null || email.isEmpty() ? r.getUserId() : email));
        }
        setSaving(view, true);
        repository.purchase(state.householdId, purchases, members, GroceryRepository.billTitle(sharedNames), todayUtc())
                .addOnCompleteListener(requireActivity(), task -> {
                    if (!isAdded()) return;
                    setSaving(view, false);
                    if (task.isSuccessful()) {
                        Toast.makeText(requireContext(), sharedNames.isEmpty() ? getString(R.string.checkout_done)
                                : getString(R.string.checkout_done_bill), Toast.LENGTH_SHORT).show();
                        dismissAllowingStateLoss();
                    } else {
                        showError(view, Errors.message(requireContext(), task.getException()));
                    }
                });
    }

    /** Bill due dates are UTC midnights, like the date picker on Add bill. */
    private static Date todayUtc() {
        Calendar local = Calendar.getInstance();
        Calendar utc = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        utc.clear();
        utc.set(local.get(Calendar.YEAR), local.get(Calendar.MONTH), local.get(Calendar.DAY_OF_MONTH));
        return utc.getTime();
    }

    private void setSaving(View view, boolean value) {
        saving = value;
        MaterialButton save = view.findViewById(R.id.checkoutSave);
        save.setEnabled(!value);
        save.setText(value ? R.string.saving : R.string.checkout_save);
        if (value) view.findViewById(R.id.checkoutError).setVisibility(View.GONE);
    }

    private void showError(View view, String message) {
        TextView error = view.findViewById(R.id.checkoutError);
        error.setText(message);
        error.setVisibility(View.VISIBLE);
    }
}
