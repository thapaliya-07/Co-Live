package com.example.co_live;
import androidx.lifecycle.ViewModel;
import com.google.android.gms.tasks.Task;
import com.google.firebase.auth.AuthResult;

/** Retains an in-flight request across rotation without storing form credentials. */
public class AuthRequestViewModel extends ViewModel {
    Task<AuthResult> request;
}

