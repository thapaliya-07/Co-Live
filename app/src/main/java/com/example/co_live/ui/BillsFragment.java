package com.example.co_live.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.example.co_live.AddBillActivity;
import com.example.co_live.BillBaseActivity;
import com.example.co_live.BillDetailActivity;
import com.example.co_live.HouseholdDashboardActivity;
import com.example.co_live.PaymentsActivity;
import com.example.co_live.R;
import com.example.co_live.data.BillRepository;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton;
import com.google.firebase.firestore.DocumentSnapshot;
import java.util.ArrayList;
import java.util.List;

/**
 * Bills tab (UML Bill + Payment): what I owe and am owed, payments waiting for me, and the
 * household's bills. Adding, paying and confirming happen on the Bill screens.
 */
public class BillsFragment extends Fragment implements BillAdapter.Listener {
    private SessionViewModel session;
    private BillAdapter adapter;
    private ChipGroup filter;
    private RecyclerView list;
    private View empty;
    private View loading;
    private ExtendedFloatingActionButton addButton;
    private boolean animatedOnce;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_bills, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        Ui.padForStatusBar(view.findViewById(R.id.billsContent));
        session = new ViewModelProvider(requireActivity()).get(SessionViewModel.class);
        filter = view.findViewById(R.id.billsFilter);
        list = view.findViewById(R.id.billsList);
        empty = view.findViewById(R.id.billsEmpty);
        loading = view.findViewById(R.id.billsLoading);
        addButton = view.findViewById(R.id.addBillButton);

        adapter = new BillAdapter(this);
        list.setLayoutManager(new LinearLayoutManager(requireContext()));
        list.setAdapter(adapter);
        list.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                if (dy > 6) addButton.shrink();
                else if (dy < -6) addButton.extend();
            }
        });
        filter.setOnCheckedStateChangeListener((group, ids) -> render(view, session.current()));
        addButton.setOnClickListener(v -> open(AddBillActivity.class, null));
        view.findViewById(R.id.billsHistory).setOnClickListener(v -> open(PaymentsActivity.class, null));
        view.findViewById(R.id.billsToConfirm).setOnClickListener(v -> open(PaymentsActivity.class, null));
        session.state().observe(getViewLifecycleOwner(), state -> render(view, state));
    }

    private void render(View view, HouseholdState state) {
        if (state == null) return;
        loading.setVisibility(state.status == HouseholdState.Status.LOADING ? View.VISIBLE : View.GONE);
        boolean ready = state.isReady();
        view.findViewById(R.id.billsSummary).setVisibility(ready ? View.VISIBLE : View.GONE);
        view.findViewById(R.id.billsHistory).setVisibility(ready ? View.VISIBLE : View.GONE);
        filter.setVisibility(ready ? View.VISIBLE : View.GONE);
        if (!ready) {
            adapter.submit(new ArrayList<>(), state);
            addButton.hide();
            view.findViewById(R.id.billsToConfirm).setVisibility(View.GONE);
            if (state.status == HouseholdState.Status.NO_HOUSEHOLD) {
                showEmpty(R.drawable.ic_settings_home, R.string.empty_no_household_title, R.string.empty_no_household_body,
                        R.string.set_up_household, v -> startActivity(new Intent(requireContext(), HouseholdDashboardActivity.class)));
            } else if (state.status == HouseholdState.Status.ERROR) {
                showEmpty(R.drawable.ic_bills, R.string.empty_error_title, R.string.empty_error_body,
                        R.string.try_again, v -> session.retry());
            } else {
                empty.setVisibility(View.GONE);
            }
            return;
        }
        addButton.show();
        ((TextView) view.findViewById(R.id.billsIOwe)).setText(Ui.money(state.iOweCents()));
        ((TextView) view.findViewById(R.id.billsOwedToMe)).setText(Ui.money(state.owedToMeCents()));
        Ui.fade(view.findViewById(R.id.billsToConfirm), state.paymentsToConfirm > 0);
        if (state.paymentsToConfirm > 0) {
            ((TextView) view.findViewById(R.id.billsToConfirmText)).setText(getResources().getQuantityString(
                    R.plurals.payments_to_confirm, state.paymentsToConfirm, state.paymentsToConfirm));
        }

        boolean settled = filter.getCheckedChipId() == R.id.filterSettledBills;
        List<DocumentSnapshot> shown = new ArrayList<>();
        for (DocumentSnapshot bill : state.bills) {
            if (BillRepository.OPEN.equals(bill.getString("status")) != settled) shown.add(bill);
        }
        adapter.submit(shown, state);
        if (!animatedOnce && !shown.isEmpty()) {
            animatedOnce = true;
            list.scheduleLayoutAnimation();
        }
        if (!shown.isEmpty()) {
            Ui.fade(empty, false);
        } else if (state.partial) {
            showEmpty(R.drawable.ic_bills, R.string.empty_partial_title, R.string.empty_partial_body,
                    R.string.try_again, v -> session.retry());
        } else if (settled) {
            showEmpty(R.drawable.ic_check, R.string.empty_settled_title, R.string.empty_settled_body, 0, null);
        } else {
            showEmpty(R.drawable.ic_bills, R.string.empty_bills_title, R.string.empty_bills_body,
                    R.string.add_bill, v -> open(AddBillActivity.class, null));
        }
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
    public void onOpen(DocumentSnapshot bill) {
        open(BillDetailActivity.class, bill.getId());
    }

    private void open(Class<?> screen, String billId) {
        HouseholdState state = session.current();
        if (!state.isReady()) return;
        Intent intent = new Intent(requireContext(), screen).putExtra(BillBaseActivity.EXTRA_HOUSEHOLD, state.householdId);
        if (billId != null) intent.putExtra(BillBaseActivity.EXTRA_BILL, billId);
        startActivity(intent);
    }
}
