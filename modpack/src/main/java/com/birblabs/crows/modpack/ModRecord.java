package com.birblabs.crows.modpack;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.core.Config;
import com.electronwill.nightconfig.toml.TomlFormat;
import com.electronwill.nightconfig.toml.TomlParser;
import com.electronwill.nightconfig.toml.TomlWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

public final class ModRecord {
    public enum Source { MODRINTH, CURSEFORGE, NONE }

    private static final String LOCK = "x-prismlauncher-lock-update";

    static {
        Config.setInsertionOrderPreserved(true);
    }

    private final CommentedConfig config;
    private final String slug;

    private ModRecord(CommentedConfig config, String slug) {
        this.config = config;
        this.slug = slug;
    }

    public static ModRecord modrinth(Project project, ProjectVersion version, String filename) {
        var config = TomlFormat.newConfig();
        config.set(List.of("filename"), filename);
        config.set(List.of("name"), project.title());
        config.set(List.of("side"), project.side());
        config.set(List.of("x-prismlauncher-loaders"), version.loaders().stream()
                .filter(id -> Arrays.stream(Loader.values()).anyMatch(loader -> loader.id().equals(id)))
                .toList());
        config.set(List.of("x-prismlauncher-mc-versions"), version.gameVersions());
        config.set(List.of("x-prismlauncher-release-type"), version.type());
        config.set(List.of("x-prismlauncher-version-number"), version.number());
        config.set(List.of("x-prismlauncher-dependencies"), version.dependencies().stream()
                .filter(dependency -> dependency.projectId() != null)
                .map(dependency -> {
                    var entry = TomlFormat.newConfig();
                    entry.set(List.of("addonId"), dependency.projectId());
                    entry.set(List.of("type"), dependency.type().toUpperCase(Locale.ROOT));
                    return entry;
                })
                .toList());
        config.set(List.of(LOCK), false);
        config.set(List.of("download", "mode"), "url");
        config.set(List.of("download", "url"), version.file().url());
        config.set(List.of("download", "hash-format"), "sha512");
        config.set(List.of("download", "hash"), version.file().sha512());
        config.set(List.of("update", "modrinth", "mod-id"), version.projectId());
        config.set(List.of("update", "modrinth", "version"), version.id());
        return new ModRecord(config, project.slug());
    }

    /** Name of the record file, without its extension. */
    public String slug() {
        return slug;
    }

    public static Optional<ModRecord> read(Path file) {
        try {
            var record = new ModRecord(new TomlParser().parse(Files.readString(file)),
                    file.getFileName().toString().replaceFirst("\\.pw\\.toml$", ""));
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
