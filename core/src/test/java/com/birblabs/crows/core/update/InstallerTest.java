package com.birblabs.crows.core.update;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.birblabs.crows.core.DataDirs;
import com.birblabs.crows.core.Os;
import com.birblabs.crows.core.State;
import com.birblabs.crows.core.Version;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class InstallerTest {
    private final TestReleases releases = new TestReleases();
    private DataDirs dirs;
    private Installer installer;

    @BeforeEach
    void setUp(@TempDir Path root) {
        dirs = new DataDirs(root);
        installer = new Installer(dirs, releases, Os.LINUX, releases.keys.getPublic());
    }

    private Manifest installed(String version) throws IOException {
        var manifest = releases.publish(version);
        installer.install(manifest, (done, total) -> { });
        return manifest;
    }

    @Test
    void installs_only_files_for_the_current_os() throws IOException {
        var progress = new ArrayList<List<Long>>();
        var manifest = releases.publish("1.0.0");
        installer.install(manifest, (done, total) -> progress.add(List.of(done, total)));
        var dir = dirs.version(manifest.version());
        assertEquals("app 1.0.0", Files.readString(dir.resolve("crows-app.jar")));
        assertEquals("linux 1.0.0", Files.readString(dir.resolve("lib/javafx-base.jar")));
        assertTrue(installer.isIntact(manifest.version()));
        assertEquals(progress.getLast().get(1), progress.getLast().get(0));
    }

    @Test
    void truncated_download_leaves_nothing_installed() {
        var manifest = releases.publish("1.0.0");
        releases.put(manifest.files().getFirst().url(), "app".getBytes());
        assertThrows(IOException.class, () -> installer.install(manifest, (done, total) -> { }));
        assertFalse(Files.exists(dirs.version(manifest.version())));
        assertFalse(Files.exists(dirs.versions().resolve("1.0.0.partial")));
    }

    @Test
    void wrong_hash_or_extra_bytes_are_rejected() {
        var manifest = releases.publish("1.0.0");
        var url = manifest.files().getFirst().url();
        releases.put(url, "app 6.6.6".getBytes());
        assertThrows(IOException.class, () -> installer.install(manifest, (done, total) -> { }));
        releases.put(url, "app 1.0.0 and more".getBytes());
        assertThrows(IOException.class, () -> installer.install(manifest, (done, total) -> { }));
        assertFalse(installer.isIntact(manifest.version()));
    }

    @Test
    void modified_or_deleted_file_is_not_intact() throws IOException {
        var manifest = installed("1.0.0");
        var jar = dirs.version(manifest.version()).resolve("crows-app.jar");
        Files.writeString(jar, "app 6.6.6");
        assertFalse(installer.isIntact(manifest.version()));
        Files.delete(jar);
        assertFalse(installer.isIntact(manifest.version()));
    }

    @Test
    void edited_stored_manifest_is_not_intact() throws IOException {
        var manifest = installed("1.0.0");
        var stored = dirs.version(manifest.version()).resolve("manifest.txt");
        Files.writeString(stored, Files.readString(stored).replace("Nota", "Note"));
        assertFalse(installer.isIntact(manifest.version()));
        assertFalse(installer.isIntact(Version.parse("9.9.9")));
    }

    @Test
    void reinstall_replaces_a_damaged_version() throws IOException {
        var manifest = installed("1.0.0");
        Files.delete(dirs.version(manifest.version()).resolve("crows-app.jar"));
        installer.install(manifest, (done, total) -> { });
        assertTrue(installer.isIntact(manifest.version()));
    }

    @Test
    void reads_the_manifest_of_an_installed_version() throws IOException {
        var manifest = installed("1.0.0");
        assertEquals(java.util.Optional.of(manifest), installer.installed(manifest.version()));
        assertTrue(installer.installed(Version.parse("9.9.9")).isEmpty());
    }

    @Test
    void prune_keeps_current_previous_and_staged() throws IOException {
        for (var version : List.of("1.0.0", "1.1.0", "1.2.0", "1.3.0")) {
            installed(version);
        }
        Files.createDirectories(dirs.versions().resolve("0.1.0.partial/lib"));
        installer.prune(State.empty()
                .withCurrent(Version.parse("1.2.0"))
                .withPrevious(Version.parse("1.1.0"))
                .withStaged(Version.parse("1.3.0")));
        try (var remaining = Files.list(dirs.versions())) {
            assertEquals(List.of("1.1.0", "1.2.0", "1.3.0"),
                    remaining.map(path -> path.getFileName().toString()).sorted().toList());
        }
    }
}
