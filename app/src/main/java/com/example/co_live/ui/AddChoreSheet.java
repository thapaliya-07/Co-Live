package com.example.co_live.ui;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.ViewModelProvider;
import com.example.co_live.R;
import com.example.co_live.chore.ChoreScheduler;
import com.example.co_live.data.ChoreRepository;
import com.example.co_live.data.Validation;
import com.example.co_live.model.Chore;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.datepicker.CalendarConstraints;
import com.google.android.material.datepicker.DateValidatorPointForward;
import com.google.android.material.datepicker.MaterialDatePicker;
import com.google.android.material.slider.Slider;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import java.util.Calendar;
import java.util.Date;
import java.util.TimeZone;

/** Quick "add a chore" sheet: a name is the only thing you must type; sensible defaults do the rest. */
public class AddChoreSheet extends BottomSheetDialogFragment {
    public static final String TAG = "addChore";
    private static final String STATE_DUE = "due";
    private static final String DATE_PICKER = "duePicker";

    private final ChoreRepository repository = new ChoreRepository();
    private SessionViewModel session;
    private Date dueDate;
    private boolean saving;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.sheet_add_chore, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        session = new ViewModelProvider(requireActivity()).get(SessionViewModel.class);
        dueDate = savedInstanceState != null && savedInstanceState.containsKey(STATE_DUE)
                ? new Date(savedInstanceState.getLong(STATE_DUE))
                : ChoreScheduler.startOfDay(new Date());

        MaterialButton dueButton = view.findViewById(R.id.choreDueButton);
        updateDueButton(dueButton);
        dueButton.setOnClickListener(v -> pickDate());
        // After rotation the picker is restored by the fragment manager but its listener is not.
        @SuppressWarnings("unchecked")
        MaterialDatePicker<Long> restored = (MaterialDatePicker<Long>) getChildFragmentManager().findFragmentByTag(DATE_PICKER);
        if (restored != null) listenTo(restored);

        Slider effort = view.findViewById(R.id.choreEffort);
        TextView effortLabel = view.findViewById(R.id.choreEffortLabel);
        effortLabel.setText(getString(R.string.chore_effort, Ui.pointsLabel(requireContext(), (int) effort.getValue())));
        effort.addOnChangeListener((slider, value, fromUser) ->
                effortLabel.setText(getString(R.string.chore_effort, Ui.pointsLabel(requireContext(), (int) value))));

        view.findViewById(R.id.saveChoreButton).setOnClickListener(v -> save(view));
        view.findViewById(R.id.choreTitleInput).requestFocus();
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (dueDate != null) outState.putLong(STATE_DUE, dueDate.getTime());
    }

    private void pickDate() {
        if (getChildFragmentManager().findFragmentByTag(DATE_PICKER) != null) return;
        MaterialDatePicker<Long> picker = MaterialDatePicker.Builder.datePicker()
                .setTitleText(R.string.chore_due)
                .setSelection(toUtcMidnight(dueDate))
                .setCalendarConstraints(new CalendarConstraints.Builder()
                        .setValidator(DateValidatorPointForward.from(toUtcMidnight(ChoreScheduler.startOfDay(new Date()))))
                        .build())
                .build();
        listenTo(picker);
        picker.show(getChildFragmentManager(), DATE_PICKER);
    }

    private void listenTo(MaterialDatePicker<Long> picker) {
        picker.addOnPositiveButtonClickListener(selection -> {
            if (selection == null) return;
            dueDate = fromUtcMidnight(selection);
            View view = getView();
            if (view != null) updateDueButton(view.findViewById(R.id.choreDueButton));
        });
    }

    private void updateDueButton(MaterialButton button) {
        Chore preview = new Chore();
        preview.setDueDate(dueDate);
        button.setText(Ui.dueLabel(requireContext(), preview, new Date()));
    }

    private void save(View view) {
        if (saving) return;
        HouseholdState state = session.current();
        TextInputLayout titleLayout = view.findViewById(R.id.choreTitleLayout);
        String title = text(view.findViewById(R.id.choreTitleInput));
        String description = text(view.findViewById(R.id.choreDescriptionInput));
        titleLayout.setError(null);
        if (!Validation.choreTitle(title)) {
            titleLayout.setError(getString(R.string.chore_title_error));
            return;
        }
        if (!state.isReady()) {
            showError(view, getString(R.string.error_offline));
            return;
        }
        int points = (int) ((Slider) view.findViewById(R.id.choreEffort)).getValue();
        setSaving(view, true);
        repository.add(state.householdId, title, description, dueDate, frequency(view), points, state.memberUids())
                .addOnCompleteListener(requireActivity(), task -> {
                    if (!isAdded()) return;
                    setSaving(view, false);
                    if (task.isSuccessful()) {
                        dismissAllowingStateLoss();
                    } else {
                        showError(view, Errors.message(requireContext(), task.getException()));
                    }
                });
    }

    private String frequency(View view) {
        int checked = ((ChipGroup) view.findViewById(R.id.choreFrequency)).getCheckedChipId();
        if (checked == R.id.frequencyDaily) return ChoreScheduler.DAILY;
        if (checked == R.id.frequencyWeekly) return ChoreScheduler.WEEKLY;
        if (checked == R.id.frequencyMonthly) return ChoreScheduler.MONTHLY;
        return ChoreScheduler.ONCE;
    }

    private void setSaving(View view, boolean value) {
        saving = value;
        MaterialButton save = view.findViewById(R.id.saveChoreButton);
        save.setEnabled(!value);
        save.setText(value ? R.string.saving : R.string.save_chore);
        if (value) view.findViewById(R.id.addChoreError).setVisibility(View.GONE);
    }

    private void showError(View view, String message) {
        TextView error = view.findViewById(R.id.addChoreError);
        error.setText(message);
        error.setVisibility(View.VISIBLE);
    }

    private static String text(TextInputEditText input) {
        return input.getText() == null ? "" : input.getText().toString().trim();
    }

    /** The date picker works in UTC midnights; chores store the local start of that day. */
    private static long toUtcMidnight(Date localDay) {
        Calendar local = Calendar.getInstance();
        local.setTime(localDay);
        Calendar utc = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        utc.clear();
        utc.set(local.get(Calendar.YEAR), local.get(Calendar.MONTH), local.get(Calendar.DAY_OF_MONTH));
        return utc.getTimeInMillis();
    }

    private static Date fromUtcMidnight(long utcMillis) {
        Calendar utc = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        utc.setTimeInMillis(utcMillis);
        Calendar local = Calendar.getInstance();
        local.clear();
        local.set(utc.get(Calendar.YEAR), utc.get(Calendar.MONTH), utc.get(Calendar.DAY_OF_MONTH));
        return local.getTime();
    }
}
