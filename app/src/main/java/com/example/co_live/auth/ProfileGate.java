package com.example.co_live.auth;

import android.app.Activity;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;

/** Asks users/{uid} whether this account still owes a date of birth or the current guidelines. */
public final class ProfileGate {
    public interface Callback {
        void onResult(boolean needsCompletion, boolean hasBirthDate);
    }

    private ProfileGate() {
    }

    /** Never blocks anyone: if the profile cannot be read (offline, new phone), the answer is "fine". */
    public static void check(Activity activity, String uid, Callback callback) {
        FirebaseFirestore.getInstance().collection("users").document(uid).get()
                .addOnCompleteListener(activity, task -> {
                    if (!task.isSuccessful() || task.getResult() == null) {
                        callback.onResult(false, true);
                        return;
                    }
                    DocumentSnapshot profile = task.getResult();
                    String birthDate = profile.getString("dateOfBirth");
                    Long version = profile.getLong("guidelinesVersion");
                    callback.onResult(Guidelines.profileNeedsCompletion(birthDate, version),
                            BirthDate.parse(birthDate) != null);
                });
    }
}
