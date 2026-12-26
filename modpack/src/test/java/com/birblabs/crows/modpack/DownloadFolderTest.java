package com.birblabs.crows.modpack;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.birblabs.crows.core.Os;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DownloadFolderTest {
    @TempDir
    Path dir;

    private Path write(String name, String content) throws IOException {
        var file = dir.resolve(name);
        Files.createDirectories(file.getParent());
        return Files.writeString(file, content, StandardCharsets.UTF_8);
    }

    private FileRef wanted(String content) throws IOException {
        var sum = Sums.of(write("expected/file", content), "sha1");
        return new FileRef("", "mod.jar", "sha1", sum, content.length());
    }

    @Test
    void locatesDownloads() throws IOException {
        var home = dir.resolve("home");

        assertEquals(home.resolve("Downloads"), DownloadFolder.locate(Map.of(), Os.LINUX, home));

        write("home/.config/user-dirs.dirs", "# comment\nXDG_DOWNLOAD_DIR=\"$HOME/Transfer\u00eancias\"\n");
        assertEquals(home.resolve("Transfer\u00eancias"), DownloadFolder.locate(Map.of(), Os.LINUX, home));

        var elsewhere = dir.resolve("elsewhere");
        write("config/user-dirs.dirs", "XDG_DOWNLOAD_DIR=\"" + elsewhere + "\"\n");
        assertEquals(elsewhere, DownloadFolder.locate(
                Map.of("XDG_CONFIG_HOME", dir.resolve("config").toString()), Os.LINUX, home));

        write("home/.config/user-dirs.dirs", "XDG_DOWNLOAD_DIR=\"$HOME/\"\n");
        assertEquals(home.resolve("Downloads"), DownloadFolder.locate(Map.of(), Os.LINUX, home));

        var profile = dir.resolve("profile");
        assertEquals(profile.resolve("Downloads"),
                DownloadFolder.locate(Map.of("USERPROFILE", profile.toString()), Os.WINDOWS, home));
        assertEquals(home.resolve("Downloads"), DownloadFolder.locate(Map.of(), Os.WINDOWS, home));
    }

    @Test
    void findsByContentNotName() throws IOException {
        var wanted = wanted("the right bytes");
        var missing = wanted("never downloaded");
        var renamed = write("downloads/name (1).jar", "the right bytes");
        write("downloads/other.jar", "the wrong bytes");
        write("downloads/mod.jar", "the right");
        Files.createDirectories(dir.resolve("downloads/folder.jar"));

        var found = DownloadFolder.find(DownloadFolder.list(dir.resolve("downloads")), List.of(wanted, missing));

        assertEquals(Map.of(wanted, renamed), found);
    }

    @Test
    void ignoresDownloadsStillArriving() throws IOException {
        var wanted = wanted("the right bytes");
        write("downloads/mod.jar.part", "the right bytes");
        write("downloads/mod.jar.crdownload", "the right bytes");

        assertEquals(Map.of(), DownloadFolder.find(DownloadFolder.list(dir.resolve("downloads")), List.of(wanted)));
    }

    @Test
    void aMissingFolderHasNothing() {
        assertEquals(List.of(), DownloadFolder.list(dir.resolve("nowhere")));
    }


    @Test
    void findsAFileWithoutASumByNameAndSize() throws IOException {
        var wanted = new FileRef("", "Pack 1.0.zip", "sha1", "", 5);
        write("downloads/other.zip", "12345");
        write("downloads/short/Pack 1.0.zip", "123");
        var again = write("downloads/Pack 1.0 (1).zip", "12345");

        var found = DownloadFolder.find(DownloadFolder.list(dir.resolve("downloads")), List.of(wanted));

        assertEquals(Map.of(wanted, again), found);
    }
}
