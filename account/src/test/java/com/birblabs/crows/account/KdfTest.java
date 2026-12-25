package com.birblabs.crows.account;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.text.Normalizer;
import org.junit.jupiter.api.Test;

class KdfTest {
    private static final String SALT = "AAECAwQFBgcICQoLDA0ODw";

    @Test
    void matchesTheSharedVectorWhateverTheUnicodeForm() {
        var password = "s\u00e9nha \u00e7orreta";
        var key = "xIO5p8fYuayMzp2F-BWLYQCDWfp0QbSiaVKJ3S3wgN4";
        assertEquals(key, Kdf.derive(password, SALT, 600_000));
        assertEquals(key, Kdf.derive(Normalizer.normalize(password, Normalizer.Form.NFD), SALT, 600_000));
    }

    @Test
    void refusesAWeakOrAbsurdIterationCount() {
        for (var iterations : new int[] {0, 599_999, 2_000_001}) {
            assertThrows(IllegalArgumentException.class, () -> Kdf.derive("12345678", SALT, iterations));
        }
    }

    @Test
    void createsAFreshSalt() {
        assertEquals(22, Kdf.newSalt().length());
        assertNotEquals(Kdf.newSalt(), Kdf.newSalt());
    }
}
