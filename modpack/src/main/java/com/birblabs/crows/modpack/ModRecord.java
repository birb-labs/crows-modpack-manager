package com.birblabs.crows.modpack;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.core.Config;
import com.electronwill.nightconfig.toml.TomlParser;
import com.electronwill.nightconfig.toml.TomlWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public final class ModRecord {
    public enum Source { MODRINTH, CURSEFORGE, NONE }

    private static final String LOCK = "x-prismlauncher-lock-update";

    static {
        Config.setInsertionOrderPreserved(true);
    }

    private final CommentedConfig config;

    private ModRecord(CommentedConfig config) {
        this.config = config;
    }

    public static Optional<ModRecord> read(Path file) {
        try {
            var record = new ModRecord(new TomlParser().parse(Files.readString(file)));
            return record.config.get(List.of("filename")) instanceof String name && !name.isEmpty()
                    ? Optional.of(record)
                    : Optional.empty();
        } catch (IOException | RuntimeException e) {
            return Optional.empty();
        }
    }

    public String name() {
        return text("name");
    }

    public String filename() {
        return text("filename");
    }

    public String versionNumber() {
        return text("x-prismlauncher-version-number");
    }

    public String releaseType() {
        return text("x-prismlauncher-release-type");
    }

    public Source source() {
        if (config.contains(List.of("update", "modrinth"))) {
            return Source.MODRINTH;
        }
        return config.contains(List.of("update", "curseforge")) ? Source.CURSEFORGE : Source.NONE;
    }

    public String projectId() {
        return source() == Source.CURSEFORGE
                ? text("update", "curseforge", "project-id")
                : text("update", "modrinth", "mod-id");
    }

    public String versionId() {
        return source() == Source.CURSEFORGE
                ? text("update", "curseforge", "file-id")
                : text("update", "modrinth", "version");
    }

    public boolean locked() {
        return Boolean.TRUE.equals(config.get(List.of(LOCK)));
    }

    public void setLocked(boolean locked) {
        config.set(List.of(LOCK), locked);
    }

    public List<String> requiredProjects() {
        if (!(config.get(List.of("x-prismlauncher-dependencies")) instanceof List<?> dependencies)) {
            return List.of();
        }
        return dependencies.stream()
                .filter(entry -> entry instanceof Config dependency
                        && "REQUIRED".equals(dependency.get(List.of("type"))))
                .map(entry -> Objects.toString(((Config) entry).get(List.of("addonId")), ""))
                .toList();
    }

    public String toToml() {
        return new TomlWriter().writeToString(config);
    }

    private String text(String... path) {
        return Objects.toString(config.get(Arrays.asList(path)), "");
    }
}
