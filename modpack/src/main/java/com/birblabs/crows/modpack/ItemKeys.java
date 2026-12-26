package com.birblabs.crows.modpack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** The names an installed item is remembered by: its project on either site, or else its file. */
public final class ItemKeys {
    private ItemKeys() {
    }

    public static String of(ProjectRef ref) {
        return ref.source().name().toLowerCase(Locale.ROOT) + ":" + ref.id();
    }

    public static List<String> read(Installed item, Optional<ProjectRef> twin) {
        var keys = new ArrayList<>(projects(item, twin));
        keys.add(file(item));
        return keys;
    }

    // A file without a record on disk may not be recognised later, so its name is kept too.
    public static List<String> written(Installed item, Optional<ProjectRef> twin) {
        var keys = new ArrayList<>(projects(item, twin));
        if (item.recordFile().isEmpty() || keys.isEmpty()) {
            keys.add(file(item));
        }
        return keys;
    }

    private static List<String> projects(Installed item, Optional<ProjectRef> twin) {
        var refs = new ArrayList<String>();
        item.record().filter(record -> record.source() != ModRecord.Source.NONE)
                .ifPresent(record -> refs.add(of(record.ref())));
        twin.ifPresent(ref -> refs.add(of(ref)));
        return refs;
    }

    private static String file(Installed item) {
        return "file:" + item.filename();
    }
}
