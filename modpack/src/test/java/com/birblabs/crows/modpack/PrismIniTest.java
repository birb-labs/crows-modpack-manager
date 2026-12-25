package com.birblabs.crows.modpack;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PrismIniTest {
    @TempDir
    Path dir;

    @Test
    void readsBackAnyName() throws IOException {
        var values = new LinkedHashMap<String, String>();
        values.put("name", "Pack \"A\", v2; \\ é = 1 ");
        values.put("iconKey", "@home");

        var file = Files.writeString(dir.resolve("instance.cfg"), PrismIni.write(values));

        assertEquals(values, PrismIni.read(file));
    }

    @Test
    void writesWhatQtExpects() {
        var values = new LinkedHashMap<String, String>();
        values.put("name", "A, \"B\"");

        assertEquals("[General]\nname=\"A, \\\"B\\\"\"\n", PrismIni.write(values));
    }

    @Test
    void readsOnlyTheGeneralSection() throws IOException {
        var file = Files.writeString(dir.resolve("instance.cfg"), "[General]\nname=One\n[UI]\nname=Two\n");

        assertEquals("One", PrismIni.read(file).get("name"));
        assertEquals(java.util.Map.of(), PrismIni.read(dir.resolve("missing")));
    }
}
