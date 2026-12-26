package com.birblabs.crows.modpack;

import com.birblabs.crows.core.AtomicFiles;
import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Optional;

/** What the last change did: the copy of each path before it and the digest it left behind. */
record Journal(String label, List<Entry> entries) {
    private static final String FILE = "journal.json";

    record Entry(String path, String backup, String after) {}

    static Optional<Journal> read(Path folder) {
        try {
            var journal = new Gson().fromJson(Files.readString(folder.resolve(FILE)), Journal.class);
            return Optional.ofNullable(journal).filter(found -> found.entries() != null);
        } catch (IOException | JsonParseException e) {
            return Optional.empty();
        }
    }

    static boolean exists(Path folder) {
        return Files.exists(folder.resolve(FILE));
    }

    static void delete(Path folder) throws IOException {
        Files.delete(folder.resolve(FILE));
    }

    void write(Path folder) throws IOException {
        var temporary = Files.writeString(folder.resolve(FILE + ".part"), new Gson().toJson(this));
        AtomicFiles.move(temporary, folder.resolve(FILE), StandardCopyOption.REPLACE_EXISTING);
    }
}
