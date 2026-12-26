package com.birblabs.crows.modpack;

import java.util.List;

public record ProjectVersion(ModRecord.Source source, String id, String projectId, String name, String number, String type, String published,
        String changelog, List<String> loaders, List<String> gameVersions, List<Dependency> dependencies, FileRef file) {
    public record Dependency(String projectId, String versionId, String type) {}
}
