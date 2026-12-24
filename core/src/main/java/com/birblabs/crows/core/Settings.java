package com.birblabs.crows.core;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;
import java.util.Properties;

public record Settings(Language language, Theme theme, Channel channel, boolean autoUpdate, boolean notifications) {
    public static Settings defaults(Locale locale) {
        return new Settings(Language.fromLocale(locale), Theme.SYSTEM, Channel.STABLE, true, true);
    }

    public static Settings load(Path file, Locale locale) {
        var stored = PropertiesFile.read(file);
        var fallback = defaults(locale);
        return new Settings(
                Language.fromTag(stored.getProperty("language")).orElse(fallback.language),
                Arrays.stream(Theme.values())
                        .filter(theme -> theme.name().equals(stored.getProperty("theme")))
                        .findFirst().orElse(fallback.theme),
                Channel.fromId(stored.getProperty("channel")).orElse(fallback.channel),
                flag(stored.getProperty("autoUpdate"), fallback.autoUpdate),
                flag(stored.getProperty("notifications"), fallback.notifications));
    }

    public void save(Path file) {
        var stored = new Properties();
        stored.setProperty("language", language.tag());
        stored.setProperty("theme", theme.name());
        stored.setProperty("channel", channel.id());
        stored.setProperty("autoUpdate", Boolean.toString(autoUpdate));
        stored.setProperty("notifications", Boolean.toString(notifications));
        PropertiesFile.write(file, stored);
    }

    private static boolean flag(String value, boolean fallback) {
        return "true".equals(value) || (!"false".equals(value) && fallback);
    }
}
