package com.birblabs.crows.app.view;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.birblabs.crows.modpack.Tag;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ColorStoreTest {
    @TempDir
    Path dir;

    @Test
    void savedAndRecentColorsStayAcrossRuns() {
        var file = dir.resolve("colors.json");
        var store = new ColorStore(file);
        assertEquals(Tag.PALETTE, store.load().saved());
        assertEquals(List.of(), store.load().recent());

        store.save("#000000");
        store.used("#111111");
        store.used("#222222");
        store.used("#111111");

        var again = new ColorStore(file).load();
        assertEquals("#000000", again.saved().getLast());
        assertEquals(List.of("#111111", "#222222"), again.recent());

        store.remove("#000000");
        assertEquals(Tag.PALETTE, new ColorStore(file).load().saved());
    }

    @Test
    void onlySixteenOfEachAreKept() {
        var store = ColorStore.inMemory();
        IntStream.range(0, 30).forEach(i -> {
            store.used(ColorMath.hex(i));
            store.save(ColorMath.hex(i));
        });

        assertEquals(16, store.load().recent().size());
        assertEquals(ColorMath.hex(29), store.load().recent().getFirst());
        assertEquals(16, store.load().saved().size());
        assertEquals(ColorMath.hex(29), store.load().saved().getLast());
    }

    @Test
    void aFileThatCannotBeReadDoesNotStopThePicker() throws IOException {
        var file = Files.writeString(dir.resolve("colors.json"), "{ not json");

        var store = new ColorStore(file);
        assertEquals(List.of(), store.load().recent());
        store.used("#123456");

        assertEquals(List.of("#123456"), new ColorStore(file).load().recent());
        assertTrue(Files.exists(dir.resolve("colors.json.broken-1")));
    }

    @Test
    void whatIsNotAColorIsLeftOut() throws IOException {
        var file = Files.writeString(dir.resolve("colors.json"),
                "{\"saved\":[\"#ABCDEF\",\"red\",null],\"recent\":null}");

        var colors = new ColorStore(file).load();

        assertEquals(List.of("#ABCDEF"), colors.saved());
        assertEquals(List.of(), colors.recent());
    }
}
