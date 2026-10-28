package com.example.co_live.ui;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import com.example.co_live.R;

/**
 * Placeholder tab for the Payment and Billing component. Replace this fragment and
 * fragment_bills.xml; read household data from SessionViewModel like the other tabs.
 */
public class BillsFragment extends Fragment {
    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_bills, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        ((ImageView) view.findViewById(R.id.emptyIcon)).setImageResource(R.drawable.ic_bills);
        ((TextView) view.findViewById(R.id.emptyTitle)).setText(R.string.bills_coming_title);
        ((TextView) view.findViewById(R.id.emptyBody)).setText(R.string.bills_coming_body);
    }
}
