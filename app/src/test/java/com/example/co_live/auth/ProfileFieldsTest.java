package com.example.co_live.auth;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Map;
import org.junit.Test;

public class ProfileFieldsTest {
    private static final Object NOW = new Object();

    @Test
    public void signUpSavesEverythingTheRulesAllowAndNothingElse() {
        Map<String, Object> profile = ProfileFields.signUp("uid1", " Alex ", "Alex@Example.com",
                BirthDate.of(2003, 5, 7), NOW);
        assertEquals(new HashSet<>(Arrays.asList("uid", "displayName", "email", "dateOfBirth",
                "guidelinesVersion", "guidelinesAcceptedAt", "createdAt", "updatedAt")), profile.keySet());
        assertTrue(ProfileFields.ALLOWED.containsAll(profile.keySet()));
        assertFalse(profile.containsKey("phone"));
        assertEquals("Alex", profile.get("displayName"));
        assertEquals("alex@example.com", profile.get("email"));
        assertEquals("2003-05-07", profile.get("dateOfBirth"));
        assertEquals((long) Guidelines.CURRENT_VERSION, profile.get("guidelinesVersion"));
        assertSame(NOW, profile.get("guidelinesAcceptedAt"));
    }

    @Test
    public void completingAnOlderAccountNeverTouchesTheHouseholdPointer() {
        Map<String, Object> profile = ProfileFields.completion("uid1", BirthDate.of(2003, 5, 7), NOW);
        assertFalse(profile.containsKey("householdId"));
        assertFalse(profile.containsKey("membershipId"));
        assertEquals("2003-05-07", profile.get("dateOfBirth"));
        assertTrue(ProfileFields.ALLOWED.containsAll(profile.keySet()));
    }

    @Test
    public void completionWithoutANewBirthDateOnlyRecordsTheAgreement() {
        Map<String, Object> profile = ProfileFields.completion("uid1", null, NOW);
        assertFalse(profile.containsKey("dateOfBirth"));
        assertSame(NOW, profile.get("guidelinesAcceptedAt"));
    }
}
