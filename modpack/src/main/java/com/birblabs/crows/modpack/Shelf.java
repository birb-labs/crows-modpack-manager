package com.birblabs.crows.modpack;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

/** The folders of one kind of content in one instance. They only organise the list: no file moves. */
public record Shelf(List<Folder> folders, Map<String, String> members, Set<String> closed,
        Map<String, String> notes) {
    /** An empty parent means the top; an empty icon or color means the usual one. */
    public record Folder(String id, String name, String parent, String icon, String color, Rule rule) {
        public Folder {
            icon = icon == null ? "" : icon;
            color = color != null && color.matches("#[0-9a-fA-F]{6}") ? color.toUpperCase(Locale.ROOT) : "";
            rule = rule == null ? Rule.NONE : rule;
        }

        public Folder(String id, String name, String parent) {
            this(id, name, parent, "", "", Rule.NONE);
        }

        /** Whether it gathers items by itself. */
        public boolean dynamic() {
            return !rule.isEmpty();
        }

        private Folder named(String changed) {
            return new Folder(id, changed, parent, icon, color, rule);
        }

        private Folder under(String changed) {
            return new Folder(id, name, changed, icon, color, rule);
        }
    }

    /** Category and tag names that put an item in a folder: any one of them, or all. */
    public record Rule(List<String> categories, List<String> tags, boolean all) {
        public static final Rule NONE = new Rule(List.of(), List.of(), false);

        public Rule {
            categories = present(categories);
            tags = present(tags);
            all = all && !(categories.isEmpty() && tags.isEmpty());
        }

        private static List<String> present(List<String> names) {
            return names == null ? List.of() : names.stream().filter(Objects::nonNull).toList();
        }

        public boolean isEmpty() {
            return categories.isEmpty() && tags.isEmpty();
        }

        public boolean matches(Collection<String> itemCategories, Collection<String> itemTags) {
            if (isEmpty()) {
                return false;
            }
            var found = Stream.concat(
                    categories.stream().map(name -> has(itemCategories, name)),
                    tags.stream().map(name -> has(itemTags, name)));
            return all ? found.allMatch(Boolean::booleanValue) : found.anyMatch(Boolean::booleanValue);
        }

        private static boolean has(Collection<String> names, String wanted) {
            return names.stream().anyMatch(wanted::equalsIgnoreCase);
        }
    }

    public static final Shelf EMPTY = new Shelf(List.of(), Map.of(), Set.of());
    public static final int NOTE_LIMIT = 2000;

    public Shelf {
        folders = repaired(folders);
        var ids = new HashSet<String>();
        folders.forEach(folder -> ids.add(folder.id()));
        var kept = new LinkedHashMap<String, String>();
        if (members != null) {
            members.forEach((key, folder) -> {
                if (key != null && ids.contains(folder)) {
                    kept.put(key, folder);
                }
            });
        }
        members = Collections.unmodifiableMap(kept);
        var groups = new LinkedHashSet<String>();
        if (closed != null) {
            closed.stream().filter(Objects::nonNull).forEach(groups::add);
        }
        closed = Collections.unmodifiableSet(groups);
        var written = new LinkedHashMap<String, String>();
        if (notes != null) {
            notes.forEach((key, note) -> {
                if (key != null && note != null && !note.isBlank()) {
                    written.put(key, cut(note));
                }
            });
        }
        notes = Collections.unmodifiableMap(written);
    }

    public Shelf(List<Folder> folders, Map<String, String> members, Set<String> closed) {
        this(folders, members, closed, Map.of());
    }

    /** Read keys are every name the item may have had a note under; written ones get the new text. */
    public Shelf note(Collection<String> read, Collection<String> written, String text) {
        var changed = new LinkedHashMap<>(notes);
        read.forEach(changed::remove);
        written.forEach(changed::remove);
        var kept = text.strip();
        if (!kept.isEmpty()) {
            written.forEach(key -> changed.put(key, cut(kept)));
        }
        return new Shelf(folders, members, closed, changed);
    }

    private static String cut(String note) {
        return note.length() > NOTE_LIMIT ? note.substring(0, NOTE_LIMIT) : note;
    }

    public String noteOf(List<String> keys) {
        return keys.stream().map(notes::get).filter(Objects::nonNull).findFirst().orElse("");
    }

    public Shelf create(String parent, String name) {
        var changed = new ArrayList<>(folders);
        changed.add(new Folder(UUID.randomUUID().toString(), free(null, parent, name), parent));
        return new Shelf(changed, members, closed, notes);
    }

    public Shelf rename(String id, String name) {
        var folder = folder(id);
        return replaced(folder.named(free(id, folder.parent(), name)));
    }

    public Shelf style(String id, String icon, String color, Rule rule) {
        var folder = folder(id);
        return replaced(new Folder(id, folder.name(), folder.parent(), icon, color, rule));
    }

    public Shelf move(String id, String parent) {
        var folder = folder(id);
        for (var at = parent; !at.isEmpty(); at = folder(at).parent()) {
            if (at.equals(id)) {
                throw new ModrinthException("folder_cycle");
            }
        }
        return replaced(folder.named(free(id, parent, folder.name())).under(parent));
    }

    /** What was inside goes one level up. */
    public Shelf delete(String id) {
        var parent = folder(id).parent();
        var changed = folders.stream()
                .filter(folder -> !folder.id().equals(id))
                .map(folder -> folder.parent().equals(id) ? folder.under(parent) : folder)
                .toList();
        var moved = new LinkedHashMap<>(members);
        if (parent.isEmpty()) {
            moved.values().removeIf(id::equals);
        } else {
            moved.replaceAll((key, folder) -> folder.equals(id) ? parent : folder);
        }
        return new Shelf(changed, moved, closed, notes);
    }

    /** Folders given by file name go to the projects it turned out to be. */
    public Shelf learn(List<ItemKeys.Known> known) {
        var changed = new LinkedHashMap<>(members);
        var written = new LinkedHashMap<>(notes);
        for (var item : known) {
            move(changed, item);
            move(written, item);
        }
        var learnt = new Shelf(folders, changed, closed, written);
        return learnt.equals(this) ? this : learnt;
    }

    private static void move(Map<String, String> byKey, ItemKeys.Known item) {
        var value = byKey.get(item.file());
        if (value == null) {
            return;
        }
        item.projects().forEach(project -> byKey.putIfAbsent(project, value));
        if (item.recorded()) {
            byKey.remove(item.file());
        }
    }

    /** An empty folder takes the keys out of any. */
    public Shelf assign(Collection<String> keys, String folder) {
        var changed = new LinkedHashMap<>(members);
        for (var key : keys) {
            if (folder.isEmpty()) {
                changed.remove(key);
            } else {
                changed.put(key, folder(folder).id());
            }
        }
        return new Shelf(folders, changed, closed, notes);
    }

    public Shelf open(String group, boolean open) {
        var changed = new LinkedHashSet<>(closed);
        if (open) {
            changed.remove(group);
        } else {
            changed.add(group);
        }
        return new Shelf(folders, members, changed, notes);
    }

    /** The folder of the first key that has one. */
    public String folderOf(List<String> keys) {
        return keys.stream().map(members::get).filter(Objects::nonNull).findFirst().orElse("");
    }

    private Folder folder(String id) {
        return folders.stream().filter(folder -> folder.id().equals(id)).findFirst()
                .orElseThrow(() -> new ModrinthException("folder_gone"));
    }

    private Shelf replaced(Folder changed) {
        return new Shelf(folders.stream().map(folder -> folder.id().equals(changed.id()) ? changed : folder).toList(),
                members, closed, notes);
    }

    private String free(String id, String parent, String name) {
        var wanted = name == null ? "" : name.strip();
        if (wanted.isEmpty() || wanted.contains("/") || folders.stream().anyMatch(folder -> !folder.id().equals(id)
                && folder.parent().equals(parent) && folder.name().equalsIgnoreCase(wanted))) {
            throw new ModrinthException("folder_name");
        }
        return wanted;
    }

    // A file edited by hand may name a parent that is not there, or go in a circle.
    private static List<Folder> repaired(List<Folder> folders) {
        var byId = new LinkedHashMap<String, Folder>();
        if (folders != null) {
            folders.stream()
                    .filter(folder -> folder != null && folder.id() != null && !folder.id().isEmpty()
                            && folder.name() != null)
                    .forEach(folder -> byId.putIfAbsent(folder.id(), folder));
        }
        for (var folder : List.copyOf(byId.values())) {
            var seen = new HashSet<String>();
            var at = folder;
            while (seen.add(at.id()) && at.parent() != null && byId.containsKey(at.parent())) {
                at = byId.get(at.parent());
            }
            if (at.parent() == null || !at.parent().isEmpty()) {
                byId.put(at.id(), at.under(""));
            }
        }
        return List.copyOf(byId.values());
    }
}
