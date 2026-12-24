package com.birblabs.crows.core;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.Objects;
import java.util.Properties;
import java.util.Set;
import java.util.stream.Collectors;

public record State(Version current, Version previous, Version staged, Version verified, Set<Version> bad) {
    public State {
        bad = Set.copyOf(bad);
    }

    public static State empty() {
        return new State(null, null, null, null, Set.of());
    }

    public static State load(Path file) {
        var stored = PropertiesFile.read(file);
        return new State(
                version(stored.getProperty("current")),
                version(stored.getProperty("previous")),
                version(stored.getProperty("staged")),
                version(stored.getProperty("verified")),
                Arrays.stream(stored.getProperty("bad", "").split(","))
                        .map(State::version)
                        .filter(Objects::nonNull)
                        .collect(Collectors.toSet()));
    }

    public void save(Path file) {
        var stored = new Properties();
        put(stored, "current", current);
        put(stored, "previous", previous);
        put(stored, "staged", staged);
        put(stored, "verified", verified);
        stored.setProperty("bad", bad.stream().map(Version::toString).collect(Collectors.joining(",")));
        PropertiesFile.write(file, stored);
    }

    public State withCurrent(Version value) {
        return new State(value, previous, staged, verified, bad);
    }

    public State withPrevious(Version value) {
        return new State(current, value, staged, verified, bad);
    }

    public State withStaged(Version value) {
        return new State(current, previous, value, verified, bad);
    }

    public State withVerified(Version value) {
        return new State(current, previous, staged, value, bad);
    }

    public State withBad(Set<Version> value) {
        return new State(current, previous, staged, verified, value);
    }

    public State discardStagedOutside(Channel selected) {
        return staged == null || selected.accepted().contains(staged.channel()) ? this : withStaged(null);
    }

    private static Version version(String text) {
        try {
            return text == null ? null : Version.parse(text);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static void put(Properties stored, String key, Version value) {
        if (value != null) {
            stored.setProperty(key, value.toString());
        }
    }
}
