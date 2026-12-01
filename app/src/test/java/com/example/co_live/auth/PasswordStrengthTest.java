package com.example.co_live.auth;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class PasswordStrengthTest {
    @Test
    public void underEightCharactersIsTooShort() {
        assertEquals(PasswordStrength.TOO_SHORT, PasswordStrength.score(""));
        assertEquals(PasswordStrength.TOO_SHORT, PasswordStrength.score("Ab1!xyz"));
        assertEquals(PasswordStrength.TOO_SHORT, PasswordStrength.score(null));
    }

    @Test
    public void moreVarietyAndLengthScoreHigher() {
        assertEquals(PasswordStrength.WEAK, PasswordStrength.score("password"));
        assertEquals(PasswordStrength.FAIR, PasswordStrength.score("password1"));
        assertEquals(PasswordStrength.GOOD, PasswordStrength.score("Password1"));
        assertEquals(PasswordStrength.STRONG, PasswordStrength.score("calm-Home-42!"));
    }

    @Test
    public void longPassphrasesAreStrongWithoutSymbols() {
        assertEquals(PasswordStrength.GOOD, PasswordStrength.score("quiet river morning"));
        assertEquals(PasswordStrength.STRONG, PasswordStrength.score("quiet river morning 7"));
    }

    @Test
    public void repeatedCharactersStayWeak() {
        assertEquals(PasswordStrength.WEAK, PasswordStrength.score("aaaaaaaaaaaaaaaa"));
        assertEquals(PasswordStrength.WEAK, PasswordStrength.score("12345678"));
    }
}
