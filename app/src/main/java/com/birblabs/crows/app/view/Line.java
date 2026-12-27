package com.birblabs.crows.app.view;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** One line of the table: an item, or the heading of a group. */
sealed interface Line {
    int depth();

    /** For each level down to this one, whether its line goes on below. */
    List<Boolean> rails();

    /** Whether children are listed right below. */
    default boolean stem() {
        return false;
    }

    record Item(ItemRow row, int depth, List<Boolean> rails) implements Line {}

    /** Rows are all those listed under the heading, shown or not. */
    record Header(Group group, int depth, List<String> rows, boolean open, List<Boolean> rails, boolean stem)
            implements Line {}

    static List<Line> arrange(List<ItemRow> shown, List<Group> groups, Set<String> closed, boolean filtered) {
        if (groups.isEmpty()) {
            return shown.stream().<Line>map(row -> new Item(row, 0, List.of())).toList();
        }
        var order = new LinkedHashMap<String, ItemRow>();
        shown.forEach(row -> order.put(row.key(), row));
        var lines = new ArrayList<Line>();
        groups.forEach(group -> add(lines, group, 0, order, closed, filtered));
        return branched(lines);
    }

    private static List<String> add(List<Line> lines, Group group, int depth, LinkedHashMap<String, ItemRow> order,
            Set<String> closed, boolean filtered) {
        var at = lines.size();
        var under = new ArrayList<String>();
        group.children().forEach(child -> under.addAll(add(lines, child, depth + 1, order, closed, filtered)));
        var own = order.keySet().stream().filter(Set.copyOf(group.rows())::contains).toList();
        own.forEach(key -> lines.add(new Item(order.get(key), depth + 1, List.of())));
        under.addAll(own);
        if (filtered && under.isEmpty()) {
            return under;
        }
        var open = !closed.contains(group.key());
        if (!open) {
            lines.subList(at, lines.size()).clear();
        }
        lines.add(at, new Header(group, depth, under.stream().filter(Objects::nonNull).toList(), open, List.of(),
                false));
        return under;
    }

    // Walked from the bottom up: a level goes on while a sibling is met before a shallower line.
    private static List<Line> branched(List<Line> lines) {
        var drawn = new Line[lines.size()];
        var below = new BitSet();
        var next = 0;
        for (var at = lines.size() - 1; at >= 0; at--) {
            var line = lines.get(at);
            var depth = line.depth();
            var rails = new Boolean[depth];
            for (var level = 1; level <= depth; level++) {
                rails[level - 1] = below.get(level);
            }
            below.set(depth);
            below.clear(depth + 1, Math.max(depth + 1, below.length()));
            drawn[at] = switch (line) {
                case Item item -> new Item(item.row(), depth, List.of(rails));
                case Header header -> new Header(header.group(), depth, header.rows(), header.open(),
                        List.of(rails), next > depth);
            };
            next = depth;
        }
        return Arrays.asList(drawn);
    }
}
