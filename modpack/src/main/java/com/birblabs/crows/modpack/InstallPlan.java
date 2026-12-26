package com.birblabs.crows.modpack;

import java.util.List;
import java.util.Optional;

public record InstallPlan(List<Item> items, List<String> optional, List<String> conflicts, List<String> unavailable,
        List<String> duplicates, List<String> elsewhere) {
    public enum Action { INSTALL, REPLACE, ENABLE }

    public record Item(Action action, Project project, ProjectVersion version, Optional<Installed> current) {}
}
