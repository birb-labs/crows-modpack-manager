package com.birblabs.crows.modpack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PrismGroupsTest {
    private static final String STORED = """
            {"formatVersion":"1","note":"kept","groups":{
              "Mine":{"hidden":true,"icon":"grass","instances":["alpha","beta"]},
              "Other":{"hidden":false,"instances":["gamma"]}}}""";

    @TempDir
    Path dir;

    private PrismGroups groups() {
        return new PrismGroups(dir);
    }

    private Path file() {
        return dir.resolve("instgroups.json");
    }

    @Test
    void readsWhichGroupEachInstanceIsIn() throws IOException {
        Files.writeString(file(), STORED);

        assertEquals(Map.of("alpha", "Mine", "beta", "Mine", "gamma", "Other"), groups().read());
    }

    @Test
    void movingKeepsEverythingElse() throws IOException {
        Files.writeString(file(), STORED);

        groups().assign("alpha", "Other");

        assertEquals(JsonParser.parseString("""
                {"formatVersion":"1","note":"kept","groups":{
                  "Mine":{"hidden":true,"icon":"grass","instances":["beta"]},
                  "Other":{"hidden":false,"instances":["gamma","alpha"]}}}"""),
                JsonParser.parseString(Files.readString(file())));
    }

    @Test
    void aNewGroupIsMadeAndAnEmptyNameUngroups() {
        groups().assign("alpha", "Fresh");
        assertEquals(Map.of("alpha", "Fresh"), groups().read());

        groups().assign("alpha", "");
        assertEquals(Map.of(), groups().read());
    }

    @Test
    void theOlderPlaceIsUsedWhenItIsTheOnlyOne() throws IOException {
        var old = Files.createDirectories(dir.resolve("instances")).resolve("instgroups.json");
        Files.writeString(old, STORED);

        assertEquals("Other", groups().read().get("gamma"));
        groups().assign("gamma", "");

        assertEquals(false, Files.exists(file()));
        assertEquals(false, groups().read().containsKey("gamma"));
    }

    @Test
    void aFileThatCannotBeUnderstoodIsLeftAlone() throws IOException {
        for (var broken : new String[] {"not json", "{\"formatVersion\":\"9\",\"groups\":{}}", "[1]"}) {
            Files.writeString(file(), broken);

            assertEquals(Map.of(), groups().read());
            var refused = assertThrows(ModrinthException.class, () -> groups().assign("alpha", "Mine"));
            assertEquals("groups_file", refused.code());
            assertEquals(broken, Files.readString(file()));
        }
    }
}
