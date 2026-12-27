package com.birblabs.crows.modpack;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class NewInstanceTest {
    @TempDir
    Path dir;

    private List<String> entries() throws IOException {
        try (Stream<Path> files = Files.list(dir)) {
            return files.map(file -> file.getFileName().toString()).sorted().toList();
        }
    }

    @Test
    void writesAnInstancePrismReads() throws IOException {
        var created = NewInstance.create(dir, "My pack", "1.20.1", Optional.of(Loader.FORGE), "47.4.10", "default");

        var listed = new Instances(dir, dir.resolve("none")).list().getFirst();
        assertEquals(created, listed);
        assertEquals("My pack", listed.name());
        assertEquals("1.20.1", listed.minecraft());
        assertEquals(Optional.of(Loader.FORGE), listed.loader());
        assertEquals("47.4.10", listed.loaderVersion());
        var config = PrismIni.read(created.root().resolve("instance.cfg"));
        assertEquals("1.3", config.get("ConfigVersion"));
        assertEquals("OneSix", config.get("InstanceType"));
        assertEquals("default", config.get("iconKey"));
        assertEquals(List.of("My pack"), entries());
    }

    @Test
    void takesTheChosenIcon() throws IOException {
        var created = NewInstance.create(dir, "I", "1.20.1", Optional.empty(), "", "creeper");

        assertEquals("creeper", created.iconKey());
        assertEquals("default", NewInstance.create(dir, "J", "1.20.1", Optional.empty(), "", "").iconKey());
        assertEquals("default", NewInstance.create(dir, "K", "1.20.1", Optional.empty(), "", "../out").iconKey());
    }

    @Test
    void aBroughtPictureJoinsPrismsIcons() throws IOException {
        var picture = Files.write(dir.resolve("8c0a.png"), new byte[] {1, 2, 3});
        var instances = dir.resolve("instances");

        var key = NewInstance.addIcon(instances, picture, "8c0a");

        assertEquals("crows-8c0a", key);
        assertArrayEquals(new byte[] {1, 2, 3}, Files.readAllBytes(dir.resolve("icons/crows-8c0a.png")));
        assertEquals("crows-8c0a", NewInstance.addIcon(instances, picture, "8c0a"));
        var listed = new Instances(instances, dir.resolve("none")).icons();
        assertEquals(List.of("crows-8c0a"), List.copyOf(listed.keySet()));
    }

    @Test
    void fabricAlsoNamesItsMappings() throws IOException {
        var created = NewInstance.create(dir, "F", "1.21.1", Optional.of(Loader.FABRIC), "0.17.0", "default");

        var pack = Files.readString(created.root().resolve("mmc-pack.json"));
        assertEquals(true, pack.contains("net.fabricmc.intermediary"), pack);
    }

    @Test
    void keepsOddNamesAndNeverOverwrites() throws IOException {
        var name = "Pack \"A\", v2; \\ é/..";

        var first = NewInstance.create(dir, name, "1.20.1", Optional.empty(), "", "default");
        var second = NewInstance.create(dir, name, "1.20.1", Optional.empty(), "", "default");

        assertEquals(name, first.name());
        assertEquals(List.of("Pack A, v2;  é", "Pack A, v2;  é (2)"), entries());
        assertEquals(name, new Instances(dir, dir.resolve("none")).list().getLast().name());
        assertEquals(second.root(), dir.resolve("Pack A, v2;  é (2)"));
    }

    @Test
    void aNameOfOnlyForbiddenCharactersStillGetsAFolder() {
        assertEquals(dir.resolve("instance"),
                NewInstance.create(dir, "..", "1.20.1", Optional.empty(), "", "default").root());
    }

    @Test
    void longNamesStillFitTheFileSystem() throws IOException {
        var cjk = "\u6f22".repeat(90);
        var emoji = "a".repeat(99) + "\ud83d\udc26 tail";

        for (var name : List.of(cjk, emoji)) {
            var created = NewInstance.create(dir, name, "1.20.1", Optional.empty(), "", "default");

            var folder = created.root().getFileName().toString();
            assertEquals(name, created.name());
            assertTrue(folder.getBytes(StandardCharsets.UTF_8).length <= 200, folder);
            assertTrue(name.startsWith(folder) && !Character.isHighSurrogate(folder.charAt(folder.length() - 1)),
                    folder);
        }
    }

    @Test
    void refusesABlankName() throws IOException {
        var error = assertThrows(ModrinthException.class,
                () -> NewInstance.create(dir, "  ", "1.20.1", Optional.empty(), "", "default"));

        assertEquals("invalid_name", error.code());
        assertEquals(List.of(), entries());
    }
}
