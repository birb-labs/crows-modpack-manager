package com.birblabs.crows.core;

import static com.birblabs.crows.core.Os.LINUX;
import static com.birblabs.crows.core.Os.WINDOWS;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;

class DataDirsTest {
    private final Path home = Path.of("/home/u");

    @Test
    void crows_home_wins_then_platform_defaults() {
        assertEquals(Path.of("/x"), DataDirs.resolve(Map.of("CROWS_HOME", "/x"), LINUX, home).root());
        assertEquals(Path.of("/data/crows-modpack-manager"),
                DataDirs.resolve(Map.of("XDG_DATA_HOME", "/data"), LINUX, home).root());
        assertEquals(home.resolve(".local/share/crows-modpack-manager"),
                DataDirs.resolve(Map.of("XDG_DATA_HOME", ""), LINUX, home).root());
        assertEquals(Path.of("/appdata/crows-modpack-manager"),
                DataDirs.resolve(Map.of("APPDATA", "/appdata"), WINDOWS, home).root());
        assertEquals(home.resolve("AppData/Roaming/crows-modpack-manager"),
                DataDirs.resolve(Map.of(), WINDOWS, home).root());
    }

    @Test
    void lays_out_files_below_the_root() {
        var dirs = new DataDirs(Path.of("/r"));
        assertEquals(Path.of("/r/versions/1.0.0"), dirs.version(Version.parse("1.0.0")));
        assertEquals(Path.of("/r/logs"), dirs.logs());
    }
}
