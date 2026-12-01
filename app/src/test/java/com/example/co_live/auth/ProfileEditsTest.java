package com.example.co_live.auth;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Map;
import org.junit.Test;

/** Test cases PRO-02 TC2/TC3 (edit name) and TC4 (change email). */
public class ProfileEditsTest {
    private static final Object NOW = new Object();

    // ---------- Edit profile: name ----------

    @Test
    public void aNormalNameIsFine() {
        assertNull(ProfileEdits.nameProblem("Alex Rivera"));
    }

    @Test
    public void aBlankNameIsRequired() {
        assertEquals(AuthForms.Problem.REQUIRED, ProfileEdits.nameProblem("   "));
        assertEquals(AuthForms.Problem.REQUIRED, ProfileEdits.nameProblem(null));
    }

    @Test
    public void aNameOver60CharactersIsTooLong() {
        assertNull(ProfileEdits.nameProblem(repeat('a', AuthForms.NAME_MAX)));
        assertEquals(AuthForms.Problem.TOO_LONG, ProfileEdits.nameProblem(repeat('a', AuthForms.NAME_MAX + 1)));
    }

    @Test
    public void spacesAroundTheNameDoNotCountTowardsTheLimit() {
        assertNull(ProfileEdits.nameProblem("  " + repeat('a', AuthForms.NAME_MAX) + "  "));
    }

    @Test
    public void savingANameOnlyTouchesTheNameAndTheUpdateTime() {
        Map<String, Object> change = ProfileEdits.nameChange("  Sam Lee ", NOW);
        assertEquals(new HashSet<>(Arrays.asList("displayName", "updatedAt")), change.keySet());
        assertEquals("Sam Lee", change.get("displayName"));
        assertSame(NOW, change.get("updatedAt"));
        assertTrue(ProfileFields.ALLOWED.containsAll(change.keySet()));
    }

    @Test
    public void savingANameNeverTouchesTheHouseholdPointerOrBirthDate() {
        Map<String, Object> change = ProfileEdits.nameChange("Sam", NOW);
        assertFalse(change.containsKey("householdId"));
        assertFalse(change.containsKey("membershipId"));
        assertFalse(change.containsKey("dateOfBirth"));
        assertFalse(change.containsKey("email"));
    }

    // ---------- Change email ----------

    @Test
    public void aNewEmailWithThePasswordHasNoProblems() {
        assertTrue(ProfileEdits.checkEmailChange("old@example.com", "new@example.com", "secret").isEmpty());
    }

    @Test
    public void theNewEmailMustLookValid() {
        Map<AuthForms.Field, AuthForms.Problem> problems =
                ProfileEdits.checkEmailChange("old@example.com", "not-an-email", "secret");
        assertEquals(AuthForms.Problem.INVALID_EMAIL, problems.get(AuthForms.Field.EMAIL));
    }

    @Test
    public void theSameEmailIsRejectedIgnoringCaseAndSpaces() {
        Map<AuthForms.Field, AuthForms.Problem> problems =
                ProfileEdits.checkEmailChange("old@example.com", "  OLD@Example.com ", "secret");
        assertEquals(AuthForms.Problem.SAME_EMAIL, problems.get(AuthForms.Field.EMAIL));
    }

    @Test
    public void theCurrentPasswordIsRequired() {
        Map<AuthForms.Field, AuthForms.Problem> problems =
                ProfileEdits.checkEmailChange("old@example.com", "new@example.com", "");
        assertEquals(AuthForms.Problem.REQUIRED, problems.get(AuthForms.Field.PASSWORD));
        assertFalse(problems.containsKey(AuthForms.Field.EMAIL));
    }

    @Test
    public void anEmptyFormFlagsBothFields() {
        Map<AuthForms.Field, AuthForms.Problem> problems = ProfileEdits.checkEmailChange("old@example.com", null, null);
        assertEquals(AuthForms.Problem.REQUIRED, problems.get(AuthForms.Field.EMAIL));
        assertEquals(AuthForms.Problem.REQUIRED, problems.get(AuthForms.Field.PASSWORD));
    }

    private static String repeat(char c, int times) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < times; i++) out.append(c);
        return out.toString();
    }
}
