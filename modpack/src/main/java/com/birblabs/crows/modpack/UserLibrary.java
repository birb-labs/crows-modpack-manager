package com.birblabs.crows.modpack;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;

/** What the user keeps for all instances: tags, what they are on, collections, and keys that name the same mod. */
public record UserLibrary(List<Tag> tags, Map<String, Set<String>> tagged, List<ModCollection> collections,
        Map<String, Set<String>> links, List<TagGroup> groups) {
    public static final String FILE = "library.json";

    public UserLibrary {
        tags = tags == null ? List.of() : tags.stream()
                .filter(tag -> tag != null && tag.id() != null && tag.name() != null)
                .toList();
        tagged = copy(tagged);
        collections = collections == null ? List.of() : collections.stream()
                .filter(found -> found != null && found.id() != null && found.name() != null)
                .toList();
        links = copy(links);
        groups = groups == null ? fromNames(tags) : withGeneral(groups);
        tags = placed(tags, groups);
    }

    // Before groups existed, a tag carried its own color and the typed name of its group.
    private static List<TagGroup> fromNames(List<Tag> tags) {
        var named = new TreeMap<String, TagGroup>(String.CASE_INSENSITIVE_ORDER);
        tags.stream().filter(tag -> !tag.group().isEmpty()).forEach(tag -> named.computeIfAbsent(tag.group(),
                name -> new TagGroup(idOf(name), name, tag.shade(), "")));
        var loose = tags.stream().filter(tag -> tag.group().isEmpty()).findFirst().map(Tag::shade).orElse("");
        var groups = new ArrayList<>(named.values());
        groups.add(new TagGroup(TagGroup.GENERAL, "", loose, ""));
        return List.copyOf(groups);
    }

    private static String idOf(String name) {
        return UUID.nameUUIDFromBytes(name.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8)).toString();
    }

    private static List<TagGroup> withGeneral(List<TagGroup> groups) {
        var kept = new ArrayList<>(groups.stream().filter(group -> group != null && group.id() != null).toList());
        if (kept.stream().noneMatch(group -> group.id().equals(TagGroup.GENERAL))) {
            kept.add(new TagGroup(TagGroup.GENERAL, "", "", ""));
        }
        return List.copyOf(kept);
    }

    // A tag naming no known group is in the general one; a name typed before points to the group made from it.
    private static List<Tag> placed(List<Tag> tags, List<TagGroup> groups) {
        var ids = groups.stream().map(TagGroup::id).collect(Collectors.toSet());
        return tags.stream()
                .map(tag -> {
                    var made = tag.group().isEmpty() ? TagGroup.GENERAL : idOf(tag.group());
                    var group = ids.contains(tag.group()) ? tag.group()
                            : ids.contains(made) ? made : TagGroup.GENERAL;
                    return group.equals(tag.group())
                            ? tag
                            : new Tag(tag.id(), tag.name(), tag.color(), group, tag.hex(), tag.icon());
                })
                .toList();
    }

    private static Map<String, Set<String>> copy(Map<String, Set<String>> map) {
        var kept = new LinkedHashMap<String, Set<String>>();
        if (map != null) {
            map.forEach((key, values) -> {
                if (key != null && values != null && !values.isEmpty()) {
                    kept.put(key, Collections.unmodifiableSet(new LinkedHashSet<>(values)));
                }
            });
        }
        return Collections.unmodifiableMap(kept);
    }

    public static UserLibrary empty() {
        return new UserLibrary(List.of(), Map.of(), List.of(), Map.of(), List.of());
    }

    /** A tag without an id is new. */
    public UserLibrary saveTag(Tag tag) {
        var name = tag.name() == null ? "" : tag.name().strip();
        if (name.isEmpty()
                || tags.stream().anyMatch(other -> !other.id().equals(tag.id()) && other.name().equalsIgnoreCase(name))) {
            throw new ModrinthException("tag_name");
        }
        var saved = new Tag(tag.id().isEmpty() ? UUID.randomUUID().toString() : tag.id(), name, tag.color(),
                tag.group(), tag.hex(), "");
        var changed = new ArrayList<>(tags);
        var at = changed.stream().map(Tag::id).toList().indexOf(saved.id());
        if (at < 0) {
            changed.add(saved);
        } else {
            changed.set(at, saved);
        }
        return with(changed, tagged, collections);
    }

    /** Only what is given changes, and a tag that is gone stays gone. */
    public UserLibrary editTag(String id, String name, String group) {
        return tags.stream()
                .filter(tag -> tag.id().equals(id))
                .findFirst()
                .map(tag -> saveTag(new Tag(id, name == null ? tag.name() : name, tag.color(),
                        group == null ? tag.group() : group, tag.hex())))
                .orElse(this);
    }

    /** A group without an id is new; its place in the list is its priority, the first one being the highest. */
    public UserLibrary saveGroup(TagGroup group) {
        var id = group.id() == null || group.id().isEmpty() ? UUID.randomUUID().toString() : group.id();
        var name = group.name();
        if (name.isEmpty() && !id.equals(TagGroup.GENERAL) || !name.isEmpty() && groups.stream()
                .anyMatch(other -> !other.id().equals(id) && other.name().equalsIgnoreCase(name))) {
            throw new ModrinthException("group_name");
        }
        var saved = new TagGroup(id, name, group.hex(), group.icon());
        var changed = new ArrayList<>(groups);
        var at = changed.stream().map(TagGroup::id).toList().indexOf(id);
        if (at >= 0) {
            changed.set(at, saved);
        } else {
            // While the general group is last, new ones go above it.
            var last = changed.size() - 1;
            changed.add(changed.get(last).id().equals(TagGroup.GENERAL) ? last : changed.size(), saved);
        }
        return new UserLibrary(tags, tagged, collections, links, changed);
    }

    /** Its tags move to the general group, which itself stays. */
    public UserLibrary deleteGroup(String id) {
        return id.equals(TagGroup.GENERAL) ? this : new UserLibrary(tags, tagged, collections, links,
                groups.stream().filter(group -> !group.id().equals(id)).toList());
    }

    public UserLibrary moveGroup(String id, int index) {
        var changed = new ArrayList<>(groups);
        var at = changed.stream().map(TagGroup::id).toList().indexOf(id);
        if (at < 0) {
            return this;
        }
        var moved = changed.remove(at);
        changed.add(Math.clamp(index, 0, changed.size()), moved);
        return new UserLibrary(tags, tagged, collections, links, changed);
    }

    public TagGroup groupOf(Tag tag) {
        return groups.stream()
                .filter(group -> group.id().equals(tag.group()))
                .findFirst()
                .orElseGet(() -> groups.stream()
                        .filter(group -> group.id().equals(TagGroup.GENERAL))
                        .findFirst()
                        .orElseThrow());
    }

    /**
     * Ties together the keys of what was recognised and moves the marks made by file name to its projects.
     * A file without a record keeps its name too, as it may not be recognised next time.
     */
    public UserLibrary learn(List<ItemKeys.Known> known) {
        var marks = new LinkedHashMap<>(tagged);
        var ties = new LinkedHashMap<>(links);
        for (var item : known) {
            var names = new ArrayList<>(item.projects());
            if (!item.recorded()) {
                names.add(item.file());
            }
            for (var name : names) {
                var others = new LinkedHashSet<>(ties.getOrDefault(name, Set.of()));
                others.addAll(names);
                others.remove(name);
                if (!others.isEmpty()) {
                    ties.put(name, others);
                }
            }
            var byFile = marks.get(item.file());
            if (byFile != null) {
                for (var project : item.projects()) {
                    var ids = new LinkedHashSet<>(marks.getOrDefault(project, Set.of()));
                    ids.addAll(byFile);
                    marks.put(project, ids);
                }
                if (item.recorded()) {
                    marks.remove(item.file());
                }
            }
        }
        var learnt = new UserLibrary(tags, marks, collections, ties, groups);
        return learnt.equals(this) ? this : learnt;
    }

    /** The keys and every other one known to name the same mod. */
    public List<String> linked(List<String> keys) {
        var all = new LinkedHashSet<>(keys);
        keys.forEach(key -> all.addAll(links.getOrDefault(key, Set.of())));
        return List.copyOf(all);
    }

    /** The same mod on the other site, when it was seen there before. */
    public Optional<ProjectRef> twinOf(ProjectRef ref) {
        return links.getOrDefault(ItemKeys.of(ref), Set.of()).stream()
                .flatMap(key -> ItemKeys.ref(key).stream())
                .filter(other -> other.source() != ref.source())
                .findFirst();
    }

    public UserLibrary deleteTag(String id) {
        var changed = new LinkedHashMap<String, Set<String>>();
        tagged.forEach((key, ids) -> {
            var rest = new LinkedHashSet<>(ids);
            rest.remove(id);
            changed.put(key, rest);
        });
        return with(tags.stream().filter(tag -> !tag.id().equals(id)).toList(), changed, collections);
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
        return with(tags, changed, collections);
    }

    /** The tags on any of the keys, with their group's look, by priority and then name. */
    public List<Tag> tagsOf(List<String> keys) {
        var ids = new LinkedHashSet<String>();
        keys.stream().map(tagged::get).filter(Objects::nonNull).forEach(ids::addAll);
        return ordered().stream()
                .filter(tag -> ids.contains(tag.id()))
                .toList();
    }

    /** Every tag as it is shown: with its group's look, by priority and then name. */
    public List<Tag> ordered() {
        var order = groups.stream().map(TagGroup::id).toList();
        return tags.stream()
                .map(tag -> {
                    var group = groupOf(tag);
                    return new Tag(tag.id(), tag.name(), tag.color(), tag.group(), group.hex(), group.icon());
                })
                .sorted(Comparator.<Tag>comparingInt(tag -> order.indexOf(tag.group()))
                        .thenComparing(Tag::name, String.CASE_INSENSITIVE_ORDER))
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
        return with(tags, tagged, changed);
    }

    public UserLibrary renameCollection(String id, String name) {
        var wanted = named(name);
        return changed(id, found -> new ModCollection(id, wanted, found.description(), found.entries()));
    }

    public UserLibrary describeCollection(String id, String description) {
        return changed(id, found -> new ModCollection(id, found.name(), description, found.entries()));
    }

    public UserLibrary deleteCollection(String id) {
        return with(tags, tagged, collections.stream().filter(found -> !found.id().equals(id)).toList());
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
        return with(tags, tagged, collections.stream()
                .map(found -> found.id().equals(id) ? change.apply(found) : found)
                .toList());
    }

    private UserLibrary with(List<Tag> tags, Map<String, Set<String>> tagged, List<ModCollection> collections) {
        return new UserLibrary(tags, tagged, collections, links, groups);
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
