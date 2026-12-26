package com.birblabs.crows.modpack;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** What taking an instance back to a point would do. Nothing is removed that could not be put back. */
public final class Restore {
    public record Plan(List<Changes.Step> steps, List<String> install, List<String> remove, List<String> enable,
            List<String> disable, List<String> overwrite, List<String> unavailable,
            Optional<HistoryDiff.Update> platform) {}

    // A version of the point that only its site can give.
    private record Fetch(History.Item wanted, Optional<Installed> current) {}

    private final Instance instance;
    private final History history;
    private final Planner planner;

    private final List<Changes.Step> removes = new ArrayList<>();
    private final List<Changes.Step> toggles = new ArrayList<>();
    private final List<Changes.Step> puts = new ArrayList<>();
    private final List<String> install = new ArrayList<>();
    private final List<String> remove = new ArrayList<>();
    private final List<String> enable = new ArrayList<>();
    private final List<String> disable = new ArrayList<>();
    private final List<String> overwrite = new ArrayList<>();
    private final List<String> unavailable = new ArrayList<>();

    private Restore(Instance instance, History history, Planner planner) {
        this.instance = instance;
        this.history = history;
        this.planner = planner;
    }

    public static Plan plan(Instance instance, History.Snapshot target, History history, Planner planner) {
        try {
            return new Restore(instance, history, planner).towards(target);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private Plan towards(History.Snapshot target) throws IOException {
        var current = history.current(instance);
        content(current, target);
        files(current, target);
        var steps = Stream.of(removes, toggles, puts).flatMap(List::stream).toList();
        for (var names : List.of(install, remove, enable, disable, overwrite, unavailable)) {
            names.sort(String.CASE_INSENSITIVE_ORDER);
        }
        return new Plan(steps, install, remove, enable, disable, overwrite, unavailable,
                HistoryDiff.between(current, target).platform());
    }

    private void content(History.Snapshot current, History.Snapshot target) throws IOException {
        var listed = new LinkedHashMap<String, Installed>();
        for (var kind : ContentKind.values()) {
            Library.list(instance, kind).forEach(item ->
                    listed.put(key(kind, item.filename(), item.enabled()), item));
        }
        var present = current.items().stream()
                .flatMap(item -> HistoryDiff.project(item).stream())
                .collect(Collectors.toCollection(HashSet::new));
        var fetches = new ArrayList<Fetch>();
        for (var pair : HistoryDiff.pairs(current.items(), target.items())) {
            var now = pair.from();
            var wanted = pair.to();
            var installed = now == null
                    ? null
                    : listed.get(key(now.kind(), now.filename(), now.enabled()));
            if (now != null && installed == null) {
                continue;
            }
            if (wanted == null) {
                if (recoverable(now)) {
                    removes.add(step(now, new Change.Remove(installed)));
                    remove.add(HistoryDiff.name(now));
                } else {
                    unavailable.add(HistoryDiff.name(now));
                }
            } else if (now != null && HistoryDiff.sameVersion(now, wanted)) {
                if (now.enabled() != wanted.enabled()) {
                    toggles.add(step(now, new Change.Toggle(installed, wanted.enabled())));
                    (wanted.enabled() ? enable : disable).add(HistoryDiff.name(wanted));
                }
            } else if (now != null && !recoverable(now)) {
                unavailable.add(HistoryDiff.name(now));
            } else if (wanted.blob() != null) {
                write(wanted, Optional.ofNullable(installed));
            } else if (HistoryDiff.project(wanted).isPresent()
                    && (now != null || present.add(HistoryDiff.project(wanted).orElseThrow()))) {
                fetches.add(new Fetch(wanted, Optional.ofNullable(installed)));
            } else {
                unavailable.add(HistoryDiff.name(wanted));
            }
        }
        fetch(fetches);
    }

    private static boolean recoverable(History.Item item) {
        return item.blob() != null || HistoryDiff.project(item).isPresent();
    }

    private void write(History.Item wanted, Optional<Installed> current) throws IOException {
        var folder = instance.folder(wanted.kind());
        var name = SafeName.check(wanted.filename()) + (wanted.enabled() ? "" : Installed.DISABLED);
        if (!Changes.writable(instance, folder.resolve(name))) {
            unavailable.add(HistoryDiff.name(wanted));
            return;
        }
        current.ifPresent(installed -> removes.add(new Changes.Step(wanted.kind(), new Change.Remove(installed))));
        puts.add(new Changes.Step(new Change.Write(folder.resolve(name), history.blob(instance, wanted.blob()))));
        if (wanted.record() != null) {
            var replaced = current.flatMap(Installed::recordFile);
            var slug = SafeName.check(wanted.slug());
            var record = folder.resolve(".index").resolve(slug + ".pw.toml");
            for (var number = 2; Files.exists(record) && !replaced.map(record::equals).orElse(false); number++) {
                record = record.resolveSibling(slug + "-" + number + ".pw.toml");
            }
            puts.add(new Changes.Step(new Change.Write(record, wanted.record().getBytes(StandardCharsets.UTF_8))));
        }
        (current.isPresent() ? overwrite : install).add(HistoryDiff.name(wanted));
    }

    private void fetch(List<Fetch> fetches) {
        var bySite = fetches.stream().collect(Collectors.groupingBy(
                fetch -> fetch.wanted().recorded().orElseThrow().source(), LinkedHashMap::new, Collectors.toList()));
        bySite.forEach((site, wanted) -> {
            Map<String, ProjectVersion> versions = Map.of();
            Map<String, Project> projects = Map.of();
            try {
                var catalog = planner.catalog(site);
                versions = byId(catalog.versionsById(ids(wanted, ModRecord::versionId)), ProjectVersion::id);
                projects = byId(catalog.projects(ids(wanted, ModRecord::projectId)), Project::id);
            } catch (ModrinthException e) {
                // A silent site leaves what is installed as it is.
            }
            for (var fetch : wanted) {
                var record = fetch.wanted().recorded().orElseThrow();
                var version = versions.get(record.versionId());
                var project = projects.get(record.projectId());
                if (version == null || project == null || !version.projectId().equals(record.projectId())) {
                    unavailable.add(HistoryDiff.name(fetch.wanted()));
                    continue;
                }
                var action = fetch.current().isPresent() ? InstallPlan.Action.REPLACE : InstallPlan.Action.INSTALL;
                var item = new InstallPlan.Item(action, project, version, fetch.current());
                puts.add(new Changes.Step(fetch.wanted().kind(), new Change.Put(item, Optional.empty(),
                        Optional.of(fetch.wanted().enabled()), Optional.of(record))));
                (fetch.current().isPresent() ? overwrite : install).add(HistoryDiff.name(fetch.wanted()));
            }
        });
    }

    private static List<String> ids(List<Fetch> fetches, Function<ModRecord, String> id) {
        return fetches.stream().map(fetch -> id.apply(fetch.wanted().recorded().orElseThrow())).distinct().toList();
    }

    private static <T> Map<String, T> byId(List<T> found, Function<T, String> id) {
        return found.stream().collect(Collectors.toMap(id, Function.identity(), (first, second) -> first));
    }

    // Settings made after the point stay; one the history does not hold now is never written over.
    private void files(History.Snapshot current, History.Snapshot target) throws IOException {
        for (var entry : target.files().entrySet()) {
            var path = entry.getKey();
            var now = current.files().get(path);
            if (Objects.equals(now, entry.getValue())) {
                continue;
            }
            var organize = path.equals(History.ORGANIZE);
            var name = organize ? Organization.FILE : path;
            var file = organize ? instance.root().resolve(Organization.FILE) : instance.gameDir().resolve(path);
            if (!Changes.writable(instance, file) || now == null && Files.exists(file, LinkOption.NOFOLLOW_LINKS)) {
                unavailable.add(name);
                continue;
            }
            puts.add(new Changes.Step(new Change.Write(file, history.blob(instance, entry.getValue()))));
            overwrite.add(name);
        }
    }

    private static Changes.Step step(History.Item item, Change change) {
        return new Changes.Step(item.kind(), change);
    }

    private static String key(ContentKind kind, String filename, boolean enabled) {
        return kind.name() + "/" + filename + "/" + enabled;
    }
}
