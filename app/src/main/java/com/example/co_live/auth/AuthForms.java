package com.example.co_live.auth;

import java.util.EnumMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Checks the log in and sign-up forms before anything is sent. Kept free of Android so it is unit
 * tested; the limits match firestore.rules (name 60, phone 30) and AgePolicy.
 */
public final class AuthForms {
    public static final int NAME_MAX = 60;
    public static final int PHONE_MAX = 30;

    // Something@something.tld, no spaces. Firebase does the strict check.
    private static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]{2,}$");
    private static final Pattern PHONE = Pattern.compile("^\\+?[0-9 ()\\-.]+$");

    /** In screen order, so the first problem is the one to scroll to. */
    public enum Field { NAME, EMAIL, PHONE, BIRTH_DATE, PASSWORD, CONFIRM_PASSWORD, TERMS }

    public enum Problem {
        REQUIRED, TOO_LONG, INVALID_EMAIL, INVALID_PHONE, INVALID_DATE, TOO_YOUNG, TOO_SHORT, PASSWORDS_DIFFER, MUST_AGREE
    }

    public static final class SignUp {
        public String name;
        public String email;
        public String phone;
        public BirthDate birthDate;
        public String password;
        public String confirmPassword;
        public boolean agreed;
    }

    private AuthForms() {
    }

    public static Map<Field, Problem> check(SignUp form, BirthDate today) {
        Map<Field, Problem> problems = new EnumMap<>(Field.class);
        String name = trim(form.name);
        if (name.isEmpty()) problems.put(Field.NAME, Problem.REQUIRED);
        else if (name.length() > NAME_MAX) problems.put(Field.NAME, Problem.TOO_LONG);

        Problem email = emailProblem(form.email);
        if (email != null) problems.put(Field.EMAIL, email);

        String phone = trim(form.phone);
        if (phone.isEmpty()) problems.put(Field.PHONE, Problem.REQUIRED);
        else if (phone.length() > PHONE_MAX || !PHONE.matcher(phone).matches() || digits(phone) < 7) {
            problems.put(Field.PHONE, Problem.INVALID_PHONE);
        }

        switch (AgePolicy.check(form.birthDate, today)) {
            case MISSING:
                problems.put(Field.BIRTH_DATE, Problem.REQUIRED);
                break;
            case TOO_YOUNG:
                problems.put(Field.BIRTH_DATE, Problem.TOO_YOUNG);
                break;
            case IN_FUTURE:
            case TOO_OLD:
                problems.put(Field.BIRTH_DATE, Problem.INVALID_DATE);
                break;
            default:
                break;
        }

        String password = form.password == null ? "" : form.password;
        if (password.isEmpty()) problems.put(Field.PASSWORD, Problem.REQUIRED);
        else if (password.length() < PasswordStrength.MIN_LENGTH) problems.put(Field.PASSWORD, Problem.TOO_SHORT);

        String confirmation = form.confirmPassword == null ? "" : form.confirmPassword;
        if (confirmation.isEmpty()) problems.put(Field.CONFIRM_PASSWORD, Problem.REQUIRED);
        else if (!confirmation.equals(password)) problems.put(Field.CONFIRM_PASSWORD, Problem.PASSWORDS_DIFFER);

        if (!form.agreed) problems.put(Field.TERMS, Problem.MUST_AGREE);
        return problems;
    }

    public static Map<Field, Problem> checkLogin(String email, String password) {
        Map<Field, Problem> problems = new EnumMap<>(Field.class);
        Problem emailProblem = emailProblem(email);
        if (emailProblem != null) problems.put(Field.EMAIL, emailProblem);
        // Length rules belong to sign-up; Firebase decides whether an existing password is right.
        if (password == null || password.isEmpty()) problems.put(Field.PASSWORD, Problem.REQUIRED);
        return problems;
    }

    /** Null when the email looks usable. Also used by the forgot password sheet. */
    public static Problem emailProblem(String email) {
        String trimmed = trim(email);
        if (trimmed.isEmpty()) return Problem.REQUIRED;
        return EMAIL.matcher(trimmed).matches() ? null : Problem.INVALID_EMAIL;
    }

    private static String trim(String value) {
        return value == null ? "" : value.trim();
    }

    private static int digits(String value) {
        int count = 0;
        for (int i = 0; i < value.length(); i++) if (Character.isDigit(value.charAt(i))) count++;
        return count;
    }
}
