package com.birblabs.crows.app.view;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.Base64;
import org.junit.jupiter.api.Test;

class IconsTest {
    private static final String WEBP = "UklGRhoAAABXRUJQVlA4TA0AAAAvAAAAEAcQERGIiP4HAA==";
    private static final String PNG =
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR4nGP4z8DwHwAFAAH/iZk9HQAAAABJRU5ErkJggg==";

    @Test
    void decodesWebpAndPng() {
        for (var encoded : new String[] {WEBP, PNG}) {
            var image = Icons.decode(Base64.getDecoder().decode(encoded));

            assertEquals(1, (int) image.getWidth(), encoded);
            assertEquals(1, (int) image.getHeight(), encoded);
        }
    }

    @Test
    void garbageGivesNoImage() {
        assertNull(Icons.decode("not an image".getBytes()));
        assertNull(Icons.decode("RIFF0000WEBPjunk".getBytes()));
    }
}
