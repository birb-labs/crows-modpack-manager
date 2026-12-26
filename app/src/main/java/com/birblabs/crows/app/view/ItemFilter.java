package com.birblabs.crows.app.view;

import com.birblabs.crows.modpack.ModRecord;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** What the list is narrowed to. A null choice lets everything through. */
record ItemFilter(String text, ModRecord.Source source, String loader, String creator, Boolean enabled,
        Set<Flag> flags) {
    enum Flag { WARNING, UPDATE, LOCKED }

    static final ItemFilter NONE = new ItemFilter("", null, null, null, null, Set.of());

    boolean matches(ItemRow row) {
        return (source == null || source == row.source() || source == row.otherSource())
                && (loader == null || row.loaders().contains(loader))
                && (creator == null || row.creators().contains(creator))
                && (enabled == null || enabled == row.enabled())
                && flags.stream().allMatch(flag -> switch (flag) {
                    case WARNING -> !row.warnings().isEmpty();
                    case UPDATE -> row.update();
                    case LOCKED -> row.locked();
                })
                && contains(row);
    }

    private boolean contains(ItemRow row) {
        var wanted = text.strip().toLowerCase(Locale.ROOT);
        if (wanted.isEmpty()) {
            return true;
        }
        var all = new StringBuilder(row.title()).append('\n').append(row.subtitle()).append('\n').append(row.version());
        for (var list : List.of(row.loaders(), row.creators())) {
            list.forEach(value -> all.append('\n').append(value));
        }
        for (var site : List.of(row.source(), row.otherSource())) {
            if (site != ModRecord.Source.NONE) {
                all.append('\n').append(Badges.name(site));
            }
        }
        return all.toString().toLowerCase(Locale.ROOT).contains(wanted);
    }

    ItemFilter withText(String value) {
        return new ItemFilter(value, source, loader, creator, enabled, flags);
    }

    ItemFilter withSource(ModRecord.Source value) {
        return new ItemFilter(text, value, loader, creator, enabled, flags);
    }

    ItemFilter withLoader(String value) {
        return new ItemFilter(text, source, value, creator, enabled, flags);
    }

    ItemFilter withCreator(String value) {
        return new ItemFilter(text, source, loader, value, enabled, flags);
    }

    ItemFilter withEnabled(Boolean value) {
        return new ItemFilter(text, source, loader, creator, value, flags);
    }

    ItemFilter withFlags(Set<Flag> value) {
        return new ItemFilter(text, source, loader, creator, enabled, value);
    }
}
