package com.birblabs.crows.modpack;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

public final class Library {
    private static final String RECORD = ".pw.toml";

    private record Entry(Path file, ModRecord content) {}

    private Library() {
    }

    public static List<Installed> listAll(Instance instance) {
        return Arrays.stream(ContentKind.values()).flatMap(kind -> list(instance, kind).stream()).toList();
    }

    public static List<Installed> list(Instance instance, ContentKind kind) {
        var folder = instance.folder(kind);
        if (!Files.isDirectory(folder)) {
            return List.of();
        }
        var records = records(folder.resolve(".index"));
        try (Stream<Path> entries = Files.list(folder)) {
            return entries.filter(file -> !file.getFileName().toString().startsWith(".") && belongs(file, kind))
                    .map(file -> installed(file, records))
                    .sorted(Comparator.comparing(Installed::title, String.CASE_INSENSITIVE_ORDER))
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static boolean belongs(Path file, ContentKind kind) {
        if (Files.isDirectory(file)) {
            return kind != ContentKind.MOD;
        }
        var name = file.getFileName().toString();
        if (name.endsWith(Installed.DISABLED)) {
            name = name.substring(0, name.length() - Installed.DISABLED.length());
        }
        return name.toLowerCase(java.util.Locale.ROOT).endsWith(kind == ContentKind.MOD ? ".jar" : ".zip");
    }

    private static Installed installed(Path file, Map<String, Entry> records) {
        var name = file.getFileName().toString();
        var enabled = !name.endsWith(Installed.DISABLED);
        var real = enabled ? name : name.substring(0, name.length() - Installed.DISABLED.length());
        var record = Optional.ofNullable(records.get(real));
        return new Installed(file, enabled, Files.isDirectory(file), record.map(Entry::content),
                record.map(Entry::file));
    }

    private static Map<String, Entry> records(Path index) {
        var records = new HashMap<String, Entry>();
        if (!Files.isDirectory(index)) {
            return records;
        }
        try (Stream<Path> files = Files.list(index)) {
            files.filter(file -> file.getFileName().toString().endsWith(RECORD))
                    .sorted()
                    .forEach(file -> ModRecord.read(file)
                            .ifPresent(content -> records.putIfAbsent(content.filename(), new Entry(file, content))));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return records;
    }
}
