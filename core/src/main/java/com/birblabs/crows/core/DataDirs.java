package com.birblabs.crows.core;

import java.nio.file.Path;
import java.util.Map;

public record DataDirs(Path root) {
    private static final String NAME = "crows-modpack-manager";

    public static DataDirs resolve(Map<String, String> env, Os os, Path userHome) {
        var override = env.getOrDefault("CROWS_HOME", "");
        if (!override.isBlank()) {
            return new DataDirs(Path.of(override));
        }
        var variable = env.getOrDefault(os == Os.WINDOWS ? "APPDATA" : "XDG_DATA_HOME", "");
        var base = variable.isBlank()
                ? userHome.resolve(os == Os.WINDOWS ? "AppData/Roaming" : ".local/share")
                : Path.of(variable);
        return new DataDirs(base.resolve(NAME));
    }

    public static DataDirs current() {
        return resolve(System.getenv(), Os.current(), Path.of(System.getProperty("user.home")));
    }

    public Path settings() {
        return root.resolve("settings.properties");
    }

    public Path state() {
        return root.resolve("state.properties");
    }

    public Path versions() {
        return root.resolve("versions");
    }

    public Path version(Version version) {
        return versions().resolve(version.toString());
    }

    public Path logs() {
        return root.resolve("logs");
    }

    public Path lock() {
        return root.resolve("lock");
    }
}
