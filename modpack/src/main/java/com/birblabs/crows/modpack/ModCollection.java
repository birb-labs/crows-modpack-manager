package com.birblabs.crows.modpack;

import java.util.List;
import java.util.Objects;

/** Mods kept together outside any instance, to be installed with whatever version fits. */
public record ModCollection(String id, String name, String description, List<Entry> entries) {
    public record Entry(ContentKind kind, ModRecord.Source source, String projectId, String name) {
        public ProjectRef ref() {
            return new ProjectRef(source, projectId);
        }

        boolean same(Entry other) {
            return kind == other.kind && source == other.source && projectId.equals(other.projectId);
        }
    }

    public ModCollection {
        description = description == null ? "" : description;
        entries = entries == null ? List.of() : entries.stream()
                .filter(Objects::nonNull)
                .filter(entry -> entry.kind() != null && entry.source() != null && entry.projectId() != null
                        && entry.name() != null)
                .toList();
    }
}
