package com.example.co_live.ui;

import android.content.Context;
import com.example.co_live.R;
import com.google.firebase.firestore.FirebaseFirestoreException;

/** Turns Firestore failures into short, calm sentences; never shows raw exception text. */
public final class Errors {
    private Errors() {
    }

    public static String message(Context context, Exception error) {
        int message = R.string.error_generic;
        if (error instanceof FirebaseFirestoreException) {
            switch (((FirebaseFirestoreException) error).getCode()) {
                case UNAVAILABLE:
                case DEADLINE_EXCEEDED: message = R.string.error_offline; break;
                case PERMISSION_DENIED: message = R.string.error_not_allowed; break;
                case FAILED_PRECONDITION:
                case ABORTED: message = R.string.error_changed; break;
                case UNAUTHENTICATED: message = R.string.household_sign_in_again; break;
                case RESOURCE_EXHAUSTED: message = R.string.auth_error_rate_limit; break;
                default: break;
            }
        }
        return context.getString(message);
    }
}
