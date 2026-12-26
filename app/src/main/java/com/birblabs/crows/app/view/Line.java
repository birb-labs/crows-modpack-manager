package com.birblabs.crows.app.view;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** One line of the table: an item, or the heading of a group. */
sealed interface Line {
    int depth();

    record Item(ItemRow row, int depth) implements Line {}

    /** Rows are all those listed under the heading, shown or not. */
    record Header(Group group, int depth, List<String> rows, boolean open) implements Line {}

    static List<Line> arrange(List<ItemRow> shown, List<Group> groups, Set<String> closed, boolean filtered) {
        if (groups.isEmpty()) {
            return shown.stream().<Line>map(row -> new Item(row, 0)).toList();
        }
        var order = new LinkedHashMap<String, ItemRow>();
        shown.forEach(row -> order.put(row.key(), row));
        var lines = new ArrayList<Line>();
        groups.forEach(group -> add(lines, group, 0, order, closed, filtered));
        return lines;
    }

    private static List<String> add(List<Line> lines, Group group, int depth, LinkedHashMap<String, ItemRow> order,
            Set<String> closed, boolean filtered) {
        var at = lines.size();
        var under = new ArrayList<String>();
        group.children().forEach(child -> under.addAll(add(lines, child, depth + 1, order, closed, filtered)));
        var own = order.keySet().stream().filter(Set.copyOf(group.rows())::contains).toList();
        own.forEach(key -> lines.add(new Item(order.get(key), depth + 1)));
        under.addAll(own);
        if (filtered && under.isEmpty()) {
            return under;
        }
        var open = !closed.contains(group.key());
        if (!open) {
            lines.subList(at, lines.size()).clear();
        }
        lines.add(at, new Header(group, depth, under.stream().filter(Objects::nonNull).toList(), open));
        return under;
    }
}
