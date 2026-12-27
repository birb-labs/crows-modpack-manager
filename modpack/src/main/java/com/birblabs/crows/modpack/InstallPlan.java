package com.birblabs.crows.modpack;

import java.util.List;
import java.util.Optional;

/** Unrecognised are files no site knows; unchecked, mods whose site did not answer. */
public record InstallPlan(List<Item> items, List<String> optional, List<String> conflicts, List<String> unavailable,
        List<String> duplicates, List<String> elsewhere, List<String> unrecognised, List<String> unchecked) {
    public enum Action { INSTALL, REPLACE, ENABLE }

    /** The kind is the folder a new file goes to, or none to leave it to the change. */
    public record Item(Action action, Project project, ProjectVersion version, Optional<Installed> current,
            ContentKind kind) {
        public Item(Action action, Project project, ProjectVersion version, Optional<Installed> current) {
            this(action, project, version, current, null);
        }
    }

    public InstallPlan(List<Item> items, List<String> optional, List<String> conflicts, List<String> unavailable,
            List<String> duplicates, List<String> elsewhere) {
        this(items, optional, conflicts, unavailable, duplicates, elsewhere, List.of(), List.of());
    }
}
