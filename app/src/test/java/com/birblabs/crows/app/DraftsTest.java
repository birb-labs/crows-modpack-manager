package com.birblabs.crows.app;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class DraftsTest {
    @Test
    void keepsWhatWasTypedUntilCleared() {
        var drafts = new Drafts();
        assertEquals("", drafts.get("name"));

        drafts.set("name", "Ana");
        drafts.set("secret", "12345678");

        assertEquals("Ana", drafts.get("name"));
        drafts.clear("secret", "missing");
        assertEquals("", drafts.get("secret"));
        assertEquals("Ana", drafts.get("name"));
    }
}
