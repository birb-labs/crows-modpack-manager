package com.birblabs.crows.app.view;

import com.birblabs.crows.modpack.JsonStore;
import com.birblabs.crows.modpack.ModrinthException;
import com.birblabs.crows.modpack.Tag;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.UnaryOperator;

/** The colors kept and the ones last applied. */
public final class ColorStore {
    private static final int MOST = 16;

    public record Colors(List<String> saved, List<String> recent) {
        public Colors {
            saved = valid(saved);
            recent = valid(recent);
        }

        private static List<String> valid(List<String> colors) {
            return colors == null ? List.of() : colors.stream()
                    .filter(Objects::nonNull)
                    .filter(color -> ColorMath.parse(color).isPresent())
                    .limit(MOST)
                    .toList();
        }
    }

    private final JsonStore<Colors> file;
    private Colors held;

    public ColorStore(Path path) {
        this.file = path == null ? null : new JsonStore<>(path, Colors.class, ColorStore::first);
        this.held = file == null ? first() : file.load().value();
    }

    static ColorStore inMemory() {
        return new ColorStore(null);
    }

    private static Colors first() {
        return new Colors(Tag.PALETTE, List.of());
    }

    Colors load() {
        return held;
    }

    void save(String color) {
        change(colors -> new Colors(added(colors.saved(), color, false), colors.recent()));
    }

    void remove(String color) {
        change(colors -> new Colors(colors.saved().stream().filter(other -> !other.equals(color)).toList(),
                colors.recent()));
    }

    void used(String color) {
        change(colors -> new Colors(colors.saved(), added(colors.recent(), color, true)));
    }

    // The newest one stays when there are too many.
    private static List<String> added(List<String> colors, String color, boolean first) {
        var changed = new ArrayList<>(colors);
        changed.remove(color);
        changed.add(first ? 0 : changed.size(), color);
        var extra = Math.max(0, changed.size() - MOST);
        return first ? changed.subList(0, changed.size() - extra) : changed.subList(extra, changed.size());
    }

    private void change(UnaryOperator<Colors> change) {
        if (file != null) {
            try {
                held = file.update(change);
                return;
            } catch (ModrinthException e) {
                // Still kept for as long as the application runs.
                e.printStackTrace();
            }
        }
        held = change.apply(held);
    }
}
