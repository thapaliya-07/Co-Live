package com.example.co_live.auth;

import android.os.Bundle;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;
import com.example.co_live.R;
import com.example.co_live.ui.Motion;
import com.google.android.material.datepicker.CalendarConstraints;
import com.google.android.material.datepicker.DateValidatorPointBackward;
import com.google.android.material.datepicker.MaterialDatePicker;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import java.text.DateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.TimeZone;

/**
 * A date of birth chosen from Material's calendar, never typed, so it is always a real date.
 * The calendar opens near a typical birth year and greys out anyone under 13.
 */
public final class BirthDateField {
    private static final String PICKER_TAG = "birth_date_picker";
    private static final String STATE_KEY = "birth_date";

    private final AppCompatActivity activity;
    private final TextInputLayout layout;
    private final TextInputEditText input;
    private BirthDate value;

    public BirthDateField(AppCompatActivity activity, Bundle savedInstanceState) {
        this.activity = activity;
        layout = activity.findViewById(R.id.birthDateLayout);
        input = activity.findViewById(R.id.birthDateInput);
        input.setOnClickListener(v -> open());
        layout.setEndIconOnClickListener(v -> open());
        if (savedInstanceState != null) set(BirthDate.parse(savedInstanceState.getString(STATE_KEY)));
        // After rotation the open picker is restored by the fragment manager; listen to it again.
        Fragment open = activity.getSupportFragmentManager().findFragmentByTag(PICKER_TAG);
        if (open instanceof MaterialDatePicker) listen(castPicker(open));
    }

    public static BirthDate today() {
        Calendar now = Calendar.getInstance();
        return BirthDate.of(now.get(Calendar.YEAR), now.get(Calendar.MONTH) + 1, now.get(Calendar.DAY_OF_MONTH));
    }

    public BirthDate value() {
        return value;
    }

    public void save(Bundle outState) {
        if (value != null) outState.putString(STATE_KEY, value.iso());
    }

    public TextInputLayout layout() {
        return layout;
    }

    private void open() {
        if (activity.getSupportFragmentManager().findFragmentByTag(PICKER_TAG) != null) return;
        BirthDate today = today();
        long latest = AgePolicy.latestAllowed(today).utcMillis();
        long earliest = today.minusYears(AgePolicy.MAX_AGE).utcMillis();
        long openAt = value != null ? value.utcMillis() : AgePolicy.pickerStart(today).utcMillis();
        CalendarConstraints constraints = new CalendarConstraints.Builder()
                .setStart(earliest)
                .setEnd(latest)
                .setOpenAt(openAt)
                .setValidator(DateValidatorPointBackward.before(latest + 1))
                .build();
        MaterialDatePicker<Long> picker = MaterialDatePicker.Builder.datePicker()
                .setTitleText(R.string.date_of_birth_pick)
                .setSelection(openAt)
                .setCalendarConstraints(constraints)
                .build();
        listen(picker);
        picker.show(activity.getSupportFragmentManager(), PICKER_TAG);
    }

    private void listen(MaterialDatePicker<Long> picker) {
        picker.addOnPositiveButtonClickListener(selection -> {
            if (selection == null) return;
            set(BirthDate.fromUtcMillis(selection));
            layout.setError(null);
            Motion.confirm(layout);
        });
    }

    private void set(BirthDate date) {
        value = date;
        if (date == null) {
            input.setText(null);
            return;
        }
        // The picker works in UTC midnights; format in UTC so the shown day is the chosen day.
        DateFormat format = DateFormat.getDateInstance(DateFormat.LONG);
        format.setTimeZone(TimeZone.getTimeZone("UTC"));
        input.setText(format.format(new Date(date.utcMillis())));
    }

    @SuppressWarnings("unchecked")
    private static MaterialDatePicker<Long> castPicker(Fragment fragment) {
        return (MaterialDatePicker<Long>) fragment;
    }
}
