package com.birblabs.crows.modpack;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

/**
 * What the program keeps about instance groups beyond what Prism does: colours and icons, one level of
 * subgroups, which instance is in which subgroup, and moves Prism may still overwrite.
 */
public record InstanceGroups(Map<String, Style> styles, List<Sub> subgroups, Map<String, String> member,
        Map<String, Move> moves, List<String> created) {
    public record Style(String color, String icon) {}

    public record Sub(String id, String parent, String name, String color, String icon) {}

    public record Move(String from, String to) {}

    /** One section of the list; the id is that of a subgroup, empty for a group. */
    public record View(String name, String color, String icon, List<String> instances, List<View> subgroups,
            String id) {}

    /** The new state and what has to be written to Prism's file: a group for each instance folder. */
    public record Update(InstanceGroups state, Map<String, String> write) {}

    public InstanceGroups {
        styles = styles == null ? Map.of() : Map.copyOf(styles);
        subgroups = subgroups == null ? List.of() : List.copyOf(subgroups);
        member = member == null ? Map.of() : Map.copyOf(member);
        moves = moves == null ? Map.of() : Map.copyOf(moves);
        created = created == null ? List.of() : List.copyOf(created);
    }

    public static InstanceGroups empty() {
        return new InstanceGroups(null, null, null, null, null);
    }

    /** Groups by name, those without one last. */
    public List<View> arrange(Map<String, String> prism, List<String> folders) {
        var names = new TreeSet<String>(String.CASE_INSENSITIVE_ORDER.thenComparing(name -> name));
        folders.forEach(folder -> names.add(prism.getOrDefault(folder, "")));
        names.addAll(created);
        subgroups.forEach(sub -> names.add(sub.parent()));
        var ungrouped = names.remove("");
        var ordered = new ArrayList<>(names);
        if (ungrouped) {
            ordered.add("");
        }
        return ordered.stream().map(name -> view(name, prism, folders)).toList();
    }

    private View view(String group, Map<String, String> prism, List<String> folders) {
        var inside = folders.stream().filter(folder -> prism.getOrDefault(folder, "").equals(group)).toList();
        var within = subgroups.stream()
                .filter(sub -> !group.isEmpty() && sub.parent().equals(group))
                .sorted((a, b) -> a.name().compareToIgnoreCase(b.name()))
                .map(sub -> new View(sub.name(), sub.color(), sub.icon(),
                        inside.stream().filter(folder -> sub.id().equals(member.get(folder))).toList(), List.of(),
                        sub.id()))
                .toList();
        var loose = inside.stream()
                .filter(folder -> within.stream().noneMatch(sub -> sub.instances().contains(folder)))
                .toList();
        var style = styles.getOrDefault(group, new Style("", ""));
        return new View(group, style.color(), style.icon(), loose, within, "");
    }

    public Update reconcile(Map<String, String> prism) {
        return reconcile(prism, Set.of());
    }

    /**
     * A move is written again while Prism undid it and gives way to any other group. It is done once Prism has it,
     * except for the fresh ones, as seeing our own write says nothing about what a running Prism will save.
     */
    public Update reconcile(Map<String, String> prism, Set<String> fresh) {
        var left = new LinkedHashMap<String, Move>();
        var write = new LinkedHashMap<String, String>();
        moves.forEach((folder, move) -> {
            var now = prism.getOrDefault(folder, "");
            if (now.equals(move.from())) {
                left.put(folder, move);
                write.put(folder, move.to());
            } else if (now.equals(move.to()) && fresh.contains(folder)) {
                left.put(folder, move);
            }
        });
        return new Update(new InstanceGroups(styles, subgroups, member, left, created), write);
    }

    /** Puts an instance in a group, and in one of its subgroups when an id is given. */
    public Update assign(String folder, String group, String subId, String current) {
        var members = new LinkedHashMap<>(member);
        if (subId.isEmpty()) {
            members.remove(folder);
        } else {
            members.put(folder, subId);
        }
        var changed = new InstanceGroups(styles, subgroups, members, moves, created);
        return changed.moving(Map.of(folder, group), Map.of(folder, current));
    }

    /** Creates a group for an empty name, or changes one. */
    public Update saveGroup(String name, String newName, String color, String icon, Map<String, String> prism) {
        // Prism keeps groups by name, so taking one merges the two for good.
        if (!newName.equals(name) && Stream.of(prism.values(), created,
                        subgroups.stream().map(Sub::parent).toList())
                .flatMap(Collection::stream)
                .anyMatch(other -> !other.equals(name) && other.equalsIgnoreCase(newName))) {
            throw new ModrinthException("group_name");
        }
        var looks = new LinkedHashMap<>(styles);
        looks.remove(name);
        looks.put(newName, new Style(color, icon));
        var made = new ArrayList<>(created);
        made.remove(name);
        if (!made.contains(newName) && (name.isEmpty() || created.contains(name))) {
            made.add(newName);
        }
        var subs = subgroups.stream()
                .map(sub -> !name.isEmpty() && sub.parent().equals(name)
                        ? new Sub(sub.id(), newName, sub.name(), sub.color(), sub.icon())
                        : sub)
                .toList();
        var changed = new InstanceGroups(looks, subs, member, moves, made);
        return changed.rehome(name, newName, prism);
    }

    public InstanceGroups saveSub(Sub sub) {
        var subs = new ArrayList<>(subgroups);
        subs.removeIf(known -> known.id().equals(sub.id()));
        subs.add(sub);
        return new InstanceGroups(styles, subs, member, moves, created);
    }

    public Update deleteGroup(String name, Map<String, String> prism) {
        var looks = new LinkedHashMap<>(styles);
        looks.remove(name);
        var made = new ArrayList<>(created);
        made.remove(name);
        var changed = new InstanceGroups(looks, subgroups, member, moves, made);
        for (var sub : subgroups) {
            if (sub.parent().equals(name)) {
                changed = changed.deleteSub(sub.id());
            }
        }
        return changed.rehome(name, "", prism);
    }

    public InstanceGroups deleteSub(String id) {
        var members = new LinkedHashMap<>(member);
        members.values().removeIf(id::equals);
        return new InstanceGroups(styles, subgroups.stream().filter(sub -> !sub.id().equals(id)).toList(), members,
                moves, created);
    }

    // Every instance Prism has in one group goes to another.
    private Update rehome(String from, String to, Map<String, String> prism) {
        var targets = new LinkedHashMap<String, String>();
        var currents = new LinkedHashMap<String, String>();
        if (!from.isEmpty() && !from.equals(to)) {
            prism.forEach((folder, group) -> {
                if (group.equals(from)) {
                    targets.put(folder, to);
                    currents.put(folder, group);
                }
            });
        }
        return moving(targets, currents);
    }

    private Update moving(Map<String, String> targets, Map<String, String> currents) {
        var pending = new LinkedHashMap<>(moves);
        var write = new LinkedHashMap<String, String>();
        targets.forEach((folder, group) -> {
            var current = currents.get(folder);
            var before = pending.get(folder);
            // A move not yet seen by Prism may still be undone to where it started.
            var from = before != null && before.to().equals(current) ? before.from() : current;
            if (!current.equals(group)) {
                write.put(folder, group);
            }
            if (from.equals(group)) {
                pending.remove(folder);
            } else {
                pending.put(folder, new Move(from, group));
            }
        });
        return new Update(new InstanceGroups(styles, subgroups, member, pending, created), write);
    }
}
