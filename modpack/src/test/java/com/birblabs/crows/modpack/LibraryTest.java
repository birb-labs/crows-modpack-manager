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

class LibraryTest {
    @TempDir
    Path dir;

    private Instance instance() {
        return new Instance(dir, "A", "default", "1.20.1", Optional.of(Loader.FORGE), "47.4.10");
    }

    private Path file(String path, String content) throws IOException {
        var file = dir.resolve("minecraft").resolve(path);
        Files.createDirectories(file.getParent());
        return Files.writeString(file, content);
    }

    @Test
    void matchesRecordsByFileName() throws IOException {
        file("mods/abandoned_structures-1.0.0.jar", "a");
        var record = file("mods/.index/abandoned.pw.toml", ModRecordTest.fixture("modrinth"));
        file("mods/zz.jar", "z");
        file("mods/readme.txt", "no");
        Files.createDirectories(dir.resolve("minecraft/mods/1.20.1"));

        var list = Library.list(instance(), ContentKind.MOD);

        assertEquals(List.of("Abandoned Structures (by berezka)", "zz.jar"), list.stream().map(Installed::title).toList());
        assertEquals("uMDTnQAn", list.getFirst().record().orElseThrow().projectId());
        assertEquals(Optional.of(record), list.getFirst().recordFile());
        assertTrue(list.getFirst().enabled());
        assertEquals(Optional.empty(), list.get(1).record());
    }

    @Test
    void listsDisabledFilesUnderTheirRealName() throws IOException {
        file("mods/abandoned_structures-1.0.0.jar.disabled", "a");
        file("mods/.index/abandoned.pw.toml", ModRecordTest.fixture("modrinth"));

        var item = Library.list(instance(), ContentKind.MOD).getFirst();

        assertFalse(item.enabled());
        assertEquals("abandoned_structures-1.0.0.jar", item.filename());
        assertEquals("uMDTnQAn", item.record().orElseThrow().projectId());
    }

    @Test
    void ignoresARecordWithoutAFile() throws IOException {
        file("mods/.index/abandoned.pw.toml", ModRecordTest.fixture("modrinth"));

        assertEquals(List.of(), Library.list(instance(), ContentKind.MOD));
        assertEquals(List.of(), Library.list(instance(), ContentKind.SHADER));
    }

    @Test
    void aBrokenRecordLeavesThePlainFile() throws IOException {
        file("mods/abandoned_structures-1.0.0.jar", "a");
        file("mods/.index/abandoned.pw.toml", "not = [");

        var item = Library.list(instance(), ContentKind.MOD).getFirst();

        assertEquals("abandoned_structures-1.0.0.jar", item.title());
        assertEquals(Optional.empty(), item.record());
    }

    @Test
    void listsAFolderPackWithoutARecord() throws IOException {
        file("resourcepacks/Faithful/pack.mcmeta", "{}");
        file("resourcepacks/Bare.zip.disabled", "z");
        file("resourcepacks/notes.jar", "no");

        var list = Library.list(instance(), ContentKind.RESOURCE_PACK);

        assertEquals(List.of("Bare.zip", "Faithful"), list.stream().map(Installed::title).toList());
        assertFalse(list.get(0).directory());
        assertTrue(list.get(1).directory());
    }
}
