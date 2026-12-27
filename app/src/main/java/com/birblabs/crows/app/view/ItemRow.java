package com.birblabs.crows.app.view;

import com.birblabs.crows.modpack.ModRecord;
import com.birblabs.crows.modpack.Tag;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

record ItemRow(String key, String title, String subtitle, String iconUrl, ModRecord.Source source,
        ModRecord.Source otherSource, String version, List<String> loaders, List<String> creators, boolean enabled,
        boolean locked, boolean update, List<String> warnings,
        List<String> categories, List<Tag> tags, String note, Map<String, String> photos) {
    ItemRow(String key, String title, String subtitle, String iconUrl, ModRecord.Source source,
            ModRecord.Source otherSource, String version, List<String> loaders, List<String> creators, boolean enabled,
            boolean locked, boolean update, List<String> warnings, List<String> categories, List<Tag> tags,
            String note) {
        this(key, title, subtitle, iconUrl, source, otherSource, version, loaders, creators, enabled, locked, update,
                warnings, categories, tags, note, Map.of());
    }

    ItemRow withNote(String text) {
        return new ItemRow(key, title, subtitle, iconUrl, source, otherSource, version, loaders, creators, enabled,
                locked, update, warnings, categories, tags, text, photos);
    }

    ItemRow withPhotos(Map<String, String> faces) {
        return new ItemRow(key, title, subtitle, iconUrl, source, otherSource, version, loaders, creators, enabled,
                locked, update, warnings, categories, tags, note, faces);
    }

    static Comparator<ItemRow> by(Column column) {
        Comparator<ItemRow> name = Comparator.comparing(ItemRow::title, String.CASE_INSENSITIVE_ORDER);
        Comparator<ItemRow> order = switch (column) {
            case PICTURE, NAME -> name;
            case SOURCES -> Comparator.comparing(ItemRow::source);
            case VERSION -> Comparator.comparing(ItemRow::version, Versions::compare);
            case LOADER -> Comparator.comparing(row -> String.join(", ", row.loaders()), String.CASE_INSENSITIVE_ORDER);
            case CREATOR -> Comparator.comparing(row -> String.join(", ", row.creators()), String.CASE_INSENSITIVE_ORDER);
            case TAGS -> Comparator.comparing(row -> row.tags().stream().map(Tag::name).collect(Collectors.joining(", ")),
                    String.CASE_INSENSITIVE_ORDER);
            case ACTIONS -> Comparator.comparing(row -> !row.update());
            case ENABLED -> Comparator.comparing(row -> !row.enabled());
        };
        return order.thenComparing(name);
    }
}
