package com.example.co_live.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Random;
import org.junit.Test;

public class InviteCodesTest {
    @Test
    public void generatedCodesAreShortAndUnambiguous() {
        Random random = new Random(42);
        for (int i = 0; i < 500; i++) {
            String code = InviteCodes.generate(random);
            assertEquals(InviteCodes.LENGTH, code.length());
            assertTrue(code, InviteCodes.isValid(code));
            assertFalse(code, code.matches(".*[01ILO].*"));
        }
    }

    @Test
    public void normalizeAcceptsHowPeopleType() {
        assertEquals("K7QM3XPA", InviteCodes.normalize(" k7qm-3xpa "));
        assertEquals("K7QM3XPA", InviteCodes.normalize("K7QM 3XPA"));
        assertEquals("", InviteCodes.normalize(null));
    }

    @Test
    public void validatesShortAndLegacyCodes() {
        assertTrue(InviteCodes.isValid("K7QM3XPA"));
        assertFalse(InviteCodes.isValid("K7QM3XP"));
        assertFalse(InviteCodes.isValid("K7QM3XPO"));
        StringBuilder legacy = new StringBuilder();
        for (int i = 0; i < 64; i++) legacy.append("AB12".charAt(i % 4));
        assertTrue(InviteCodes.isValid(legacy.toString()));
    }

    @Test
    public void formatsWithDash() {
        assertEquals("K7QM-3XPA", InviteCodes.format("K7QM3XPA"));
        assertEquals("ABC", InviteCodes.format("ABC"));
    }
}
