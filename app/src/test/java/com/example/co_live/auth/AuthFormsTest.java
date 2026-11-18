package com.example.co_live.auth;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Map;
import org.junit.Test;

public class AuthFormsTest {
    private static final BirthDate TODAY = BirthDate.of(2026, 11, 17);

    private static AuthForms.SignUp good() {
        AuthForms.SignUp form = new AuthForms.SignUp();
        form.name = "Alex Rivera";
        form.email = "alex@example.com";
        form.phone = "+1 555 010 2030";
        form.birthDate = BirthDate.of(2003, 5, 7);
        form.password = "calm-Home-42";
        form.confirmPassword = "calm-Home-42";
        form.agreed = true;
        return form;
    }

    @Test
    public void aCompleteFormHasNoProblems() {
        assertTrue(AuthForms.check(good(), TODAY).isEmpty());
    }

    @Test
    public void everyMissingFieldIsFlaggedInScreenOrder() {
        Map<AuthForms.Field, AuthForms.Problem> problems = AuthForms.check(new AuthForms.SignUp(), TODAY);
        assertEquals(Arrays.asList(AuthForms.Field.NAME, AuthForms.Field.EMAIL, AuthForms.Field.PHONE,
                AuthForms.Field.BIRTH_DATE, AuthForms.Field.PASSWORD, AuthForms.Field.CONFIRM_PASSWORD,
                AuthForms.Field.TERMS),
                new ArrayList<>(problems.keySet()));
        assertEquals(AuthForms.Problem.REQUIRED, problems.get(AuthForms.Field.NAME));
        assertEquals(AuthForms.Problem.MUST_AGREE, problems.get(AuthForms.Field.TERMS));
    }

    @Test
    public void namesAndPhonesMatchTheDatabaseLimits() {
        AuthForms.SignUp form = good();
        form.name = new String(new char[61]).replace('\0', 'a');
        form.phone = "call me";
        Map<AuthForms.Field, AuthForms.Problem> problems = AuthForms.check(form, TODAY);
        assertEquals(AuthForms.Problem.TOO_LONG, problems.get(AuthForms.Field.NAME));
        assertEquals(AuthForms.Problem.INVALID_PHONE, problems.get(AuthForms.Field.PHONE));
        form.phone = "+1 (555) 010-2030 ext 12345678";
        assertEquals(AuthForms.Problem.INVALID_PHONE, AuthForms.check(form, TODAY).get(AuthForms.Field.PHONE));
    }

    @Test
    public void theConfirmationMustMatchThePassword() {
        AuthForms.SignUp form = good();
        form.confirmPassword = "calm-Home-43";
        assertEquals(AuthForms.Problem.PASSWORDS_DIFFER,
                AuthForms.check(form, TODAY).get(AuthForms.Field.CONFIRM_PASSWORD));
        form.confirmPassword = "";
        assertEquals(AuthForms.Problem.REQUIRED, AuthForms.check(form, TODAY).get(AuthForms.Field.CONFIRM_PASSWORD));
    }

    @Test
    public void underThirteenCannotSignUp() {
        AuthForms.SignUp form = good();
        form.birthDate = BirthDate.of(2014, 1, 1);
        assertEquals(AuthForms.Problem.TOO_YOUNG, AuthForms.check(form, TODAY).get(AuthForms.Field.BIRTH_DATE));
        form.birthDate = BirthDate.of(2030, 1, 1);
        assertEquals(AuthForms.Problem.INVALID_DATE, AuthForms.check(form, TODAY).get(AuthForms.Field.BIRTH_DATE));
    }

    @Test
    public void passwordNeedsEightCharacters() {
        AuthForms.SignUp form = good();
        form.password = "short1";
        assertEquals(AuthForms.Problem.TOO_SHORT, AuthForms.check(form, TODAY).get(AuthForms.Field.PASSWORD));
    }

    @Test
    public void emailIsTrimmedAndChecked() {
        assertNull(AuthForms.emailProblem("  alex@example.com "));
        assertEquals(AuthForms.Problem.REQUIRED, AuthForms.emailProblem("   "));
        assertEquals(AuthForms.Problem.INVALID_EMAIL, AuthForms.emailProblem("alex@example"));
        assertEquals(AuthForms.Problem.INVALID_EMAIL, AuthForms.emailProblem("alex example.com"));
        assertEquals(AuthForms.Problem.INVALID_EMAIL, AuthForms.emailProblem("@example.com"));
    }

    @Test
    public void loginOnlyNeedsAnEmailAndSomePassword() {
        assertTrue(AuthForms.checkLogin("alex@example.com", "x").isEmpty());
        Map<AuthForms.Field, AuthForms.Problem> problems = AuthForms.checkLogin("", "");
        assertEquals(AuthForms.Problem.REQUIRED, problems.get(AuthForms.Field.EMAIL));
        assertEquals(AuthForms.Problem.REQUIRED, problems.get(AuthForms.Field.PASSWORD));
    }
}
