package com.birblabs.crows.modpack;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.List;

public record ProjectVersion(ModRecord.Source source, String id, String projectId, String name, String number, String type, String published,
        String changelog, List<String> loaders, List<String> gameVersions, List<Dependency> dependencies, FileRef file) {
    public record Dependency(String projectId, String versionId, String type) {}

    public Instant publishedAt() {
        try {
            return Instant.parse(published);
        } catch (DateTimeParseException e) {
            throw new ModrinthException("server_error", e);
        }
    }

    boolean newerThan(ProjectVersion other) {
        return !id.equals(other.id) && publishedAt().isAfter(other.publishedAt());
    }
}
