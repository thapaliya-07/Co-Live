package com.example.co_live.auth;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class GuidelinesTest {
    @Test
    public void onlyTheCurrentVersionOrNewerCountsAsAccepted() {
        assertFalse(Guidelines.isAccepted(null));
        assertFalse(Guidelines.isAccepted(0L));
        assertTrue(Guidelines.isAccepted((long) Guidelines.CURRENT_VERSION));
        assertTrue(Guidelines.isAccepted(Guidelines.CURRENT_VERSION + 1L));
    }

    @Test
    public void accountsMissingABirthDateOrAgreementAreAskedOnce() {
        assertTrue(Guidelines.profileNeedsCompletion(null, null));
        assertTrue(Guidelines.profileNeedsCompletion("2003-05-07", null));
        assertTrue(Guidelines.profileNeedsCompletion(null, (long) Guidelines.CURRENT_VERSION));
        assertTrue(Guidelines.profileNeedsCompletion("not-a-date", (long) Guidelines.CURRENT_VERSION));
        assertFalse(Guidelines.profileNeedsCompletion("2003-05-07", (long) Guidelines.CURRENT_VERSION));
    }
}
