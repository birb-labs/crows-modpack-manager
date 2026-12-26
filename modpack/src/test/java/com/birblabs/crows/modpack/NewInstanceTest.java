package com.birblabs.crows.modpack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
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
        var created = NewInstance.create(dir, "My pack", "1.20.1", Optional.of(Loader.FORGE), "47.4.10");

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
    void fabricAlsoNamesItsMappings() throws IOException {
        var created = NewInstance.create(dir, "F", "1.21.1", Optional.of(Loader.FABRIC), "0.17.0");

        var pack = Files.readString(created.root().resolve("mmc-pack.json"));
        assertEquals(true, pack.contains("net.fabricmc.intermediary"), pack);
    }

    @Test
    void keepsOddNamesAndNeverOverwrites() throws IOException {
        var name = "Pack \"A\", v2; \\ é/..";

        var first = NewInstance.create(dir, name, "1.20.1", Optional.empty(), "");
        var second = NewInstance.create(dir, name, "1.20.1", Optional.empty(), "");

        assertEquals(name, first.name());
        assertEquals(List.of("Pack A, v2;  é", "Pack A, v2;  é (2)"), entries());
        assertEquals(name, new Instances(dir, dir.resolve("none")).list().getLast().name());
        assertEquals(second.root(), dir.resolve("Pack A, v2;  é (2)"));
    }

    @Test
    void aNameOfOnlyForbiddenCharactersStillGetsAFolder() {
        assertEquals(dir.resolve("instance"),
                NewInstance.create(dir, "..", "1.20.1", Optional.empty(), "").root());
    }

    @Test
    void refusesABlankName() throws IOException {
        var error = assertThrows(ModrinthException.class,
                () -> NewInstance.create(dir, "  ", "1.20.1", Optional.empty(), ""));

        assertEquals("invalid_name", error.code());
        assertEquals(List.of(), entries());
    }
}
