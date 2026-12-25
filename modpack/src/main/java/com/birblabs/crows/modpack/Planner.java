package com.birblabs.crows.modpack;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public final class Planner {
    private record Step(InstallPlan.Action action, ProjectVersion version, Optional<Installed> current) {}

    private final ModrinthClient client;

    public Planner(ModrinthClient client) {
        this.client = client;
    }

    public InstallPlan install(Instance instance, ContentKind kind, String projectId, Optional<String> versionId,
            List<Installed> installed) {
        var version = versionId.map(client::version).or(() -> newest(instance, kind, projectId));
        if (version.isEmpty()) {
            var title = projects(List.of(projectId)).apply(projectId).title();
            return new InstallPlan(List.of(), List.of(), List.of(), List.of(title));
        }
        var current = Optional.ofNullable(byProject(installed).get(projectId));
        var action = current.isPresent() ? InstallPlan.Action.REPLACE : InstallPlan.Action.INSTALL;
        if (current.filter(found -> !found.enabled() && versionOf(found).equals(version.get().id())).isPresent()) {
            action = InstallPlan.Action.ENABLE;
        }
        return resolve(instance, kind, List.of(new Step(action, version.get(), current)), installed);
    }

    /** Adds what the chosen versions require and is not there yet. */
    public InstallPlan complete(Instance instance, ContentKind kind, List<InstallPlan.Item> chosen,
            List<Installed> installed) {
        return resolve(instance, kind,
                chosen.stream().map(item -> new Step(item.action(), item.version(), item.current())).toList(),
                installed);
    }

    public List<InstallPlan.Item> updates(Instance instance, ContentKind kind, List<Installed> installed) {
        var candidates = hashed(installed.stream()
                .filter(item -> !item.directory() && item.record()
                        .filter(record -> record.source() == ModRecord.Source.MODRINTH && !record.locked())
                        .isPresent())
                .toList());
        var current = client.byHashes(List.copyOf(candidates.keySet()));
        var byTypes = candidates.entrySet().stream().collect(Collectors.groupingBy(
                entry -> entry.getValue().record().orElseThrow().releaseType().equals("release")
                        ? List.of("release")
                        : List.of("release", "beta", "alpha"),
                LinkedHashMap::new, Collectors.mapping(Map.Entry::getKey, Collectors.toList())));
        var latest = new LinkedHashMap<String, ProjectVersion>();
        byTypes.forEach((types, hashes) -> latest.putAll(client.latest(hashes,
                ModrinthClient.loaderIds(kind, instance.loader()), instance.minecraft(), types)));
        var newer = candidates.keySet().stream()
                .filter(hash -> latest.containsKey(hash) && current.containsKey(hash)
                        && isNewer(latest.get(hash), current.get(hash)))
                .toList();
        var projects = projects(newer.stream().map(hash -> latest.get(hash).projectId()).toList());
        return newer.stream()
                .map(hash -> new InstallPlan.Item(InstallPlan.Action.REPLACE,
                        projects.apply(latest.get(hash).projectId()), latest.get(hash),
                        Optional.of(candidates.get(hash))))
                .toList();
    }

    /** Recognises files that came without a record. */
    public Map<Path, ModRecord> identify(List<Installed> installed) {
        var unknown = hashed(installed.stream()
                .filter(item -> !item.directory() && item.record().isEmpty())
                .toList());
        var versions = client.byHashes(List.copyOf(unknown.keySet()));
        var projects = projects(versions.values().stream().map(ProjectVersion::projectId).toList());
        var records = new LinkedHashMap<Path, ModRecord>();
        versions.forEach((hash, version) -> {
            var item = unknown.get(hash);
            if (item != null) {
                records.put(item.file(),
                        ModRecord.modrinth(projects.apply(version.projectId()), version, item.filename()));
            }
        });
        return records;
    }

    public static List<String> dependents(List<Installed> installed, String projectId) {
        return installed.stream()
                .filter(item -> item.enabled()
                        && item.record().filter(record -> record.requiredProjects().contains(projectId)).isPresent())
                .map(Installed::title)
                .toList();
    }

    private InstallPlan resolve(Instance instance, ContentKind kind, List<Step> roots, List<Installed> installed) {
        var present = byProject(installed);
        var steps = new LinkedHashMap<String, Step>();
        var optional = new LinkedHashSet<String>();
        var conflicts = new LinkedHashSet<String>();
        var unavailable = new LinkedHashSet<String>();
        var queue = new ArrayDeque<Step>(roots);
        roots.forEach(step -> steps.put(step.version().projectId(), step));
        while (!queue.isEmpty()) {
            for (var dependency : queue.remove().version().dependencies()) {
                var pinned = Optional.ofNullable(dependency.versionId()).map(client::version);
                var id = dependency.projectId() != null
                        ? dependency.projectId()
                        : pinned.map(ProjectVersion::projectId).orElse(null);
                if (id == null) {
                    continue;
                }
                var found = present.get(id);
                switch (dependency.type()) {
                    case "optional" -> {
                        if (found == null) {
                            optional.add(id);
                        }
                    }
                    case "incompatible" -> {
                        if (found != null && found.enabled()) {
                            conflicts.add(found.title());
                        }
                    }
                    case "required" -> {
                        if (steps.containsKey(id) || found != null && found.enabled()) {
                            continue;
                        }
                        var step = found != null
                                ? Optional.of(new Step(InstallPlan.Action.ENABLE, client.version(versionOf(found)),
                                        Optional.of(found)))
                                : pinned.filter(version -> fits(instance, kind, version))
                                        .or(() -> newest(instance, kind, id))
                                        .map(version -> new Step(InstallPlan.Action.INSTALL, version,
                                                Optional.empty()));
                        if (step.isPresent()) {
                            steps.put(id, step.get());
                            queue.add(step.get());
                        } else {
                            unavailable.add(id);
                        }
                    }
                    default -> {
                    }
                }
            }
        }
        optional.removeAll(steps.keySet());
        var projects = projects(Stream.of(steps.keySet(), optional, unavailable)
                .flatMap(Collection::stream)
                .toList());
        var items = steps.entrySet().stream()
                .map(entry -> new InstallPlan.Item(entry.getValue().action(), projects.apply(entry.getKey()),
                        entry.getValue().version(), entry.getValue().current()))
                .toList();
        return new InstallPlan(items,
                optional.stream().map(id -> projects.apply(id).title()).toList(),
                List.copyOf(conflicts),
                unavailable.stream().map(id -> projects.apply(id).title()).toList());
    }

    private Function<String, Project> projects(List<String> ids) {
        var found = client.projects(ids.stream().distinct().toList()).stream()
                .collect(Collectors.toMap(Project::id, Function.identity(), (first, second) -> first));
        return id -> {
            var project = found.get(id);
            if (project == null) {
                throw new ModrinthException("server_error");
            }
            return project;
        };
    }

    private Optional<ProjectVersion> newest(Instance instance, ContentKind kind, String projectId) {
        return client.versions(projectId, ModrinthClient.loaderIds(kind, instance.loader()),
                        Optional.of(instance.minecraft()))
                .stream()
                .min(Comparator.comparing((ProjectVersion version) -> !version.type().equals("release"))
                        .thenComparing(Planner::published, Collections.reverseOrder()));
    }

    private static boolean fits(Instance instance, ContentKind kind, ProjectVersion version) {
        var loaders = ModrinthClient.loaderIds(kind, instance.loader());
        return version.gameVersions().contains(instance.minecraft())
                && (kind != ContentKind.MOD || version.loaders().stream().anyMatch(loaders::contains));
    }

    private static boolean isNewer(ProjectVersion latest, ProjectVersion current) {
        return !latest.id().equals(current.id()) && published(latest).isAfter(published(current));
    }

    private static Instant published(ProjectVersion version) {
        try {
            return Instant.parse(version.published());
        } catch (DateTimeParseException e) {
            throw new ModrinthException("server_error", e);
        }
    }

    private static Map<String, Installed> byProject(List<Installed> installed) {
        return installed.stream()
                .filter(item -> item.record().filter(record -> record.source() == ModRecord.Source.MODRINTH).isPresent())
                .collect(Collectors.toMap(item -> item.record().orElseThrow().projectId(), Function.identity(),
                        (first, second) -> first.enabled() ? first : second));
    }

    private static String versionOf(Installed item) {
        return item.record().orElseThrow().versionId();
    }

    private static Map<String, Installed> hashed(List<Installed> items) {
        var hashes = new LinkedHashMap<String, Installed>();
        for (var item : items) {
            try {
                hashes.put(ModrinthClient.sha512(item.file()), item);
            } catch (IOException e) {
                throw new ModrinthException("disk_error", e);
            }
        }
        return hashes;
    }
}
