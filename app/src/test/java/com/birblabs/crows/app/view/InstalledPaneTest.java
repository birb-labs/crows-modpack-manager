package com.birblabs.crows.app.view;

import static com.birblabs.crows.modpack.ModRecord.Source.CURSEFORGE;
import static com.birblabs.crows.modpack.ModRecord.Source.MODRINTH;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.birblabs.crows.modpack.Installed;
import com.birblabs.crows.modpack.ModRecord;
import com.birblabs.crows.modpack.ProjectRef;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class InstalledPaneTest {
    @Test
    void anEmptyListSaysWhy() {
        assertEquals("modpacks.loading", InstalledPane.emptyKey(true, 0));
        assertEquals("modpacks.empty", InstalledPane.emptyKey(false, 0));
        assertEquals("modpacks.no_match", InstalledPane.emptyKey(false, 3));
    }

    @TempDir
    Path dir;

    @Test
    void badgesNameEverySiteTheModIsOn() throws IOException {
        var file = Files.writeString(dir.resolve("a.pw.toml"),
                "filename = 'a.jar'\n[update.curseforge]\nproject-id = 1\nfile-id = 2\n");
        var recorded = new Installed(dir.resolve("a.jar"), true, false, ModRecord.read(file), Optional.empty());
        var bare = new Installed(dir.resolve("b.jar"), true, false, Optional.empty(), Optional.empty());

        assertEquals(List.of(CURSEFORGE), InstalledPane.badges(recorded, null));
        assertEquals(List.of(MODRINTH, CURSEFORGE), InstalledPane.badges(recorded, new ProjectRef(MODRINTH, "a")));
        assertEquals(List.of(), InstalledPane.badges(bare, null));
    }
}
