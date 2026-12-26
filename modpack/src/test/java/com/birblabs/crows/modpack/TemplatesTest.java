package com.birblabs.crows.modpack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class TemplatesTest {
    private static int size(String minecraft, Loader loader) {
        return Templates.find(minecraft, Optional.ofNullable(loader)).map(found -> found.mods().size()).orElse(0);
    }

    @Test
    void theOldVersionsHaveTheirOwnLists() {
        assertEquals(2, size("1.5.2", Loader.FORGE));
        assertEquals(8, size("1.7.10", Loader.FORGE));
        assertEquals(11, size("1.12.2", Loader.FORGE));
        assertEquals(Templates.find("1.12.1", Optional.of(Loader.FORGE)),
                Templates.find("1.12.2", Optional.of(Loader.FORGE)));
    }

    @Test
    void theListsFromAVersionOnCoverWhatCameLater() {
        assertEquals(17, size("1.20.1", Loader.FABRIC));
        assertEquals(17, size("1.21.4", Loader.FABRIC));
        assertEquals(17, size("26.1", Loader.FABRIC));
        assertEquals(14, size("1.20.4", Loader.NEOFORGE));
        assertEquals(13, size("1.20.1", Loader.FORGE));
    }

    @Test
    void otherVersionsAndLoadersHaveNone() {
        for (var minecraft : List.of("1.20", "1.19.4", "25w14a", "1.21.4-rc1", "")) {
            assertEquals(0, size(minecraft, Loader.FABRIC), minecraft);
        }
        assertEquals(0, size("1.20.1", Loader.NEOFORGE));
        assertEquals(0, size("1.21.1", Loader.FORGE));
        assertEquals(0, size("1.21.1", Loader.QUILT));
        assertEquals(0, size("1.21.1", null));
    }

    @Test
    void noModIsListedTwice() {
        var all = List.of(Templates.find("1.7.10", Optional.of(Loader.FORGE)),
                Templates.find("1.12.2", Optional.of(Loader.FORGE)),
                Templates.find("1.20.1", Optional.of(Loader.FORGE)),
                Templates.find("1.20.1", Optional.of(Loader.FABRIC)),
                Templates.find("1.21.1", Optional.of(Loader.NEOFORGE)));
        for (var found : all) {
            var mods = found.orElseThrow().mods();
            assertTrue(mods.stream().map(ModCollection.Entry::ref).distinct().count() == mods.size());
        }
    }
}
