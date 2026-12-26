package com.birblabs.crows.modpack;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public final class Planner {
    private record Step(InstallPlan.Action action, ProjectVersion version, Optional<Installed> current) {}

    private final ModrinthClient client;
    private final Map<String, String> sums = new ConcurrentHashMap<>();

    public Planner(ModrinthClient client) {
        this.client = client;
    }

    public InstallPlan install(Instance instance, ContentKind kind, String projectId, Optional<String> versionId,
            List<Installed> installed) {
        requireLoader(instance, kind);
        var version = versionId.map(client::version).or(() -> newest(instance, kind, projectId));
        if (version.isEmpty()) {
            var title = title(projects(List.of(projectId)), projectId);
            return new InstallPlan(List.of(), List.of(), List.of(), List.of(title), List.of());
        }
        var present = new Present(installed);
        var current = present.find(projectId);
        var action = current.isPresent() ? InstallPlan.Action.REPLACE : InstallPlan.Action.INSTALL;
        if (current.filter(found -> !found.enabled() && present.versionOf(found).equals(version.get().id()))
                .isPresent()) {
            action = InstallPlan.Action.ENABLE;
        }
        return resolve(instance, kind, List.of(new Step(action, version.get(), current)), present);
    }

    /** Adds what the chosen versions require and is not there yet. */
    public InstallPlan complete(Instance instance, ContentKind kind, List<InstallPlan.Item> chosen,
            List<Installed> installed) {
        requireLoader(instance, kind);
        return resolve(instance, kind,
                chosen.stream().map(item -> new Step(item.action(), item.version(), item.current())).toList(),
                new Present(installed));
    }

    public List<InstallPlan.Item> updates(Instance instance, ContentKind kind, List<Installed> installed) {
        requireLoader(instance, kind);
        var candidates = hashed(installed.stream()
                .filter(item -> !item.directory() && item.record()
                        .filter(record -> record.source() == ModRecord.Source.MODRINTH && !record.locked())
                        .isPresent())
                .toList());
        var current = client.byHashes(List.copyOf(candidates.keySet()));
        // What Modrinth says about the installed version decides the channel; records often lack it.
        var byTypes = current.keySet().stream()
                .filter(candidates::containsKey)
                .collect(Collectors.groupingBy(
                        hash -> current.get(hash).type().equals("release")
                                ? List.of("release")
                                : List.of("release", "beta", "alpha"),
                        LinkedHashMap::new, Collectors.toList()));
        var latest = new LinkedHashMap<String, ProjectVersion>();
        byTypes.forEach((types, hashes) -> latest.putAll(client.latest(hashes,
                ModrinthClient.loaderIds(kind, instance.loader()), instance.minecraft(), types)));
        var newer = candidates.keySet().stream()
                .filter(hash -> latest.containsKey(hash) && current.containsKey(hash)
                        && isNewer(latest.get(hash), current.get(hash)))
                .toList();
        var projects = projects(newer.stream().map(hash -> latest.get(hash).projectId()).toList());
        return newer.stream()
                .filter(hash -> projects.containsKey(latest.get(hash).projectId()))
                .map(hash -> new InstallPlan.Item(InstallPlan.Action.REPLACE,
                        projects.get(latest.get(hash).projectId()), latest.get(hash),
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
            var project = projects.get(version.projectId());
            if (item != null && project != null) {
                records.put(item.file(), ModRecord.modrinth(project, version, item.filename()));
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

    private static void requireLoader(Instance instance, ContentKind kind) {
        if (kind == ContentKind.MOD && instance.loader().isEmpty()) {
            throw new ModrinthException("no_loader");
        }
    }

    private InstallPlan resolve(Instance instance, ContentKind kind, List<Step> roots, Present present) {
        var steps = new LinkedHashMap<String, Step>();
        var optional = new LinkedHashSet<String>();
        var conflicts = new LinkedHashSet<String>();
        var unavailable = new LinkedHashSet<String>();
        var queue = new ArrayDeque<Step>(roots);
        roots.forEach(step -> steps.put(step.version().projectId(), step));
        while (!queue.isEmpty()) {
            for (var dependency : queue.remove().version().dependencies()) {
                var required = dependency.type().equals("required");
                var pinned = dependency.versionId() != null && (required || dependency.projectId() == null)
                        ? lookup(dependency.versionId())
                        : Optional.<ProjectVersion>empty();
                var id = dependency.projectId() != null
                        ? dependency.projectId()
                        : pinned.map(ProjectVersion::projectId).orElse(null);
                if (id == null) {
                    if (required && dependency.versionId() != null) {
                        unavailable.add(dependency.versionId());
                    }
                    continue;
                }
                if (required && steps.containsKey(id)) {
                    continue;
                }
                var found = present.find(id).orElse(null);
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
                        if (found != null && found.enabled()) {
                            continue;
                        }
                        var step = found != null
                                ? present.version(found)
                                        .map(version -> new Step(InstallPlan.Action.ENABLE, version,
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
        if (kind == ContentKind.MOD) {
            conflicts.addAll(present.rejecting(steps.values()));
        }
        var projects = projects(Stream.of(steps.keySet(), optional, unavailable)
                .flatMap(Collection::stream)
                .toList());
        steps.keySet().stream().filter(id -> !projects.containsKey(id)).forEach(unavailable::add);
        var items = steps.entrySet().stream()
                .filter(entry -> projects.containsKey(entry.getKey()))
                .map(entry -> new InstallPlan.Item(entry.getValue().action(), projects.get(entry.getKey()),
                        entry.getValue().version(), entry.getValue().current()))
                .toList();
        return new InstallPlan(items,
                optional.stream().filter(projects::containsKey).map(id -> projects.get(id).title()).toList(),
                List.copyOf(conflicts),
                unavailable.stream().map(id -> title(projects, id)).toList(),
                duplicates(items, present.installed));
    }

    // A mod Modrinth does not recognise by its sum may still be one of those being installed.
    private static List<String> duplicates(List<InstallPlan.Item> items, List<Installed> installed) {
        var wanted = items.stream()
                .filter(item -> item.action() == InstallPlan.Action.INSTALL)
                .map(item -> plain(item.project().title()))
                .collect(Collectors.toSet());
        return installed.stream()
                .filter(item -> item.enabled() && item.record()
                        .filter(record -> record.source() == ModRecord.Source.MODRINTH).isEmpty())
                .filter(item -> wanted.contains(plain(item.title())))
                .map(Installed::title)
                .toList();
    }

    private static String plain(String title) {
        return title.toLowerCase(Locale.ROOT).codePoints().filter(Character::isLetterOrDigit)
                .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append).toString();
    }

    private Optional<ProjectVersion> lookup(String versionId) {
        try {
            return Optional.of(client.version(versionId));
        } catch (ModrinthException e) {
            if (!e.code().equals("not_found")) {
                throw e;
            }
            return Optional.empty();
        }
    }

    private Map<String, Project> projects(List<String> ids) {
        return client.projects(ids.stream().distinct().toList()).stream()
                .collect(Collectors.toMap(Project::id, Function.identity(), (first, second) -> first));
    }

    private static String title(Map<String, Project> projects, String id) {
        var project = projects.get(id);
        return project == null ? id : project.title();
    }

    private Optional<ProjectVersion> newest(Instance instance, ContentKind kind, String projectId) {
        List<ProjectVersion> versions;
        try {
            versions = client.versions(projectId, ModrinthClient.loaderIds(kind, instance.loader()),
                    Optional.of(instance.minecraft()));
        } catch (ModrinthException e) {
            if (!e.code().equals("not_found")) {
                throw e;
            }
            return Optional.empty();
        }
        return versions.stream()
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

    // What the instance has, by Modrinth project. Files from elsewhere are recognised by their sum, and only
    // when a project is not found among the Modrinth records.
    private final class Present {
        private final List<Installed> installed;
        private final Map<String, Installed> byRecord;
        private final Map<Path, ProjectVersion> recognised = new HashMap<>();
        private Map<String, Installed> bySum;

        Present(List<Installed> installed) {
            this.installed = installed;
            this.byRecord = byProject(installed);
        }

        Optional<Installed> find(String projectId) {
            var found = byRecord.get(projectId);
            return Optional.ofNullable(found != null ? found : bySum().get(projectId));
        }

        Optional<ProjectVersion> version(Installed item) {
            var known = recognised.get(item.file());
            return known != null ? Optional.of(known) : lookup(versionOf(item));
        }

        String versionOf(Installed item) {
            var known = recognised.get(item.file());
            return known != null ? known.id() : item.record().orElseThrow().versionId();
        }

        // A mod already there may be the one that declares it cannot live with a new one.
        List<String> rejecting(Collection<Step> steps) {
            var projects = steps.stream().map(step -> step.version().projectId()).collect(Collectors.toSet());
            var versions = steps.stream().map(step -> step.version().id()).collect(Collectors.toSet());
            var listed = new HashMap<String, Installed>();
            byRecord.forEach((project, item) -> listed.put(item.record().orElseThrow().versionId(), item));
            var others = new LinkedHashMap<ProjectVersion, Installed>();
            client.versionsById(List.copyOf(listed.keySet()))
                    .forEach(version -> others.put(version, listed.get(version.id())));
            bySum().values().forEach(item -> others.put(recognised.get(item.file()), item));
            return others.entrySet().stream()
                    .filter(entry -> entry.getValue() != null && entry.getValue().enabled()
                            && !projects.contains(entry.getKey().projectId()))
                    .filter(entry -> entry.getKey().dependencies().stream()
                            .anyMatch(dependency -> dependency.type().equals("incompatible")
                                    && (projects.contains(dependency.projectId())
                                            || versions.contains(dependency.versionId()))))
                    .map(entry -> entry.getValue().title())
                    .sorted()
                    .toList();
        }

        private Map<String, Installed> bySum() {
            if (bySum == null) {
                var hashes = hashed(installed.stream()
                        .filter(item -> !item.directory() && item.record()
                                .filter(record -> record.source() == ModRecord.Source.MODRINTH).isEmpty())
                        .toList());
                bySum = new HashMap<>();
                client.byHashes(List.copyOf(hashes.keySet())).forEach((hash, version) -> {
                    var item = hashes.get(hash);
                    if (item != null) {
                        bySum.merge(version.projectId(), item, (first, second) -> first.enabled() ? first : second);
                        recognised.put(item.file(), version);
                    }
                });
            }
            return bySum;
        }
    }

    private Map<String, Installed> hashed(List<Installed> items) {
        var hashes = new LinkedHashMap<String, Installed>();
        for (var item : items) {
            try {
                hashes.put(sum(item.file()), item);
            } catch (IOException e) {
                throw new ModrinthException("disk_error", e);
            }
        }
        return hashes;
    }

    // Hundreds of jars are read once per run unless they change.
    private String sum(Path file) throws IOException {
        var key = file + "|" + Files.size(file) + "|" + Files.getLastModifiedTime(file).toMillis();
        var known = sums.get(key);
        if (known == null) {
            known = ModrinthClient.sha512(file);
            sums.put(key, known);
        }
        return known;
    }
}
