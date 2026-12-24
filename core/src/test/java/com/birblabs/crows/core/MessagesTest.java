package com.birblabs.crows.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Properties;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class MessagesTest {
    private static final Pattern FORBIDDEN = Pattern.compile("[\\u2013\\u2014\\u2018\\u2019\\u201C\\u201D\\u2026\\u00A0]");

    private static Properties bundle(String suffix) throws IOException {
        var properties = new Properties();
        try (var stream = Messages.class.getResourceAsStream("messages_" + suffix + ".properties")) {
            properties.load(new InputStreamReader(stream, StandardCharsets.UTF_8));
        }
        return properties;
    }

    @Test
    void all_languages_have_the_same_non_blank_keys() throws IOException {
        var reference = new TreeSet<>(bundle("pt_BR").stringPropertyNames());
        for (var suffix : new String[] {"en_US", "es"}) {
            assertEquals(reference, new TreeSet<>(bundle(suffix).stringPropertyNames()), suffix);
        }
    }

    @Test
    void no_forbidden_characters_or_blank_texts() throws IOException {
        for (var suffix : new String[] {"pt_BR", "en_US", "es"}) {
            var bundle = bundle(suffix);
            for (var key : bundle.stringPropertyNames()) {
                var text = bundle.getProperty(key);
                assertFalse(text.isBlank(), suffix + " " + key);
                assertFalse(FORBIDDEN.matcher(text).find(), suffix + " " + key);
            }
        }
    }
}
