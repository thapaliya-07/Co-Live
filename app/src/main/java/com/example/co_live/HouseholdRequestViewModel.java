package com.example.co_live;

import androidx.lifecycle.ViewModel;
import com.google.android.gms.tasks.Task;

/** Retains a mutation through rotation so a second request is not submitted. */
public class HouseholdRequestViewModel extends ViewModel {
    Task<Void> request;
}

