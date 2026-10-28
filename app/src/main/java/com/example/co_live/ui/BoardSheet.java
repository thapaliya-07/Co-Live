package com.example.co_live.ui;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.FragmentManager;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.example.co_live.R;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;

/** The whole house board (UML openBoard -> getAnnouncements -> display board): pinned first, then newest. */
public class BoardSheet extends BottomSheetDialogFragment {
    private static final String TAG = "board";

    private SessionViewModel session;
    private AnnouncementAdapter adapter;
    private long seenUpTo;

    public static void open(FragmentManager fm) {
        if (fm.findFragmentByTag(TAG) == null) new BoardSheet().show(fm, TAG);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.sheet_board, container, false);
    }

    @Override
    public void onStart() {
        super.onStart();
        if (getDialog() instanceof BottomSheetDialog) {
            BottomSheetBehavior<?> behavior = ((BottomSheetDialog) getDialog()).getBehavior();
            behavior.setSkipCollapsed(true);
            behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
        }
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        session = new ViewModelProvider(requireActivity()).get(SessionViewModel.class);
        // Keep the "New" tags for as long as the board stays open.
        seenUpTo = BoardSeen.seenUpTo(requireContext(), session.current().householdId);
        adapter = new AnnouncementAdapter(post -> PostSheet.showActions(this, session.current(), post), 0);
        RecyclerView list = view.findViewById(R.id.boardList);
        list.setLayoutManager(new LinearLayoutManager(requireContext()));
        list.setAdapter(adapter);
        view.findViewById(R.id.boardPost).setOnClickListener(v -> PostSheet.open(getChildFragmentManager(), null));
        session.state().observe(getViewLifecycleOwner(), state -> {
            if (!state.isReady()) {
                dismissAllowingStateLoss();
                return;
            }
            adapter.submit(state.announcements, state, seenUpTo);
            view.findViewById(R.id.boardEmpty).setVisibility(state.announcements.isEmpty() ? View.VISIBLE : View.GONE);
            BoardSeen.markSeen(requireContext(), state.householdId, state.announcements);
        });
    }
}
