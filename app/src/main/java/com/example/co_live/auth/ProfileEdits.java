package com.example.co_live.auth;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Checks for the profile screens (edit name, change email). Free of Android so it is unit tested;
 * the name limit is the same as sign-up and firestore.rules (60).
 */
public final class ProfileEdits {
    private ProfileEdits() {
    }

    /** Null when the name can be saved. */
    public static AuthForms.Problem nameProblem(String name) {
        String trimmed = name == null ? "" : name.trim();
        if (trimmed.isEmpty()) return AuthForms.Problem.REQUIRED;
        if (trimmed.length() > AuthForms.NAME_MAX) return AuthForms.Problem.TOO_LONG;
        return null;
    }

    /** What changes in users/{uid}: only the name and the update time. */
    public static Map<String, Object> nameChange(String name, Object serverTime) {
        Map<String, Object> change = new HashMap<>();
        change.put("displayName", name.trim());
        change.put("updatedAt", serverTime);
        return change;
    }

    /** New email plus the current password (Firebase asks for it before changing the email). */
    public static Map<AuthForms.Field, AuthForms.Problem> checkEmailChange(String currentEmail,
            String newEmail, String password) {
        Map<AuthForms.Field, AuthForms.Problem> problems = new EnumMap<>(AuthForms.Field.class);
        AuthForms.Problem email = AuthForms.emailProblem(newEmail);
        if (email == null && currentEmail != null
                && newEmail.trim().toLowerCase(Locale.ROOT).equals(currentEmail.trim().toLowerCase(Locale.ROOT))) {
            email = AuthForms.Problem.SAME_EMAIL;
        }
        if (email != null) problems.put(AuthForms.Field.EMAIL, email);
        if (password == null || password.isEmpty()) problems.put(AuthForms.Field.PASSWORD, AuthForms.Problem.REQUIRED);
        return problems;
    }
}
