package com.birblabs.crows.modpack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class JsonStoreTest {
    record Notes(List<String> lines) {
        Notes {
            lines = lines == null ? List.of() : List.copyOf(lines);
        }

        Notes plus(String line) {
            var changed = new ArrayList<>(lines);
            changed.add(line);
            return new Notes(changed);
        }
    }

    @TempDir
    Path dir;

    private JsonStore<Notes> store() {
        return new JsonStore<>(dir.resolve("deep/notes.json"), Notes.class, () -> new Notes(null));
    }

    private long copies() throws IOException {
        try (var files = Files.list(dir.resolve("deep"))) {
            return files.filter(file -> file.getFileName().toString().contains(".broken-")).count();
        }
    }

    @Test
    void aMissingFileIsEmpty() {
        var loaded = store().load();

        assertEquals(List.of(), loaded.value().lines());
        assertFalse(loaded.damaged());
    }

    @Test
    void anUnreadableFileIsCopiedBeforeBeingReplaced() throws IOException {
        Files.createDirectories(dir.resolve("deep"));
        Files.writeString(dir.resolve("deep/notes.json"), "{oops");

        assertTrue(store().load().damaged());
        assertTrue(store().load().damaged());
        assertEquals(1, copies());
        assertEquals("{oops", Files.readString(dir.resolve("deep/notes.json.broken-1")));

        store().update(notes -> notes.plus("new"));

        assertEquals(List.of("new"), store().load().value().lines());
        assertFalse(store().load().damaged());
        assertEquals(1, copies());
    }

    @Test
    void aFileThatCannotBeCopiedIsNeverReplaced() throws IOException {
        // A folder where the file should be can be neither read nor copied.
        Files.createDirectories(dir.resolve("deep/notes.json"));

        var error = assertThrows(ModrinthException.class, () -> store().update(notes -> notes.plus("new")));

        assertEquals("organize_damaged", error.code());
        assertTrue(Files.isDirectory(dir.resolve("deep/notes.json")));
    }

    @Test
    void aChangeMadeByAnotherWindowSurvives() {
        var first = store();
        var second = store();

        first.update(notes -> notes.plus("one"));
        second.update(notes -> notes.plus("two"));
        first.update(notes -> notes.plus("three"));

        assertEquals(List.of("one", "two", "three"), second.load().value().lines());
    }

    @Test
    void anEmptyFileIsNotDamage() throws IOException {
        Files.createDirectories(dir.resolve("deep"));
        Files.writeString(dir.resolve("deep/notes.json"), "  ");

        assertFalse(store().load().damaged());
    }

    @Test
    void aFailedWriteLeavesNothingBehind() throws IOException {
        var file = dir.resolve("deep/notes.json");

        assertThrows(ModrinthException.class, () -> store().update(notes -> {
            try {
                Files.createDirectories(file.resolve("in-the-way"));
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
            return notes;
        }));

        try (var files = Files.list(dir.resolve("deep"))) {
            assertEquals(List.of(file), files.toList());
        }
    }
}
