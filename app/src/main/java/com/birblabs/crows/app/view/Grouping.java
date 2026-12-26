package com.birblabs.crows.app.view;

import com.birblabs.crows.core.Messages;
import com.birblabs.crows.modpack.Families;
import com.birblabs.crows.modpack.Shelf;
import com.birblabs.crows.modpack.Tag;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;

public enum Grouping {
    NONE, FOLDER, CREATOR, CATEGORY, TAG, NAME;

    /** The key of a group of this kind; the empty name is the one for what fits none. */
    String key(String name) {
        return name().toLowerCase(Locale.ROOT) + ":" + name;
    }

    List<Group> groups(List<ItemRow> rows, Shelf shelf, Map<String, String> folderByRow, Messages messages) {
        return switch (this) {
            case NONE -> List.of();
            case FOLDER -> folders(rows, shelf, folderByRow, messages);
            case CREATOR -> named(rows, ItemRow::creators, messages);
            case CATEGORY -> named(rows, ItemRow::categories, messages);
            case TAG -> named(rows, row -> row.tags().stream().map(Tag::name).toList(), messages);
            case NAME -> {
                var families = Families.of(rows.stream()
                        .map(row -> new Families.Member(row.key(), row.title(), row.creators()))
                        .toList());
                yield named(rows, row -> families.containsKey(row.key())
                        ? List.of(families.get(row.key())) : List.of(), messages);
            }
        };
    }

    private Group leftover(List<String> rows, Messages messages) {
        return new Group(key(""), messages.get("group.none." + name().toLowerCase(Locale.ROOT)), List.of(), rows);
    }

    private List<Group> named(List<ItemRow> rows, Function<ItemRow, List<String>> names, Messages messages) {
        var members = new TreeMap<String, List<String>>(String.CASE_INSENSITIVE_ORDER);
        var rest = new ArrayList<String>();
        for (var row : rows) {
            var found = names.apply(row);
            if (found.isEmpty()) {
                rest.add(row.key());
            }
            found.forEach(name -> members.computeIfAbsent(name, ignored -> new ArrayList<>()).add(row.key()));
        }
        var groups = new ArrayList<Group>();
        members.forEach((name, keys) -> groups.add(new Group(key(name), name, List.of(), keys)));
        if (!rest.isEmpty()) {
            groups.add(leftover(rest, messages));
        }
        return groups;
    }

    private List<Group> folders(List<ItemRow> rows, Shelf shelf, Map<String, String> folderByRow, Messages messages) {
        var members = new LinkedHashMap<String, List<String>>();
        for (var row : rows) {
            var put = folderByRow.getOrDefault(row.key(), "");
            var tags = row.tags().stream().map(Tag::name).toList();
            var gathered = shelf.folders().stream()
                    .filter(folder -> folder.id().equals(put) || folder.rule().matches(row.categories(), tags))
                    .map(Shelf.Folder::id)
                    .toList();
            (gathered.isEmpty() ? List.of("") : gathered).forEach(folder -> members
                    .computeIfAbsent(folder, ignored -> new ArrayList<>())
                    .add(row.key()));
        }
        var groups = new ArrayList<>(tree(shelf, "", members));
        var loose = members.getOrDefault("", List.of());
        if (!shelf.folders().isEmpty() || !loose.isEmpty()) {
            groups.add(leftover(loose, messages));
        }
        return groups;
    }

    private List<Group> tree(Shelf shelf, String parent, Map<String, List<String>> members) {
        return shelf.folders().stream()
                .filter(folder -> folder.parent().equals(parent))
                .sorted(Comparator.comparing(Shelf.Folder::name, String.CASE_INSENSITIVE_ORDER))
                .map(folder -> new Group(key(folder.id()), folder.name(), tree(shelf, folder.id(), members),
                        members.getOrDefault(folder.id(), List.of())))
                .toList();
    }
}
