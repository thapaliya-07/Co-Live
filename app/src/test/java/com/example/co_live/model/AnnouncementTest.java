package com.example.co_live.model;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AnnouncementTest {
    @Test
    public void validateMessage_needsWords() {
        assertFalse(Announcement.isValidMessage(null));
        assertFalse(Announcement.isValidMessage("   "));
        assertTrue(Announcement.isValidMessage("Maintenance coming Friday"));
    }

    @Test
    public void validateMessage_matchesTheRulesLimit() {
        String max = new String(new char[Announcement.MAX_MESSAGE]).replace('\0', 'a');
        assertTrue(Announcement.isValidMessage(max));
        assertFalse(Announcement.isValidMessage(max + "a"));
    }
}
