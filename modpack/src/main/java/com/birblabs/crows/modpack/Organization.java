package com.birblabs.crows.modpack;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

/** What an instance keeps about how its lists are organised. */
public record Organization(Map<ContentKind, Shelf> shelves) {
    public static final String FILE = "crows-organize.json";

    public Organization {
        var kept = new EnumMap<ContentKind, Shelf>(ContentKind.class);
        if (shelves != null) {
            shelves.forEach((kind, shelf) -> {
                if (kind != null && shelf != null) {
                    kept.put(kind, shelf);
                }
            });
        }
        shelves = Collections.unmodifiableMap(kept);
    }

    public static Organization empty() {
        return new Organization(Map.of());
    }

    public Shelf shelf(ContentKind kind) {
        return shelves.getOrDefault(kind, Shelf.EMPTY);
    }

    /** These folders, with the notes and the groups left open or closed as the other has them. */
    Organization annotatedLike(Organization now) {
        var merged = this;
        for (var kind : ContentKind.values()) {
            var mine = shelf(kind);
            var theirs = now.shelf(kind);
            if (shelves.containsKey(kind) || !theirs.notes().isEmpty() || !theirs.closed().isEmpty()) {
                merged = merged.with(kind,
                        new Shelf(mine.folders(), mine.members(), theirs.closed(), theirs.notes()));
            }
        }
        return merged;
    }

    public Organization with(ContentKind kind, Shelf shelf) {
        var changed = new EnumMap<ContentKind, Shelf>(ContentKind.class);
        changed.putAll(shelves);
        changed.put(kind, shelf);
        return new Organization(changed);
    }
}
