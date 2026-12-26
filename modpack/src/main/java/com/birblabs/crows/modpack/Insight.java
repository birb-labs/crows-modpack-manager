package com.birblabs.crows.modpack;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;

/** How the installed files stand with each other, going only by what their authors declare. */
public final class Insight {
    public enum State { INSTALLED, DISABLED, MISSING }

    public record Link(ProjectRef project, String title, Optional<Path> file, State state) {}

    /** Dependents are the files that require this one; conflicts are enabled files that clash with it. */
    public record Facts(List<Link> required, List<Link> optional, List<Path> dependents, List<Link> incompatible,
            List<Path> conflicts, boolean unusedLibrary) {
        public List<Link> missing() {
            return required.stream().filter(link -> link.state() != State.INSTALLED).toList();
        }
    }

    private record Present(Installed item, ProjectRef ref, ProjectRef twin) {
        boolean is(ProjectRef wanted) {
            return wanted.equals(ref) || wanted.equals(twin);
        }
    }

    private Insight() {
    }

    /** Files that neither site knows are left out. */
    public static Map<Path, Facts> of(List<Installed> installed,
            Map<ProjectRef, List<ProjectVersion.Dependency>> dependencies, Map<ProjectRef, Catalog.About> about,
            Map<Path, ProjectRef> twins) {
        var present = installed.stream()
                .filter(item -> !item.directory() && item.record()
                        .filter(record -> record.source() != ModRecord.Source.NONE).isPresent())
                .map(item -> new Present(item, item.record().orElseThrow().ref(), twins.get(item.file())))
                .toList();
        var declared = new LinkedHashMap<Path, List<ProjectVersion.Dependency>>();
        present.forEach(mod -> declared.put(mod.item().file(), dependencies.containsKey(mod.ref())
                ? dependencies.get(mod.ref())
                : mod.item().record().orElseThrow().requiredProjects().stream()
                        .map(id -> new ProjectVersion.Dependency(id, null, "required"))
                        .toList()));
        var required = new LinkedHashMap<Path, List<Link>>();
        var optional = new LinkedHashMap<Path, List<Link>>();
        var incompatible = new LinkedHashMap<Path, List<Link>>();
        var dependents = new LinkedHashMap<Path, LinkedHashSet<Path>>();
        var conflicts = new LinkedHashMap<Path, LinkedHashSet<Path>>();
        for (var mod : present) {
            var file = mod.item().file();
            for (var dependency : declared.get(file)) {
                if (dependency.projectId() == null) {
                    continue;
                }
                var link = link(new ProjectRef(mod.ref().source(), dependency.projectId()), present, about);
                switch (dependency.type()) {
                    case "required" -> {
                        required.computeIfAbsent(file, key -> new ArrayList<>()).add(link);
                        link.file().ifPresent(needed ->
                                dependents.computeIfAbsent(needed, key -> new LinkedHashSet<>()).add(file));
                    }
                    case "optional" -> optional.computeIfAbsent(file, key -> new ArrayList<>()).add(link);
                    case "incompatible" -> {
                        incompatible.computeIfAbsent(file, key -> new ArrayList<>()).add(link);
                        if (link.state() == State.INSTALLED && mod.item().enabled()) {
                            var other = link.file().orElseThrow();
                            conflicts.computeIfAbsent(file, key -> new LinkedHashSet<>()).add(other);
                            conflicts.computeIfAbsent(other, key -> new LinkedHashSet<>()).add(file);
                        }
                    }
                    default -> {
                    }
                }
            }
        }
        var facts = new LinkedHashMap<Path, Facts>();
        for (var mod : present) {
            var file = mod.item().file();
            var used = dependents.containsKey(file);
            var library = Stream.of(mod.ref(), mod.twin()).filter(Objects::nonNull).map(about::get)
                    .anyMatch(known -> known != null && known.library());
            facts.put(file, new Facts(required.getOrDefault(file, List.of()), optional.getOrDefault(file, List.of()),
                    used ? List.copyOf(dependents.get(file)) : List.of(), incompatible.getOrDefault(file, List.of()),
                    conflicts.containsKey(file) ? List.copyOf(conflicts.get(file)) : List.of(), library && !used));
        }
        return facts;
    }

    // The same mod from the other site may only be recognisable by its name.
    private static Link link(ProjectRef wanted, List<Present> present, Map<ProjectRef, Catalog.About> about) {
        var known = about.get(wanted);
        var found = present.stream().filter(mod -> mod.is(wanted)).findFirst()
                .or(() -> known == null
                        ? Optional.empty()
                        : present.stream().filter(mod -> mod.ref().source() != wanted.source()
                                && plain(mod.item().title()).equals(plain(known.title()))).findFirst());
        var title = known != null ? known.title()
                : found.map(mod -> mod.item().title()).orElse(wanted.id());
        var state = found.map(mod -> mod.item().enabled() ? State.INSTALLED : State.DISABLED).orElse(State.MISSING);
        return new Link(wanted, title, found.map(mod -> mod.item().file()), state);
    }

    private static String plain(String title) {
        return title.replaceAll("[\\(\\[].*?[\\)\\]]", "").replaceAll("[^\\p{L}\\p{N}]", "").toLowerCase(Locale.ROOT);
    }
}
