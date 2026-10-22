package com.yatrasetu.demo1;

import androidx.lifecycle.ViewModel;
import com.google.android.gms.tasks.Task;

/** Retains a mutation through rotation so a second request is not submitted. */
public class HouseholdRequestViewModel extends ViewModel {
    Task<Void> request;
}
