package com.birblabs.crows.modpack;

import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public final class Planner {
    public record Failure(ModRecord.Source site, String code) {}

    public record Updates(List<InstallPlan.Item> items, Optional<Failure> failure) {}

    /** Records for files that had none, and where each file is found on the other site. */
    /** Complete when every site answered, so a file left unnamed is one no site has. */
    public record Identified(Map<Path, ModRecord> records, Map<Path, ProjectRef> twins, boolean complete) {}

    private record Step(InstallPlan.Action action, ProjectVersion version, Optional<Installed> current,
            ContentKind kind) {
        ProjectRef ref() {
            return new ProjectRef(version.source(), version.projectId());
        }
    }

    private final Map<ModRecord.Source, Catalog> catalogs = new LinkedHashMap<>();
    private final Supplier<ModRecord.Source> preferred;

    public Planner(Catalog modrinth, Catalog curseforge, Supplier<ModRecord.Source> preferred) {
        catalogs.put(modrinth.source(), modrinth);
        catalogs.put(curseforge.source(), curseforge);
        this.preferred = preferred;
    }

    Catalog catalog(ModRecord.Source source) {
        return catalogs.get(source);
    }

    public InstallPlan install(Instance instance, ContentKind kind, ProjectRef project, Optional<String> versionId,
            List<Installed> installed, Optional<ProjectRef> twin) {
        return install(instance, kind, project, versionId, installed, twin, List.of());
    }

    /** The newest version is taken for the first of the wanted loaders that has one, or else the instance's. */
    public InstallPlan install(Instance instance, ContentKind kind, ProjectRef project, Optional<String> versionId,
            List<Installed> installed, Optional<ProjectRef> twin, List<Loader> wanted) {
        requireLoader(instance, kind);
        var catalog = catalogs.get(project.source());
        var projects = new Projects();
        var loaders = kind != ContentKind.MOD || wanted.isEmpty() ? instance.loader().stream().toList() : wanted;
        var version = versionId.map(id -> catalog.version(project.id(), id))
                .or(() -> newest(instance, kind, project, loaders));
        if (version.isEmpty()) {
            var title = projects.title(project);
            return new InstallPlan(List.of(), List.of(), List.of(), List.of(title), List.of(), List.of());
        }
        var present = new Present(installed);
        var current = present.find(project).or(() -> twin.flatMap(present::find));
        if (current.isEmpty() && present.recordsElsewhere(project.source())) {
            current = projects.get(project).flatMap(found -> present.alike(found, kind, true));
        }
        var chosen = version.get();
        var action = current.isPresent() ? InstallPlan.Action.REPLACE : InstallPlan.Action.INSTALL;
        if (current.filter(found -> !found.enabled() && present.isAt(found, chosen)).isPresent()) {
            action = InstallPlan.Action.ENABLE;
        }
        return resolve(instance, kind, List.of(new Step(action, chosen, current, kind)), present, projects);
    }

    /** The wanted projects that are not there yet, newest compatible first, and what they require. */
    public InstallPlan collection(Instance instance, ContentKind kind, Map<ProjectRef, String> wanted,
            List<Installed> installed, Collection<ProjectRef> twins) {
        return collection(instance, kind, wanted, installed, twins, List.of());
    }

    /** Versions are taken for the first of the loaders that has one, or else for the instance's. */
    public InstallPlan collection(Instance instance, ContentKind kind, Map<ProjectRef, String> wanted,
            List<Installed> installed, Collection<ProjectRef> twins, List<Loader> preference) {
        requireLoader(instance, kind);
        var loaders = kind != ContentKind.MOD || preference.isEmpty()
                ? instance.loader().stream().toList()
                : preference;
        var present = new Present(installed);
        var projects = new Projects();
        projects.load(wanted.keySet());
        var steps = new LinkedHashMap<ProjectRef, Step>();
        var missing = new ArrayList<String>();
        wanted.forEach((ref, name) -> {
            if (twins.contains(ref) || present.find(ref).isPresent()) {
                return;
            }
            var project = projects.get(ref);
            if (project.isPresent() && present.recordsElsewhere(ref.source())
                    && present.alike(project.get(), kind, true).isPresent()) {
                return;
            }
            // The same mod kept from both sites is installed once.
            if (project.isPresent() && planned(ref, steps.keySet(), projects)) {
                return;
            }
            var version = project.flatMap(found -> newest(instance, kind, ref, loaders));
            if (version.isPresent()) {
                steps.put(ref, new Step(InstallPlan.Action.INSTALL, version.get(), Optional.empty(), kind));
            } else {
                missing.add(name);
            }
        });
        var plan = resolve(instance, kind, List.copyOf(steps.values()), present, projects);
        missing.addAll(plan.unavailable());
        return new InstallPlan(plan.items(), plan.optional(), plan.conflicts(), List.copyOf(missing),
                plan.duplicates(), plan.elsewhere());
    }

    /** Adds what the chosen versions require and is not there yet. */
    public InstallPlan complete(Instance instance, ContentKind kind, List<InstallPlan.Item> chosen,
            List<Installed> installed) {
        requireLoader(instance, kind);
        return resolve(instance, kind,
                chosen.stream()
                        .map(item -> new Step(item.action(), item.version(), item.current(),
                                item.kind() == null ? kind : item.kind()))
                        .toList(),
                new Present(installed), new Projects());
    }

    /** Each mod is asked about on the site of its record. */
    public Updates updates(Instance instance, ContentKind kind, List<Installed> installed) {
        requireLoader(instance, kind);
        var unlocked = installed.stream()
                .filter(item -> item.record().filter(record -> !record.locked()).isPresent())
                .toList();
        var items = new HashMap<Path, InstallPlan.Item>();
        var failures = new ArrayList<ModrinthException>();
        var failed = new ArrayList<Failure>();
        var asked = 0;
        for (var catalog : catalogs.values()) {
            if (unlocked.stream().noneMatch(item -> item.record().orElseThrow().source() == catalog.source())) {
                continue;
            }
            asked++;
            try {
                var newer = catalog.newer(unlocked, kind, instance.loader(), instance.minecraft());
                var projects = byId(catalog, newer.values().stream().map(ProjectVersion::projectId).toList());
                unlocked.forEach(item -> {
                    var version = newer.get(item.file());
                    if (version != null && projects.containsKey(version.projectId())) {
                        items.put(item.file(), new InstallPlan.Item(InstallPlan.Action.REPLACE,
                                projects.get(version.projectId()), version, Optional.of(item)));
                    }
                });
            } catch (ModrinthException e) {
                failures.add(e);
                failed.add(new Failure(catalog.source(), e.code()));
            }
        }
        if (asked > 0 && failures.size() == asked) {
            throw failures.getFirst();
        }
        return new Updates(
                obtainable(unlocked.stream().map(item -> items.get(item.file())).filter(Objects::nonNull).toList()),
                failed.stream().findFirst());
    }

    /** Recognises files that came without a record, and finds recorded ones on the other site. */
    public Identified identify(List<Installed> installed) {
        var unknown = installed.stream()
                .filter(item -> !item.directory() && item.record().isEmpty())
                .toList();
        var known = new LinkedHashMap<ModRecord.Source, Map<Path, ModRecord>>();
        var twins = new LinkedHashMap<Path, ProjectRef>();
        var failures = new ArrayList<ModrinthException>();
        var asked = new LinkedHashMap<ModRecord.Source, CompletableFuture<Recognised>>();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            catalogs.forEach((source, catalog) -> asked.put(source,
                    CompletableFuture.supplyAsync(() -> recognise(catalog, installed, unknown), executor)));
        }
        asked.forEach((source, answer) -> {
            var found = answer.join();
            found.failure().ifPresentOrElse(failures::add, () -> {
                known.put(source, found.records());
                twins.putAll(found.twins());
            });
        });
        // With nothing named and a site that did not answer, the caller is told why.
        if (!unknown.isEmpty() && !failures.isEmpty() && known.values().stream().allMatch(Map::isEmpty)) {
            throw failures.getFirst();
        }
        var records = new LinkedHashMap<Path, ModRecord>();
        Stream.concat(Stream.of(preferred.get()), catalogs.keySet().stream())
                .distinct()
                .forEach(source -> known.getOrDefault(source, Map.of()).forEach((file, record) -> {
                    if (records.putIfAbsent(file, record) != null) {
                        twins.put(file, record.ref());
                    }
                }));
        return new Identified(records, twins, failures.isEmpty());
    }

    private record Recognised(Map<Path, ModRecord> records, Map<Path, ProjectRef> twins,
            Optional<ModrinthException> failure) {}

    private static Recognised recognise(Catalog catalog, List<Installed> installed, List<Installed> unknown) {
        var records = new LinkedHashMap<Path, ModRecord>();
        var twins = new LinkedHashMap<Path, ProjectRef>();
        var files = installed.stream()
                .filter(item -> !item.directory() && item.record()
                        .filter(record -> record.source() == catalog.source()).isEmpty())
                .map(Installed::file)
                .toList();
        if (files.isEmpty()) {
            return new Recognised(records, twins, Optional.empty());
        }
        try {
            var versions = catalog.recognise(files);
            var unrecorded = unknown.stream().filter(item -> versions.containsKey(item.file())).toList();
            var projects = byId(catalog, unrecorded.stream()
                    .map(item -> versions.get(item.file()).projectId())
                    .toList());
            unrecorded.forEach(item -> {
                var version = versions.get(item.file());
                var project = projects.get(version.projectId());
                if (project != null) {
                    records.put(item.file(), ModRecord.of(project, version, item.filename()));
                }
            });
            installed.stream()
                    .filter(item -> item.record().isPresent() && versions.containsKey(item.file()))
                    .forEach(item -> twins.put(item.file(),
                            new ProjectRef(catalog.source(), versions.get(item.file()).projectId())));
            return new Recognised(records, twins, Optional.empty());
        } catch (ModrinthException e) {
            return new Recognised(Map.of(), Map.of(), Optional.of(e));
        }
    }

    /** Which enabled mods would miss the target, also known as its twin on the other site. */
    public static List<String> dependents(List<Installed> installed, Installed target, Optional<ProjectRef> twin) {
        var refs = Stream.concat(target.record().map(ModRecord::ref).stream(), twin.stream()).toList();
        return installed.stream()
                .filter(item -> item.enabled() && !item.file().equals(target.file())
                        && item.record().filter(record -> refs.stream().anyMatch(ref -> ref.source() == record.source()
                                && record.requiredProjects().contains(ref.id()))).isPresent())
                .map(Installed::title)
                .toList();
    }

    private static void requireLoader(Instance instance, ContentKind kind) {
        if (kind == ContentKind.MOD && instance.loader().isEmpty()) {
            throw new ModrinthException("no_loader");
        }
    }

    private InstallPlan resolve(Instance instance, ContentKind kind, List<Step> roots, Present present,
            Projects projects) {
        var steps = new LinkedHashMap<ProjectRef, Step>();
        var optional = new LinkedHashSet<ProjectRef>();
        var conflicts = new LinkedHashSet<String>();
        var unavailable = new LinkedHashSet<ProjectRef>();
        var elsewhere = new LinkedHashSet<String>();
        var queue = new ArrayDeque<Step>(roots);
        roots.forEach(step -> steps.put(step.ref(), step));
        while (!queue.isEmpty()) {
            var next = queue.remove();
            var parent = next.version();
            var source = parent.source();
            var loaders = needed(instance, next.kind(), parent);
            projects.load(parent.dependencies().stream()
                    .filter(dependency -> dependency.projectId() != null)
                    .map(dependency -> new ProjectRef(source, dependency.projectId()))
                    .toList());
            for (var dependency : parent.dependencies()) {
                var required = dependency.type().equals("required");
                var pinned = dependency.versionId() != null && (required || dependency.projectId() == null)
                        ? lookup(source, dependency.projectId(), dependency.versionId())
                        : Optional.<ProjectVersion>empty();
                var id = dependency.projectId() != null
                        ? dependency.projectId()
                        : pinned.map(ProjectVersion::projectId).orElse(null);
                if (id == null) {
                    if (required && dependency.versionId() != null) {
                        unavailable.add(new ProjectRef(source, dependency.versionId()));
                    }
                    continue;
                }
                var ref = new ProjectRef(source, id);
                if (required && steps.containsKey(ref)) {
                    continue;
                }
                var found = present.find(ref).orElse(null);
                if (found == null && present.recordsElsewhere(source)) {
                    found = projects.get(ref)
                            .flatMap(project -> present.alike(project, project.kind(), false))
                            .orElse(null);
                }
                if (required && found != null && recordedElsewhere(found, source)) {
                    elsewhere.add(found.title());
                }
                switch (dependency.type()) {
                    case "optional" -> {
                        if (found == null) {
                            optional.add(ref);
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
                        if (found == null && planned(ref, steps.keySet(), projects)) {
                            continue;
                        }
                        var installed = found;
                        var content = projects.kind(ref, next.kind());
                        var step = installed != null
                                ? present.version(installed, source)
                                        .map(version -> new Step(InstallPlan.Action.ENABLE, version,
                                                Optional.of(installed), content))
                                : missing(instance, content, ref, pinned, loaders);
                        if (step.isPresent()) {
                            steps.put(step.get().ref(), step.get());
                            queue.add(step.get());
                        } else {
                            unavailable.add(ref);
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
        projects.load(Stream.of(steps.keySet(), optional, unavailable).flatMap(Collection::stream).toList());
        steps.keySet().stream().filter(ref -> !projects.has(ref)).forEach(unavailable::add);
        var items = steps.entrySet().stream()
                .filter(entry -> projects.has(entry.getKey()))
                .map(entry -> new InstallPlan.Item(entry.getValue().action(), projects.get(entry.getKey()).orElseThrow(),
                        entry.getValue().version(), entry.getValue().current(), entry.getValue().kind()))
                .toList();
        return new InstallPlan(obtainable(items),
                optional.stream().filter(projects::has).map(projects::title).toList(),
                List.copyOf(conflicts),
                unavailable.stream().map(projects::title).toList(),
                duplicates(items, present.installed),
                List.copyOf(elsewhere));
    }

    // What only CurseForge's site gives may be the very same file on Modrinth.
    private List<InstallPlan.Item> obtainable(List<InstallPlan.Item> items) {
        var sums = items.stream().filter(Planner::blocked).map(item -> item.version().file().hash()).distinct().toList();
        if (sums.isEmpty() || !(catalogs.get(ModRecord.Source.MODRINTH) instanceof ModrinthClient modrinth)) {
            return items;
        }
        Map<String, String> urls;
        try {
            urls = modrinth.urlsBySha1(sums);
        } catch (ModrinthException e) {
            return items;
        }
        return items.stream()
                .map(item -> blocked(item) && urls.containsKey(item.version().file().hash())
                        ? from(item, urls.get(item.version().file().hash()))
                        : item)
                .toList();
    }

    private static boolean blocked(InstallPlan.Item item) {
        var file = item.version().file();
        return item.action() != InstallPlan.Action.ENABLE && file.url().isEmpty() && file.hashFormat().equals("sha1")
                && !file.hash().isEmpty();
    }

    private static InstallPlan.Item from(InstallPlan.Item item, String url) {
        var version = item.version();
        var file = version.file();
        return new InstallPlan.Item(item.action(), item.project(), new ProjectVersion(version.source(), version.id(),
                version.projectId(), version.name(), version.number(), version.type(), version.published(),
                version.changelog(), version.loaders(), version.gameVersions(), version.dependencies(),
                new FileRef(url, file.filename(), file.hashFormat(), file.hash(), file.size())), item.current(),
                item.kind());
    }

    // Two sites may ask for one library, each by its own id.
    private static boolean planned(ProjectRef wanted, Set<ProjectRef> steps, Projects projects) {
        var others = steps.stream().filter(ref -> ref.source() != wanted.source()).toList();
        if (others.isEmpty()) {
            return false;
        }
        projects.load(others);
        return projects.get(wanted)
                .filter(project -> others.stream()
                        .flatMap(ref -> projects.get(ref).stream())
                        .anyMatch(other -> plain(other.title()).equals(plain(project.title()))
                                || plain(other.slug()).equals(plain(project.slug()))))
                .isPresent();
    }

    // A mod neither site nor name ties to what is installed may still be one of those being installed.
    private static List<String> duplicates(List<InstallPlan.Item> items, List<Installed> installed) {
        return installed.stream()
                .filter(item -> item.enabled() && items.stream()
                        .anyMatch(planned -> planned.action() == InstallPlan.Action.INSTALL
                                && sameKind(item, planned.kind())
                                && item.record().filter(record -> record.source() == planned.version().source())
                                        .isEmpty()
                                && plain(item.title()).equals(plain(planned.project().title()))))
                .map(Installed::title)
                .toList();
    }

    private static boolean sameKind(Installed item, ContentKind kind) {
        return kind == null || ContentKind.of(item).map(kind::equals).orElse(true);
    }

    // Modrinth calls a pack that is also a datapack a mod, so a mod it has no version of may be a pack.
    private Optional<Step> missing(Instance instance, ContentKind content, ProjectRef ref,
            Optional<ProjectVersion> pinned, List<Loader> loaders) {
        var kinds = content == ContentKind.MOD && ref.source() == ModRecord.Source.MODRINTH
                ? List.of(ContentKind.MOD, ContentKind.RESOURCE_PACK)
                : List.of(content);
        for (var kind : kinds) {
            var version = pinned
                    .filter(found -> fits(instance, kind, found, loaders)
                            && (kind == content || found.loaders().contains("minecraft")))
                    .or(() -> kind == ContentKind.MOD && instance.loader().isEmpty()
                            ? Optional.empty()
                            : newest(instance, kind, ref, loaders));
            if (version.isPresent()) {
                return Optional.of(new Step(InstallPlan.Action.INSTALL, version.get(), Optional.empty(), kind));
            }
        }
        return Optional.empty();
    }

    /** The installed item that was recorded on the other site under the project's name or slug. */
    public static Optional<Installed> elsewhere(Project project, List<Installed> installed) {
        return installed.stream()
                .filter(item -> recordedElsewhere(item, project.source()))
                .filter(item -> same(item.title(), project.title())
                        || same(item.record().orElseThrow().slug(), project.slug()))
                .findFirst();
    }

    private static boolean same(String first, String second) {
        var name = plain(first);
        return !name.isEmpty() && name.equals(plain(second));
    }

    static String plain(String title) {
        return title.toLowerCase(Locale.ROOT).codePoints().filter(Character::isLetterOrDigit)
                .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append).toString();
    }

    private static boolean recordedElsewhere(Installed item, ModRecord.Source source) {
        return item.record()
                .filter(record -> record.source() != source && record.source() != ModRecord.Source.NONE)
                .isPresent();
    }

    private Optional<ProjectVersion> lookup(ModRecord.Source source, String projectId, String versionId) {
        try {
            return Optional.of(catalogs.get(source).version(projectId, versionId));
        } catch (ModrinthException e) {
            if (!e.code().equals("not_found")) {
                throw e;
            }
            return Optional.empty();
        }
    }

    private static Map<String, Project> byId(Catalog catalog, List<String> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return catalog.projects(ids.stream().distinct().toList()).stream()
                .collect(Collectors.toMap(Project::id, Function.identity(), (first, second) -> first));
    }

    // What a mod made for another loader requires may only exist for that loader.
    private static List<Loader> needed(Instance instance, ContentKind kind, ProjectVersion parent) {
        var own = instance.loader().stream();
        if (kind != ContentKind.MOD || parent.loaders().isEmpty()
                || fits(kind, parent.loaders(), instance.loader().stream().toList())) {
            return own.toList();
        }
        return Stream.concat(own,
                        Stream.of(Loader.values()).filter(loader -> parent.loaders().contains(loader.id())).limit(1))
                .toList();
    }

    private Optional<ProjectVersion> newest(Instance instance, ContentKind kind, ProjectRef project,
            List<Loader> loaders) {
        if (loaders.isEmpty()) {
            return newest(instance, kind, project, Optional.<Loader>empty());
        }
        return loaders.stream()
                .map(loader -> newest(instance, kind, project, Optional.of(loader)))
                .flatMap(Optional::stream)
                .findFirst();
    }

    private Optional<ProjectVersion> newest(Instance instance, ContentKind kind, ProjectRef project,
            Optional<Loader> loader) {
        List<ProjectVersion> versions;
        try {
            versions = catalogs.get(project.source())
                    .versions(project.id(), kind, loader, instance.minecraft());
        } catch (ModrinthException e) {
            if (!e.code().equals("not_found")) {
                throw e;
            }
            return Optional.empty();
        }
        return versions.stream()
                .min(Comparator.comparing((ProjectVersion version) -> !version.type().equals("release"))
                        .thenComparing(ProjectVersion::publishedAt, Collections.reverseOrder()));
    }

    private static boolean fits(Instance instance, ContentKind kind, ProjectVersion version, List<Loader> loaders) {
        return version.gameVersions().contains(instance.minecraft())
                && (kind != ContentKind.MOD || fits(kind, version.loaders(), loaders));
    }

    private static boolean fits(ContentKind kind, List<String> made, List<Loader> loaders) {
        return loaders.stream()
                .flatMap(loader -> ModrinthClient.loaderIds(kind, Optional.of(loader)).stream())
                .anyMatch(made::contains);
    }

    // Project details, asked for once.
    private final class Projects {
        private final Map<ProjectRef, Project> known = new HashMap<>();
        private final Set<ProjectRef> asked = new HashSet<>();

        void load(Collection<ProjectRef> refs) {
            var missing = refs.stream().filter(asked::add).toList();
            catalogs.forEach((source, catalog) -> byId(catalog, missing.stream()
                    .filter(ref -> ref.source() == source)
                    .map(ProjectRef::id)
                    .toList())
                    .forEach((id, project) -> known.put(new ProjectRef(source, id), project)));
        }

        boolean has(ProjectRef ref) {
            return known.containsKey(ref);
        }

        Optional<Project> get(ProjectRef ref) {
            load(List.of(ref));
            return Optional.ofNullable(known.get(ref));
        }

        ContentKind kind(ProjectRef ref, ContentKind otherwise) {
            return get(ref).map(Project::kind).orElse(otherwise);
        }

        String title(ProjectRef ref) {
            return get(ref).map(Project::title).orElse(ref.id());
        }
    }

    // What the instance has: by record, then by what a site recognises in the files recorded elsewhere.
    private final class Present {
        private final List<Installed> installed;
        private final Map<ProjectRef, Installed> byRecord;
        private final Map<ModRecord.Source, Map<String, Installed>> bySum = new HashMap<>();
        private final Map<ModRecord.Source, Map<Path, ProjectVersion>> recognised = new HashMap<>();

        Present(List<Installed> installed) {
            this.installed = installed;
            this.byRecord = installed.stream()
                    .filter(item -> item.record().filter(record -> record.source() != ModRecord.Source.NONE).isPresent())
                    .collect(Collectors.toMap(item -> item.record().orElseThrow().ref(), Function.identity(),
                            (first, second) -> first.enabled() ? first : second));
        }

        Optional<Installed> find(ProjectRef ref) {
            var found = byRecord.get(ref);
            return Optional.ofNullable(found != null ? found : bySum(ref.source()).get(ref.id()));
        }

        boolean recordsElsewhere(ModRecord.Source source) {
            return installed.stream().anyMatch(item -> recordedElsewhere(item, source));
        }

        // The same mod from the other site can only be told by what it is called.
        Optional<Installed> alike(Project project, ContentKind kind, boolean both) {
            return installed.stream()
                    .filter(item -> sameKind(item, kind))
                    .filter(item -> recordedElsewhere(item, project.source()))
                    .filter(item -> {
                        var name = plain(item.title()).equals(plain(project.title()));
                        var slug = plain(item.record().orElseThrow().slug()).equals(plain(project.slug()));
                        return both ? name && slug : name || slug;
                    })
                    .min(Comparator.comparing(item -> !item.enabled()));
        }

        boolean isAt(Installed item, ProjectVersion version) {
            var known = recognised.getOrDefault(version.source(), Map.of()).get(item.file());
            return known != null
                    ? known.id().equals(version.id())
                    : item.record().filter(record -> record.source() == version.source()
                            && record.versionId().equals(version.id())).isPresent();
        }

        // The version the file holds, as the given site knows it or else as its own record says.
        Optional<ProjectVersion> version(Installed item, ModRecord.Source source) {
            var known = recognised.getOrDefault(source, Map.of()).get(item.file());
            if (known != null) {
                return Optional.of(known);
            }
            var record = item.record().orElseThrow();
            return lookup(record.source(), record.projectId(), record.versionId());
        }

        // A mod already there may be the one that declares it cannot live with a new one.
        List<String> rejecting(Collection<Step> steps) {
            var titles = new LinkedHashSet<String>();
            catalogs.forEach((source, catalog) -> {
                var ours = steps.stream().filter(step -> step.version().source() == source).toList();
                if (ours.isEmpty()) {
                    return;
                }
                var projects = ours.stream().map(step -> step.version().projectId()).collect(Collectors.toSet());
                var versions = ours.stream().map(step -> step.version().id()).collect(Collectors.toSet());
                var listed = new HashMap<String, Installed>();
                byRecord.forEach((ref, item) -> {
                    if (ref.source() == source) {
                        listed.put(item.record().orElseThrow().versionId(), item);
                    }
                });
                var others = new LinkedHashMap<ProjectVersion, Installed>();
                catalog.versionsById(List.copyOf(listed.keySet()))
                        .forEach(version -> others.put(version, listed.get(version.id())));
                bySum(source).values()
                        .forEach(item -> others.put(recognised.get(source).get(item.file()), item));
                others.forEach((version, item) -> {
                    var rejects = item != null && item.enabled() && !projects.contains(version.projectId())
                            && version.dependencies().stream()
                                    .anyMatch(dependency -> dependency.type().equals("incompatible")
                                            && (projects.contains(dependency.projectId())
                                                    || versions.contains(dependency.versionId())));
                    if (rejects) {
                        titles.add(item.title());
                    }
                });
            });
            return titles.stream().sorted().toList();
        }

        private Map<String, Installed> bySum(ModRecord.Source source) {
            var found = bySum.get(source);
            if (found != null) {
                return found;
            }
            var items = installed.stream()
                    .filter(item -> !item.directory() && item.record()
                            .filter(record -> record.source() == source).isEmpty())
                    .toList();
            var versions = items.isEmpty()
                    ? Map.<Path, ProjectVersion>of()
                    : catalogs.get(source).recognise(items.stream().map(Installed::file).toList());
            var map = new HashMap<String, Installed>();
            items.stream()
                    .filter(item -> versions.containsKey(item.file()))
                    .forEach(item -> map.merge(versions.get(item.file()).projectId(), item,
                            (first, second) -> first.enabled() ? first : second));
            recognised.put(source, versions);
            bySum.put(source, map);
            return map;
        }
    }
}
