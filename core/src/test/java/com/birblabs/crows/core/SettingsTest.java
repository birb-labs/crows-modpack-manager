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
                new Settings(Language.PT_BR, Theme.SYSTEM, Channel.STABLE, true, true, Provider.MODRINTH, Provider.MODRINTH),
                Settings.load(dir.resolve("missing"), PORTUGUESE));
        assertEquals(Language.ES, Language.fromLocale(Locale.forLanguageTag("es-AR")));
        assertEquals(Language.EN_US, Language.fromLocale(Locale.GERMANY));
    }

    @Test
    void invalid_values_fall_back_key_by_key() throws IOException {
        var settings = Settings.load(write("channel=nightly\ntheme=LIGHT\nautoUpdate=maybe\n"), PORTUGUESE);
        assertEquals(new Settings(Language.PT_BR, Theme.LIGHT, Channel.STABLE, true, true, Provider.MODRINTH, Provider.MODRINTH), settings);
    }

    @Test
    void unreadable_file_falls_back_entirely() throws IOException {
        var settings = Settings.load(write("theme=LIGHT\n\\u00"), PORTUGUESE);
        assertEquals(Settings.defaults(PORTUGUESE), settings);
    }

    @Test
    void round_trips_through_a_new_directory() {
        var file = dir.resolve("a/b/settings.properties");
        var settings = new Settings(Language.ES, Theme.DARK, Channel.ALPHA, false, false, Provider.CURSEFORGE, Provider.CURSEFORGE);
        settings.save(file);
        assertEquals(settings, Settings.load(file, PORTUGUESE));
    }

    @Test
    void followsTheChannelOfTheInstalledVersionUntilOneIsChosen() throws IOException {
        var alpha = Version.parse("0.2.0-alpha.1");
        var missing = dir.resolve("missing");

        assertEquals(Channel.ALPHA, Settings.load(missing, PORTUGUESE, alpha).channel());
        assertEquals(Channel.BETA, Settings.load(missing, PORTUGUESE, Version.parse("1.0.0-beta.2")).channel());
        assertEquals(Channel.STABLE, Settings.load(missing, PORTUGUESE, Version.parse("1.0.0")).channel());
        assertEquals(Channel.ALPHA, Settings.load(write("theme=DARK"), PORTUGUESE, alpha).channel());
        assertEquals(Channel.STABLE, Settings.load(write("channel=stable"), PORTUGUESE, alpha).channel());
    }

    @Test
    void remembersTheDownloadPriority() throws IOException {
        assertEquals(Provider.CURSEFORGE, Settings.load(write("provider=CURSEFORGE"), PORTUGUESE).provider());
        assertEquals(Provider.MODRINTH, Settings.load(write("provider=elsewhere"), PORTUGUESE).provider());
        assertEquals(Provider.MODRINTH,
                Settings.load(write("theme=DARK"), PORTUGUESE, Version.parse("0.3.0-alpha.3")).provider());
    }
}
