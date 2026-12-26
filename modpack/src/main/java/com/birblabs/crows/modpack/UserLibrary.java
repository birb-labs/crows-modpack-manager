package com.birblabs.crows.modpack;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;

/** What the user keeps for all instances: tags, what they are on, and collections. */
public record UserLibrary(List<Tag> tags, Map<String, Set<String>> tagged, List<ModCollection> collections) {
    public static final String FILE = "library.json";

    public UserLibrary {
        tags = tags == null ? List.of() : tags.stream()
                .filter(tag -> tag != null && tag.id() != null && tag.name() != null)
                .toList();
        var kept = new LinkedHashMap<String, Set<String>>();
        if (tagged != null) {
            tagged.forEach((key, ids) -> {
                if (key != null && ids != null && !ids.isEmpty()) {
                    kept.put(key, Collections.unmodifiableSet(new LinkedHashSet<>(ids)));
                }
            });
        }
        tagged = Collections.unmodifiableMap(kept);
        collections = collections == null ? List.of() : collections.stream()
                .filter(found -> found != null && found.id() != null && found.name() != null)
                .toList();
    }

    public static UserLibrary empty() {
        return new UserLibrary(List.of(), Map.of(), List.of());
    }

    /** A tag without an id is new. */
    public UserLibrary saveTag(Tag tag) {
        var name = tag.name() == null ? "" : tag.name().strip();
        if (name.isEmpty()
                || tags.stream().anyMatch(other -> !other.id().equals(tag.id()) && other.name().equalsIgnoreCase(name))) {
            throw new ModrinthException("tag_name");
        }
        var saved = new Tag(tag.id().isEmpty() ? UUID.randomUUID().toString() : tag.id(), name, tag.color(),
                tag.group());
        var changed = new ArrayList<>(tags);
        var at = changed.stream().map(Tag::id).toList().indexOf(saved.id());
        if (at < 0) {
            changed.add(saved);
        } else {
            changed.set(at, saved);
        }
        return new UserLibrary(changed, tagged, collections);
    }

    public UserLibrary deleteTag(String id) {
        var changed = new LinkedHashMap<String, Set<String>>();
        tagged.forEach((key, ids) -> {
            var rest = new LinkedHashSet<>(ids);
            rest.remove(id);
            changed.put(key, rest);
        });
        return new UserLibrary(tags.stream().filter(tag -> !tag.id().equals(id)).toList(), changed, collections);
    }

    public UserLibrary tag(Collection<String> keys, String tag, boolean on) {
        if (on && tags.stream().noneMatch(found -> found.id().equals(tag))) {
            return this;
        }
        var changed = new LinkedHashMap<>(tagged);
        for (var key : keys) {
            var ids = new LinkedHashSet<>(changed.getOrDefault(key, Set.of()));
            if (on) {
                ids.add(tag);
            } else {
                ids.remove(tag);
            }
            changed.put(key, ids);
        }
        return new UserLibrary(tags, changed, collections);
    }

    /** The tags on any of the keys, by name. */
    public List<Tag> tagsOf(List<String> keys) {
        var ids = new LinkedHashSet<String>();
        keys.stream().map(tagged::get).filter(Objects::nonNull).forEach(ids::addAll);
        return tags.stream()
                .filter(tag -> ids.contains(tag.id()))
                .sorted(Comparator.comparing(Tag::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    /** A taken name gets a number. */
    public UserLibrary createCollection(String id, String name) {
        var wanted = named(name);
        var free = wanted;
        for (var number = 2; taken(free); number++) {
            free = wanted + " " + number;
        }
        var changed = new ArrayList<>(collections);
        changed.add(new ModCollection(id, free, "", List.of()));
        return new UserLibrary(tags, tagged, changed);
    }

    public UserLibrary renameCollection(String id, String name) {
        var wanted = named(name);
        return changed(id, found -> new ModCollection(id, wanted, found.description(), found.entries()));
    }

    public UserLibrary describeCollection(String id, String description) {
        return changed(id, found -> new ModCollection(id, found.name(), description, found.entries()));
    }

    public UserLibrary deleteCollection(String id) {
        return new UserLibrary(tags, tagged, collections.stream().filter(found -> !found.id().equals(id)).toList());
    }

    public UserLibrary add(String collection, List<ModCollection.Entry> added) {
        return changed(collection, found -> {
            var entries = new ArrayList<>(found.entries());
            added.stream()
                    .filter(entry -> entries.stream().noneMatch(entry::same))
                    .forEach(entries::add);
            return new ModCollection(found.id(), found.name(), found.description(), entries);
        });
    }

    public UserLibrary remove(String collection, ModCollection.Entry removed) {
        return changed(collection, found -> new ModCollection(found.id(), found.name(), found.description(),
                found.entries().stream().filter(entry -> !entry.same(removed)).toList()));
    }

    private UserLibrary changed(String id, UnaryOperator<ModCollection> change) {
        return new UserLibrary(tags, tagged, collections.stream()
                .map(found -> found.id().equals(id) ? change.apply(found) : found)
                .toList());
    }

    private boolean taken(String name) {
        return collections.stream().anyMatch(found -> found.name().equalsIgnoreCase(name));
    }

    private static String named(String name) {
        if (name == null || name.isBlank()) {
            throw new ModrinthException("collection_name");
        }
        return name.strip();
    }
}
