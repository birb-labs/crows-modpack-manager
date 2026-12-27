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
import java.util.stream.Collectors;

public enum Grouping {
    NONE, FOLDER, CREATOR, CATEGORY, TAG, NAME;

    private static final Map<String, Icon> CATEGORIES = Map.ofEntries(
            Map.entry("adventure", Icon.MAP), Map.entry("cursed", Icon.EYE), Map.entry("decoration", Icon.HOME),
            Map.entry("economy", Icon.STAR), Map.entry("education", Icon.BOOK), Map.entry("equipment", Icon.SWORD),
            Map.entry("food", Icon.FOOD), Map.entry("game mechanics", Icon.GEAR), Map.entry("library", Icon.BOOK),
            Map.entry("magic", Icon.WAND), Map.entry("management", Icon.SHIELD), Map.entry("minigame", Icon.SPARKLE),
            Map.entry("mobs", Icon.PAW), Map.entry("optimization", Icon.GAUGE), Map.entry("social", Icon.CHAT),
            Map.entry("storage", Icon.CHEST), Map.entry("technology", Icon.BOLT),
            Map.entry("transportation", Icon.CART), Map.entry("utility", Icon.WRENCH),
            Map.entry("worldgen", Icon.GLOBE));

    /** The key of a group of this kind; the empty name is the one for what fits none. */
    String key(String name) {
        return name().toLowerCase(Locale.ROOT) + ":" + name;
    }

    List<Group> groups(List<ItemRow> rows, Shelf shelf, Map<String, String> folderByRow, Messages messages) {
        return groups(rows, shelf, folderByRow, messages, List.of());
    }

    /** The tag order names tags from the highest priority to the lowest. */
    List<Group> groups(List<ItemRow> rows, Shelf shelf, Map<String, String> folderByRow, Messages messages,
            List<String> tagOrder) {
        return switch (this) {
            case NONE -> List.of();
            case FOLDER -> folders(rows, shelf, folderByRow, messages);
            case CREATOR -> named(rows, ItemRow::creators, messages);
            case CATEGORY -> named(rows, ItemRow::categories, messages);
            case TAG -> {
                var colors = rows.stream().flatMap(row -> row.tags().stream())
                        .collect(Collectors.toMap(Tag::name, Tag::shade, (first, second) -> first));
                var icons = rows.stream().flatMap(row -> row.tags().stream())
                        .filter(tag -> !tag.icon().isEmpty())
                        .collect(Collectors.toMap(Tag::name, Tag::icon, (first, second) -> first));
                var groups = named(rows, row -> row.tags().stream().map(Tag::name).toList(), colors, icons, messages);
                var untagged = key("");
                groups.sort(Comparator.comparingInt(group -> {
                    var at = tagOrder.indexOf(group.title());
                    return group.key().equals(untagged) || at < 0 ? Integer.MAX_VALUE : at;
                }));
                yield groups;
            }
            case NAME -> {
                var families = Families.of(rows.stream()
                        .map(row -> new Families.Member(row.key(), row.title(), row.creators()))
                        .toList());
                yield named(rows, row -> families.containsKey(row.key())
                        ? List.of(families.get(row.key())) : List.of(), messages);
            }
        };
    }

    private String icon(String name) {
        return symbol(name).name();
    }

    private Icon symbol(String name) {
        return switch (this) {
            case CATEGORY -> CATEGORIES.getOrDefault(name.toLowerCase(Locale.ROOT), Icon.TAG);
            case CREATOR -> Icon.USERS;
            case TAG -> Icon.TAG;
            case NAME -> Icon.GROUP;
            case NONE, FOLDER -> Icon.FOLDER;
        };
    }

    private Group leftover(List<String> rows, Messages messages) {
        return new Group(key(""), messages.get("group.none." + name().toLowerCase(Locale.ROOT)), List.of(), rows,
                icon(""), "");
    }

    private List<Group> named(List<ItemRow> rows, Function<ItemRow, List<String>> names, Messages messages) {
        return named(rows, names, Map.of(), Map.of(), messages);
    }

    private List<Group> named(List<ItemRow> rows, Function<ItemRow, List<String>> names, Map<String, String> colors,
            Map<String, String> icons, Messages messages) {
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
        members.forEach((name, keys) -> groups.add(
                new Group(key(name), name, List.of(), keys, icons.getOrDefault(name, icon(name)),
                        colors.getOrDefault(name, ""))));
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
                        members.getOrDefault(folder.id(), List.of()), folder.icon().isEmpty() ? Icon.FOLDER.name() : folder.icon(), folder.color()))
                .toList();
    }
}
