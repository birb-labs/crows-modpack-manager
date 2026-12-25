package com.birblabs.crows.modpack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ModRecordTest {
    @TempDir
    Path dir;

    static String fixture(String name) throws IOException {
        try (var stream = ModRecordTest.class.getResourceAsStream("/records/" + name + ".pw.toml")) {
            return new String(stream.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        }
    }

    private ModRecord read(String text) throws IOException {
        return ModRecord.read(Files.writeString(dir.resolve("record.pw.toml"), text)).orElseThrow();
    }

    @Test
    void readsAModrinthRecord() throws IOException {
        var record = read(fixture("modrinth"));

        assertEquals("Abandoned Structures (by berezka)", record.name());
        assertEquals("abandoned_structures-1.0.0.jar", record.filename());
        assertEquals("1.0.0", record.versionNumber());
        assertEquals("release", record.releaseType());
        assertEquals(ModRecord.Source.MODRINTH, record.source());
        assertEquals("uMDTnQAn", record.projectId());
        assertEquals("E1fmxObW", record.versionId());
        assertEquals(List.of("hOq8z2B6"), record.requiredProjects());
        assertFalse(record.locked());
    }

    @Test
    void recognisesCurseForge() throws IOException {
        var record = read(fixture("curseforge"));

        assertEquals(ModRecord.Source.CURSEFORGE, record.source());
        assertEquals("233342", record.projectId());
        assertEquals("4961775", record.versionId());
        assertEquals(List.of(), record.requiredProjects());
    }

    @Test
    void writingKeepsWhatItDoesNotKnow() throws IOException {
        var record = read("x-custom = '1'\n" + fixture("modrinth"));

        record.setLocked(true);
        var again = read(record.toToml());

        assertTrue(record.toToml().contains("x-custom = \"1\""), record.toToml());
        assertTrue(again.locked());
        assertEquals("E1fmxObW", again.versionId());
        assertEquals(List.of("hOq8z2B6"), again.requiredProjects());
    }

    @Test
    void refusesWhatIsNotARecord() throws IOException {
        for (var text : new String[] {"", "{", "name = 'x'", "filename = 3"}) {
            var file = Files.writeString(dir.resolve("bad.pw.toml"), text);

            assertEquals(Optional.empty(), ModRecord.read(file), text);
        }
        assertEquals(Optional.empty(), ModRecord.read(dir.resolve("missing")));
    }

    @Test
    void writesAModrinthRecordPrismUnderstands() throws IOException {
        var project = new Project("p1", "iris", "Iris", "", "", "", "", 0, 0, "", List.of(), List.of(), java.util.Map.of(),
                "", "client");
        var version = new ProjectVersion("v1", "p1", "One", "1.0", "beta", "2026-01-01T00:00:00Z", "",
                List.of("fabric", "iris"), List.of("1.20.1"),
                List.of(new ProjectVersion.Dependency("dep", null, "required")),
                new FileRef("https://cdn.modrinth.com/a.jar", "a.jar", "ab", 1));

        var text = ModRecord.modrinth(project, version, "a.jar").toToml();
        var record = read(text);

        assertEquals("Iris", record.name());
        assertEquals("1.0", record.versionNumber());
        assertEquals("beta", record.releaseType());
        assertEquals(ModRecord.Source.MODRINTH, record.source());
        assertEquals("v1", record.versionId());
        assertEquals(List.of("dep"), record.requiredProjects());
        for (var part : new String[] {"side = \"client\"", "mode = \"url\"", "hash-format = \"sha512\"", "hash = \"ab\"",
                "x-prismlauncher-loaders = [\"fabric\"]", "x-prismlauncher-mc-versions = [\"1.20.1\"]"}) {
            assertTrue(text.contains(part), part + "\n" + text);
        }
    }
}
