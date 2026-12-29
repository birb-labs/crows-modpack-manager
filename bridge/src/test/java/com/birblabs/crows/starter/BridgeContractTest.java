package com.birblabs.crows.starter;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.birblabs.crows.core.DataDirs;
import com.birblabs.crows.core.Os;
import com.birblabs.crows.core.Version;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

@EnabledOnOs(OS.LINUX)
class BridgeContractTest {
    private static final Version VERSION = Version.parse("0.5.0-alpha.1");

    @TempDir
    Path dir;

    private final AtomicBoolean ready = new AtomicBoolean();

    private StarterFlow.Outcome start(String script) throws IOException, InterruptedException {
        var dirs = new DataDirs(dir);
        var folder = dirs.version(VERSION);
        Files.createDirectories(folder.resolve("native"));
        Files.copy(Path.of(System.getProperty("crows.bridgeJar")), folder.resolve("crows-app.jar"));
        Files.writeString(folder.resolve("native").resolve("crows"), "#!/bin/sh\n" + script);
        var runner = new AppRunner(dirs, Os.LINUX, false, "com.birblabs.crows.app.AppMain", Duration.ofSeconds(30));
        return runner.run(VERSION, () -> ready.set(true));
    }

    @Test
    void a_normal_close_is_a_close() throws Exception {
        assertEquals(StarterFlow.Outcome.CLOSED, start("[ \"$1\" = --probe ] && exit 0\necho CROWS_READY\n"));
        assertEquals(true, ready.get());
    }

    @Test
    void an_exit_with_an_error_after_the_window_is_a_crash() throws Exception {
        assertEquals(StarterFlow.Outcome.CRASHED,
                start("[ \"$1\" = --probe ] && exit 0\necho CROWS_READY\nexit 1\n"));
    }

    @Test
    void an_exit_before_the_window_is_a_failed_start() throws Exception {
        assertEquals(StarterFlow.Outcome.FAILED_TO_START, start("exit 1\n"));
        assertEquals(false, ready.get());
    }

    @Test
    void a_missing_library_does_not_fail_the_version() throws Exception {
        assertEquals(StarterFlow.Outcome.CLOSED,
                start("echo 'libwebkit2gtk-4.1.so.0: cannot open shared object file'\nexit 127\n"));
        assertEquals(true, ready.get());
    }
}
