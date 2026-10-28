package com.example.co_live.ui;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.lifecycle.ViewModelProvider;
import com.example.co_live.R;
import com.example.co_live.data.AnnouncementRepository;
import com.example.co_live.model.Announcement;
import com.google.android.gms.tasks.Task;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import java.util.ArrayList;
import java.util.List;

/** Write or edit a house board post (UML postAnnouncement / editAnnouncement). */
public class PostSheet extends BottomSheetDialogFragment {
    private static final String TAG = "post";
    private static final String ARG_ID = "announcementId";

    private final AnnouncementRepository repository = new AnnouncementRepository();
    private SessionViewModel session;
    private boolean saving;

    /** @param announcementId the post to edit, or null for a new one. */
    public static void open(FragmentManager fm, @Nullable String announcementId) {
        if (fm.findFragmentByTag(TAG) != null) return;
        PostSheet sheet = new PostSheet();
        Bundle args = new Bundle();
        args.putString(ARG_ID, announcementId);
        sheet.setArguments(args);
        sheet.show(fm, TAG);
    }

    /** Edit, pin or delete, offering only what this user may do (author edits; author or admin moderates). */
    public static void showActions(Fragment host, HouseholdState state, Announcement post) {
        if (!state.canModerate(post)) return;
        AnnouncementRepository repository = new AnnouncementRepository();
        List<String> labels = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        if (state.canEdit(post)) {
            labels.add(host.getString(R.string.board_edit));
            actions.add(() -> open(host.getChildFragmentManager(), post.getAnnouncementId()));
        }
        labels.add(host.getString(post.isPinned() ? R.string.board_unpin : R.string.board_pin));
        actions.add(() -> report(host, repository.setPinned(state.householdId, post.getAnnouncementId(), !post.isPinned()),
                host.getString(post.isPinned() ? R.string.board_unpinned : R.string.board_pinned_done)));
        labels.add(host.getString(R.string.delete));
        actions.add(() -> new MaterialAlertDialogBuilder(host.requireContext())
                .setTitle(R.string.board_delete_title)
                .setMessage(R.string.board_delete_message)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.delete, (d, w) -> report(host,
                        repository.delete(state.householdId, post.getAnnouncementId()), host.getString(R.string.board_deleted)))
                .show());
        new MaterialAlertDialogBuilder(host.requireContext())
                .setItems(labels.toArray(new String[0]), (dialog, which) -> actions.get(which).run())
                .show();
    }

    private static void report(Fragment host, Task<Void> task, String done) {
        task.addOnCompleteListener(host.requireActivity(), result -> {
            if (!host.isAdded()) return;
            Toast.makeText(host.requireContext(), result.isSuccessful() ? done
                    : Errors.message(host.requireContext(), result.getException()), Toast.LENGTH_SHORT).show();
        });
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.sheet_post, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        session = new ViewModelProvider(requireActivity()).get(SessionViewModel.class);
        Announcement editing = editing();
        if (editing != null) {
            ((TextView) view.findViewById(R.id.postHeading)).setText(R.string.board_edit_title);
            ((MaterialButton) view.findViewById(R.id.postSave)).setText(R.string.save);
            if (savedInstanceState == null) {
                ((TextInputEditText) view.findViewById(R.id.postMessageInput)).setText(editing.getMessage());
                ((MaterialSwitch) view.findViewById(R.id.postPinSwitch)).setChecked(editing.isPinned());
            }
        }
        view.findViewById(R.id.postSave).setOnClickListener(v -> save(view));
        view.findViewById(R.id.postMessageInput).requestFocus();
    }

    private Announcement editing() {
        String id = getArguments() == null ? null : getArguments().getString(ARG_ID);
        return id == null ? null : session.current().announcement(id);
    }

    private void save(View view) {
        if (saving) return;
        HouseholdState state = session.current();
        TextInputLayout layout = view.findViewById(R.id.postMessageLayout);
        TextInputEditText input = view.findViewById(R.id.postMessageInput);
        String message = input.getText() == null ? "" : input.getText().toString().trim();
        boolean pinned = ((MaterialSwitch) view.findViewById(R.id.postPinSwitch)).isChecked();
        layout.setError(null);
        // UML validateMessage().
        if (!Announcement.isValidMessage(message)) {
            layout.setError(getString(R.string.board_message_error));
            return;
        }
        if (!state.isReady()) {
            showError(view, getString(R.string.error_offline));
            return;
        }
        Announcement editing = editing();
        setSaving(view, true);
        Task<Void> task = editing == null ? repository.post(state.householdId, message, pinned)
                : repository.edit(state.householdId, editing.getAnnouncementId(), message, pinned);
        task.addOnCompleteListener(requireActivity(), result -> {
            if (!isAdded()) return;
            setSaving(view, false);
            if (result.isSuccessful()) {
                Toast.makeText(requireContext(), editing == null ? R.string.board_posted : R.string.board_saved,
                        Toast.LENGTH_SHORT).show();
                dismissAllowingStateLoss();
            } else {
                showError(view, Errors.message(requireContext(), result.getException()));
            }
        });
    }

    private void setSaving(View view, boolean value) {
        saving = value;
        MaterialButton save = view.findViewById(R.id.postSave);
        save.setEnabled(!value);
        if (value) view.findViewById(R.id.postError).setVisibility(View.GONE);
    }

    private void showError(View view, String message) {
        TextView error = view.findViewById(R.id.postError);
        error.setText(message);
        error.setVisibility(View.VISIBLE);
    }
}
