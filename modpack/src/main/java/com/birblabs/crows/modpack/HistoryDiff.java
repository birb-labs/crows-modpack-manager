package com.birblabs.crows.modpack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeSet;
import java.util.function.BiPredicate;

/** What differs between two points of an instance. */
public final class HistoryDiff {
    /** The two names are equal when only the content of a file changed. */
    public record Update(String name, String from, String to) {}

    public record Changelog(List<String> added, List<String> removed, List<Update> updated, List<String> enabled,
            List<String> disabled, List<String> locked, List<String> unlocked, List<String> files,
            Optional<Update> platform) {
        public boolean isEmpty() {
            return added.isEmpty() && removed.isEmpty() && updated.isEmpty() && enabled.isEmpty()
                    && disabled.isEmpty() && locked.isEmpty() && unlocked.isEmpty() && files.isEmpty()
                    && platform.isEmpty();
        }
    }

    /** The same content on both sides; one of them is null where only the other has it. */
    record Pair(History.Item from, History.Item to) {}

    private HistoryDiff() {
    }

    public static Changelog between(History.Snapshot from, History.Snapshot to) {
        var added = new ArrayList<String>();
        var removed = new ArrayList<String>();
        var updated = new ArrayList<Update>();
        var enabled = new ArrayList<String>();
        var disabled = new ArrayList<String>();
        var locked = new ArrayList<String>();
        var unlocked = new ArrayList<String>();
        for (var pair : pairs(from.items(), to.items())) {
            var old = pair.from();
            var now = pair.to();
            if (old == null) {
                added.add(name(now));
            } else if (now == null) {
                removed.add(name(old));
            } else {
                if (!sameVersion(old, now)) {
                    updated.add(new Update(name(now), old.filename(), now.filename()));
                }
                if (old.enabled() != now.enabled()) {
                    (now.enabled() ? enabled : disabled).add(name(now));
                }
                if (locked(old) != locked(now)) {
                    (locked(now) ? locked : unlocked).add(name(now));
                }
            }
        }
        for (var list : List.of(added, removed, enabled, disabled, locked, unlocked)) {
            list.sort(String.CASE_INSENSITIVE_ORDER);
        }
        updated.sort(Comparator.comparing(Update::name, String.CASE_INSENSITIVE_ORDER));

        var paths = new TreeSet<>(from.files().keySet());
        paths.addAll(to.files().keySet());
        var files = paths.stream()
                .filter(path -> !Objects.equals(from.files().get(path), to.files().get(path)))
                .map(path -> path.equals(History.ORGANIZE) ? Organization.FILE : path)
                .sorted()
                .toList();
        var before = platform(from);
        var after = platform(to);
        return new Changelog(added, removed, updated, enabled, disabled, locked, unlocked, files,
                before.equals(after) ? Optional.empty() : Optional.of(new Update("", before, after)));
    }

    // By project first; by name where a side was never recorded, such as one saved without a connection.
    static List<Pair> pairs(List<History.Item> from, List<History.Item> to) {
        var left = new ArrayList<>(from);
        var right = new ArrayList<>(to);
        var pairs = new ArrayList<Pair>();
        match(pairs, left, right, (old, now) -> project(old).isPresent() && project(old).equals(project(now))
                && old.filename().equals(now.filename()) && old.enabled() == now.enabled());
        match(pairs, left, right, (old, now) -> project(old).isPresent() && project(old).equals(project(now)));
        match(pairs, left, right, (old, now) -> (project(old).isEmpty() || project(now).isEmpty())
                && old.filename().equals(now.filename()));
        left.forEach(old -> pairs.add(new Pair(old, null)));
        right.forEach(now -> pairs.add(new Pair(null, now)));
        return pairs;
    }

    private static void match(List<Pair> pairs, List<History.Item> left, List<History.Item> right,
            BiPredicate<History.Item, History.Item> same) {
        for (var iterator = left.iterator(); iterator.hasNext(); ) {
            var old = iterator.next();
            var found = right.stream()
                    .filter(now -> now.kind() == old.kind() && same.test(old, now))
                    .findFirst();
            if (found.isPresent()) {
                pairs.add(new Pair(old, found.get()));
                right.remove(found.get());
                iterator.remove();
            }
        }
    }

    static Optional<ProjectRef> project(History.Item item) {
        return item.recorded().filter(record -> record.source() != ModRecord.Source.NONE).map(ModRecord::ref);
    }

    static boolean sameVersion(History.Item old, History.Item now) {
        if (project(old).isPresent() && project(now).isPresent()) {
            // A file patched by hand is kept whole, and is not the version its record names.
            return project(old).equals(project(now))
                    && old.recorded().orElseThrow().versionId().equals(now.recorded().orElseThrow().versionId())
                    && Objects.equals(old.blob(), now.blob());
        }
        if (old.blob() != null && now.blob() != null) {
            return old.blob().equals(now.blob());
        }
        return old.filename().equals(now.filename()) && old.size() == now.size();
    }

    static boolean locked(History.Item item) {
        return item.recorded().filter(ModRecord::locked).isPresent();
    }

    static String name(History.Item item) {
        return item.recorded().map(ModRecord::name).filter(name -> !name.isBlank()).orElseGet(item::filename);
    }

    private static String platform(History.Snapshot snapshot) {
        var loader = snapshot.loader();
        if (!loader.isEmpty()) {
            loader = Loader.NEOFORGE.name().equals(loader)
                    ? "NeoForge"
                    : loader.charAt(0) + loader.substring(1).toLowerCase(Locale.ROOT);
        }
        return String.join(" ", snapshot.minecraft(), loader, snapshot.loaderVersion()).strip().replaceAll(" +", " ");
    }
}
