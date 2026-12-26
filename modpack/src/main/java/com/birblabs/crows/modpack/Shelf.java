package com.birblabs.crows.modpack;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** The folders of one kind of content in one instance. They only organise the list: no file moves. */
public record Shelf(List<Folder> folders, Map<String, String> members, Set<String> closed) {
    /** An empty parent means the top. */
    public record Folder(String id, String name, String parent) {}

    public static final Shelf EMPTY = new Shelf(List.of(), Map.of(), Set.of());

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
    }

    public Shelf create(String parent, String name) {
        var changed = new ArrayList<>(folders);
        changed.add(new Folder(UUID.randomUUID().toString(), free(null, parent, name), parent));
        return new Shelf(changed, members, closed);
    }

    public Shelf rename(String id, String name) {
        var folder = folder(id);
        return replaced(new Folder(id, free(id, folder.parent(), name), folder.parent()));
    }

    public Shelf move(String id, String parent) {
        var folder = folder(id);
        for (var at = parent; !at.isEmpty(); at = folder(at).parent()) {
            if (at.equals(id)) {
                throw new ModrinthException("folder_cycle");
            }
        }
        return replaced(new Folder(id, free(id, parent, folder.name()), parent));
    }

    /** What was inside goes one level up. */
    public Shelf delete(String id) {
        var parent = folder(id).parent();
        var changed = folders.stream()
                .filter(folder -> !folder.id().equals(id))
                .map(folder -> folder.parent().equals(id) ? new Folder(folder.id(), folder.name(), parent) : folder)
                .toList();
        var moved = new LinkedHashMap<>(members);
        if (parent.isEmpty()) {
            moved.values().removeIf(id::equals);
        } else {
            moved.replaceAll((key, folder) -> folder.equals(id) ? parent : folder);
        }
        return new Shelf(changed, moved, closed);
    }

    /** Folders given by file name go to the projects it turned out to be. */
    public Shelf learn(List<ItemKeys.Known> known) {
        var changed = new LinkedHashMap<>(members);
        for (var item : known) {
            var folder = changed.get(item.file());
            if (folder == null) {
                continue;
            }
            item.projects().forEach(project -> changed.putIfAbsent(project, folder));
            if (item.recorded()) {
                changed.remove(item.file());
            }
        }
        var learnt = new Shelf(folders, changed, closed);
        return learnt.equals(this) ? this : learnt;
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
        return new Shelf(folders, changed, closed);
    }

    public Shelf open(String group, boolean open) {
        var changed = new LinkedHashSet<>(closed);
        if (open) {
            changed.remove(group);
        } else {
            changed.add(group);
        }
        return new Shelf(folders, members, changed);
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
                members, closed);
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
                byId.put(at.id(), new Folder(at.id(), at.name(), ""));
            }
        }
        return List.copyOf(byId.values());
    }
}
