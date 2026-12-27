package com.birblabs.crows.core;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;
import java.util.Properties;

public record Settings(Language language, Theme theme, Channel channel, boolean autoUpdate, boolean notifications,
        Provider provider, Provider photos) {
    public static Settings defaults(Locale locale) {
        return new Settings(Language.fromLocale(locale), Theme.SYSTEM, Channel.STABLE, true, true, Provider.MODRINTH,
                Provider.MODRINTH);
    }

    public static Settings load(Path file, Locale locale) {
        return load(file, defaults(locale));
    }

    public static Settings load(Path file, Locale locale, Version running) {
        var plain = defaults(locale);
        return load(file, new Settings(plain.language, plain.theme, running.channel(), plain.autoUpdate,
                plain.notifications, plain.provider, plain.photos));
    }

    private static Settings load(Path file, Settings fallback) {
        var stored = PropertiesFile.read(file);
        return new Settings(
                Language.fromTag(stored.getProperty("language")).orElse(fallback.language),
                Arrays.stream(Theme.values())
                        .filter(theme -> theme.name().equals(stored.getProperty("theme")))
                        .findFirst().orElse(fallback.theme),
                Channel.fromId(stored.getProperty("channel")).orElse(fallback.channel),
                flag(stored.getProperty("autoUpdate"), fallback.autoUpdate),
                flag(stored.getProperty("notifications"), fallback.notifications),
                provider(stored.getProperty("provider"), fallback.provider),
                provider(stored.getProperty("photos"), fallback.photos));
    }

    private static Provider provider(String name, Provider fallback) {
        return Arrays.stream(Provider.values())
                .filter(provider -> provider.name().equals(name))
                .findFirst().orElse(fallback);
    }

    public void save(Path file) {
        var stored = new Properties();
        stored.setProperty("language", language.tag());
        stored.setProperty("theme", theme.name());
        stored.setProperty("channel", channel.id());
        stored.setProperty("autoUpdate", Boolean.toString(autoUpdate));
        stored.setProperty("notifications", Boolean.toString(notifications));
        stored.setProperty("provider", provider.name());
        stored.setProperty("photos", photos.name());
        PropertiesFile.write(file, stored);
    }

    private static boolean flag(String value, boolean fallback) {
        return "true".equals(value) || (!"false".equals(value) && fallback);
    }
}
