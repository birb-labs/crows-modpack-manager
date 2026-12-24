package com.birblabs.crows.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SettingsTest {
    private static final Locale PORTUGUESE = Locale.forLanguageTag("pt-PT");

    @TempDir
    Path dir;

    private Path write(String content) throws IOException {
        return Files.writeString(dir.resolve("settings.properties"), content);
    }

    @Test
    void defaults_follow_the_system_language() {
        assertEquals(
                new Settings(Language.PT_BR, Theme.SYSTEM, Channel.STABLE, true, true),
                Settings.load(dir.resolve("missing"), PORTUGUESE));
        assertEquals(Language.ES, Language.fromLocale(Locale.forLanguageTag("es-AR")));
        assertEquals(Language.EN_US, Language.fromLocale(Locale.GERMANY));
    }

    @Test
    void invalid_values_fall_back_key_by_key() throws IOException {
        var settings = Settings.load(write("channel=nightly\ntheme=LIGHT\nautoUpdate=maybe\n"), PORTUGUESE);
        assertEquals(new Settings(Language.PT_BR, Theme.LIGHT, Channel.STABLE, true, true), settings);
    }

    @Test
    void unreadable_file_falls_back_entirely() throws IOException {
        var settings = Settings.load(write("theme=LIGHT\n\\u00"), PORTUGUESE);
        assertEquals(Settings.defaults(PORTUGUESE), settings);
    }

    @Test
    void round_trips_through_a_new_directory() {
        var file = dir.resolve("a/b/settings.properties");
        var settings = new Settings(Language.ES, Theme.DARK, Channel.ALPHA, false, false);
        settings.save(file);
        assertEquals(settings, Settings.load(file, PORTUGUESE));
    }
}
