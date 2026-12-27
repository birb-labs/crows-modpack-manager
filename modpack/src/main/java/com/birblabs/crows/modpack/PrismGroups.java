package com.birblabs.crows.modpack;

import com.birblabs.crows.core.AtomicFiles;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/** Prism's own list of which instance is in which group. */
public final class PrismGroups {
    private static final String NAME = "instgroups.json";

    private final Path dataFolder;

    public PrismGroups(Path dataFolder) {
        this.dataFolder = dataFolder;
    }

    /** The group of each instance folder that has one; empty when the file cannot be understood. */
    public Map<String, String> read() {
        return understood().orElseGet(Map::of);
    }

    /** For changes, which would pass for done on a file that only looks empty. */
    public Map<String, String> require() {
        return understood().orElseThrow(() -> new ModrinthException("groups_file"));
    }

    /** The groups, or nothing at all for a file that is there and cannot be understood. */
    public Optional<Map<String, String>> understood() {
        var found = new LinkedHashMap<String, String>();
        try {
            var file = file();
            if (Files.notExists(file)) {
                return Optional.of(found);
            }
            for (var group : parse(file).getAsJsonObject("groups").entrySet()) {
                for (var folder : group.getValue().getAsJsonObject().getAsJsonArray("instances")) {
                    found.put(folder.getAsString(), group.getKey());
                }
            }
        } catch (IOException | RuntimeException e) {
            return Optional.empty();
        }
        return Optional.of(found);
    }

    /** Puts an instance in one group, or in none for an empty name, leaving the rest of the file as it was. */
    public synchronized void assign(String folder, String group) {
        var file = file();
        JsonObject whole;
        try {
            if (Files.notExists(file)) {
                whole = new JsonObject();
                whole.addProperty("formatVersion", "1");
                whole.add("groups", new JsonObject());
            } else {
                whole = parse(file);
            }
            var groups = whole.getAsJsonObject("groups");
            var id = new JsonPrimitive(folder);
            for (var entry : groups.entrySet()) {
                entry.getValue().getAsJsonObject().getAsJsonArray("instances").remove(id);
            }
            if (!group.isEmpty()) {
                if (!groups.has(group)) {
                    var made = new JsonObject();
                    made.addProperty("hidden", false);
                    made.add("instances", new JsonArray());
                    groups.add(group, made);
                }
                groups.getAsJsonObject(group).getAsJsonArray("instances").add(id);
            }
        } catch (IOException | RuntimeException e) {
            throw new ModrinthException("groups_file", e);
        }
        write(file, whole);
    }

    // Older versions of Prism kept the file beside the instances.
    private Path file() {
        var usual = dataFolder.resolve(NAME);
        var older = dataFolder.resolve("instances").resolve(NAME);
        return Files.notExists(usual) && Files.exists(older) ? older : usual;
    }

    private static JsonObject parse(Path file) throws IOException {
        var whole = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
        JsonElement version = whole.get("formatVersion");
        if (version == null || !version.getAsString().equals("1")) {
            throw new IOException("unknown group file format");
        }
        return whole;
    }

    private static void write(Path file, JsonObject whole) {
        Path temporary = null;
        try {
            temporary = Files.createTempFile(Files.createDirectories(file.toAbsolutePath().getParent()), "groups",
                    ".tmp");
            Files.writeString(temporary, new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create()
                    .toJson(whole));
            AtomicFiles.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new ModrinthException("disk_error", e);
        } finally {
            try {
                if (temporary != null) {
                    Files.deleteIfExists(temporary);
                }
            } catch (IOException e) {
                // A leftover file costs nothing.
            }
        }
    }
}
