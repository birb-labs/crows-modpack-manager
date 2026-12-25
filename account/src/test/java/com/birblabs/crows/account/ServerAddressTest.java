package com.birblabs.crows.account;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.net.URI;
import org.junit.jupiter.api.Test;

class ServerAddressTest {
    @Test
    void normalizesWhatTheUserTypes() {
        assertEquals(ServerAddress.DEFAULT, ServerAddress.parse("crows.birblabs.com/"));
        assertEquals(ServerAddress.DEFAULT, ServerAddress.parse("  HTTPS://Crows.BirbLabs.com "));
        assertEquals(URI.create("http://localhost:8787"), ServerAddress.parse("http://localhost:8787/"));
        assertEquals(URI.create("http://127.0.0.1:8787"), ServerAddress.parse("http://127.0.0.1:8787"));
    }

    @Test
    void refusesAnythingElse() {
        for (var text : new String[] {
            "http://example.com", "ftp://x", "", "   ", "https://", "https://a.com/path", "https://user@a.com",
            "https://a.com?x=1", "https://a.com#x", "not a url", "file:///etc/passwd"
        }) {
            assertThrows(IllegalArgumentException.class, () -> ServerAddress.parse(text), text);
        }
    }
}
