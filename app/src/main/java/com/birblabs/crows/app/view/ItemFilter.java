package com.birblabs.crows.app.view;

import com.birblabs.crows.modpack.ModRecord;
import java.util.List;
import java.util.Locale;
import java.util.Set;

record ItemFilter(String text, ModRecord.Source source, String loader, String creator, Boolean enabled,
        Set<Flag> flags, String tag) {
    enum Flag { WARNING, UPDATE, LOCKED }

    static final ItemFilter NONE = new ItemFilter("", null, null, null, null, Set.of(), null);

    boolean matches(ItemRow row) {
        return (source == null || source == row.source() || source == row.otherSource())
                && (loader == null || row.loaders().contains(loader))
                && (creator == null || row.creators().contains(creator))
                && (enabled == null || enabled == row.enabled())
                && (tag == null || row.tags().stream().anyMatch(found -> found.name().equals(tag)))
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
        row.tags().forEach(found -> all.append('\n').append(found.name()));
        for (var site : List.of(row.source(), row.otherSource())) {
            if (site != ModRecord.Source.NONE) {
                all.append('\n').append(Badges.name(site));
            }
        }
        return all.toString().toLowerCase(Locale.ROOT).contains(wanted);
    }

    ItemFilter withText(String value) {
        return new ItemFilter(value, source, loader, creator, enabled, flags, tag);
    }

    ItemFilter withSource(ModRecord.Source value) {
        return new ItemFilter(text, value, loader, creator, enabled, flags, tag);
    }

    ItemFilter withLoader(String value) {
        return new ItemFilter(text, source, value, creator, enabled, flags, tag);
    }

    ItemFilter withCreator(String value) {
        return new ItemFilter(text, source, loader, value, enabled, flags, tag);
    }

    ItemFilter withEnabled(Boolean value) {
        return new ItemFilter(text, source, loader, creator, value, flags, tag);
    }

    ItemFilter withFlags(Set<Flag> value) {
        return new ItemFilter(text, source, loader, creator, enabled, value, tag);
    }

    ItemFilter withTag(String value) {
        return new ItemFilter(text, source, loader, creator, enabled, flags, value);
    }
}
