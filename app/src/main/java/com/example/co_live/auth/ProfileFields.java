package com.example.co_live.auth;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * What goes into users/{uid}. {@code serverTime} is FieldValue.serverTimestamp() in the app; the
 * rules insist the agreement time is the server's, so nobody can backdate it.
 */
public final class ProfileFields {
    /**
     * Keep in step with the users/{uid} key list in firestore.rules. "phone" is no longer asked for,
     * but accounts made before that may still have one, so it stays allowed.
     */
    public static final Set<String> ALLOWED = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "uid", "displayName", "phone", "email", "dateOfBirth", "guidelinesVersion", "guidelinesAcceptedAt",
            "householdId", "membershipId", "createdAt", "updatedAt")));

    private ProfileFields() {
    }

    public static Map<String, Object> signUp(String uid, String name, String email,
            BirthDate birthDate, Object serverTime) {
        Map<String, Object> profile = completion(uid, birthDate, serverTime);
        profile.put("displayName", name.trim());
        profile.put("email", email.trim().toLowerCase(Locale.ROOT));
        profile.put("createdAt", serverTime);
        return profile;
    }

    /** For accounts made before birth dates and guidelines: never touches the household pointer. */
    public static Map<String, Object> completion(String uid, BirthDate birthDate, Object serverTime) {
        Map<String, Object> profile = new HashMap<>();
        profile.put("uid", uid);
        if (birthDate != null) profile.put("dateOfBirth", birthDate.iso());
        profile.put("guidelinesVersion", (long) Guidelines.CURRENT_VERSION);
        profile.put("guidelinesAcceptedAt", serverTime);
        profile.put("updatedAt", serverTime);
        return profile;
    }
}
