package com.birblabs.crows.app.view;

import static com.birblabs.crows.app.view.RowAction.CHANGE_VERSION;
import static com.birblabs.crows.app.view.RowAction.LOCK;
import static com.birblabs.crows.app.view.RowAction.PAGE;
import static com.birblabs.crows.app.view.RowAction.REMOVE;
import static com.birblabs.crows.app.view.RowAction.TOGGLE;
import static com.birblabs.crows.app.view.RowAction.UNLOCK;
import static com.birblabs.crows.app.view.RowAction.UPDATE;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.birblabs.crows.modpack.Installed;
import com.birblabs.crows.modpack.ModRecord;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RowActionsTest {
    @TempDir
    Path dir;

    private Installed installed(String update, boolean directory) throws IOException {
        Optional<ModRecord> record = Optional.empty();
        if (update != null) {
            var file = Files.writeString(dir.resolve("a.pw.toml"), "filename = 'a.jar'\n" + update);
            record = ModRecord.read(file);
        }
        return new Installed(dir.resolve("a.jar"), true, directory, record, Optional.empty());
    }

    @Test
    void modrinthGetsEverythingThatApplies() throws IOException {
        var mod = installed("[update.modrinth]\nmod-id = 'a'\nversion = '1'\n", false);

        assertEquals(List.of(PAGE, CHANGE_VERSION, UPDATE, LOCK, REMOVE, TOGGLE), RowActions.of(mod, true));
        assertEquals(List.of(PAGE, CHANGE_VERSION, LOCK, REMOVE, TOGGLE), RowActions.of(mod, false));
        mod.record().orElseThrow().setLocked(true);
        assertEquals(List.of(PAGE, CHANGE_VERSION, UNLOCK, REMOVE, TOGGLE), RowActions.of(mod, true));
    }

    @Test
    void curseForgeModsGetTheSameActions() throws IOException {
        var mod = installed("[update.curseforge]\nproject-id = 1\nfile-id = 2\n", false);

        assertEquals(List.of(PAGE, CHANGE_VERSION, UPDATE, LOCK, REMOVE, TOGGLE), RowActions.of(mod, true));
        assertEquals(List.of(PAGE, CHANGE_VERSION, LOCK, REMOVE, TOGGLE), RowActions.of(mod, false));
    }

    @Test
    void aFileWithoutARecordCanOnlyBeRemovedOrDisabled() throws IOException {
        assertEquals(List.of(REMOVE, TOGGLE), RowActions.of(installed(null, false), false));
    }

    @Test
    void foldersCanOnlyBeRemoved() throws IOException {
        assertEquals(List.of(REMOVE), RowActions.of(installed(null, true), false));
    }
}
