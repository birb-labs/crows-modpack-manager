package com.birblabs.crows.modpack;

import com.birblabs.crows.core.AtomicFiles;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

/** A value kept in a JSON file. A file that cannot be read is copied aside before anything replaces it. */
public final class JsonStore<T> {
    public record Loaded<T>(T value, boolean damaged) {}

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private final Path file;
    private final Class<T> type;
    private final Supplier<T> empty;

    public JsonStore(Path file, Class<T> type, Supplier<T> empty) {
        this.file = file;
        this.type = type;
        this.empty = empty;
    }

    public Loaded<T> load() {
        var read = read();
        if (read != null) {
            return new Loaded<>(read, false);
        }
        keep();
        return new Loaded<>(empty.get(), true);
    }

    /** Reads the file again, so what another window wrote meanwhile is not lost. */
    public synchronized T update(UnaryOperator<T> change) {
        var current = read();
        if (current == null) {
            if (!keep()) {
                throw new ModrinthException("organize_damaged");
            }
            current = empty.get();
        }
        var changed = change.apply(current);
        Path temporary = null;
        try {
            var folder = Files.createDirectories(file.toAbsolutePath().getParent());
            temporary = Files.createTempFile(folder, "write", ".tmp");
            Files.writeString(temporary, GSON.toJson(changed));
            AtomicFiles.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new ModrinthException("disk_error", e);
        } finally {
            discard(temporary);
        }
        return changed;
    }

    private static void discard(Path temporary) {
        if (temporary == null) {
            return;
        }
        try {
            Files.deleteIfExists(temporary);
        } catch (IOException e) {
            // A leftover file costs nothing; the failure that matters is already reported.
        }
    }

    // Null when there is a file and it cannot be understood.
    private T read() {
        if (Files.notExists(file)) {
            return empty.get();
        }
        try {
            var text = Files.readString(file, StandardCharsets.UTF_8);
            return text.isBlank() ? empty.get() : GSON.fromJson(text, type);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private boolean keep() {
        try {
            var content = Files.readAllBytes(file);
            for (var number = 1; ; number++) {
                var copy = file.resolveSibling(file.getFileName() + ".broken-" + number);
                if (Files.notExists(copy)) {
                    Files.write(copy, content);
                    return true;
                }
                if (Arrays.equals(Files.readAllBytes(copy), content)) {
                    return true;
                }
            }
        } catch (IOException e) {
            return false;
        }
    }
}
