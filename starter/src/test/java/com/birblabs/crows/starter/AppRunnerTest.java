package com.birblabs.crows.starter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.birblabs.crows.core.DataDirs;
import com.birblabs.crows.core.Os;
import com.birblabs.crows.core.Version;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AppRunnerTest {
    private static final Version VERSION = Version.parse("1.0.0");
    private DataDirs dirs;

    @BeforeEach
    void installFakeApp(@TempDir Path root) throws IOException {
        dirs = new DataDirs(root.resolve("Crow's Dados ção"));
        Files.createDirectories(dirs.version(VERSION));
        try (var jar = new JarOutputStream(Files.newOutputStream(dirs.version(VERSION).resolve("crows-app.jar")))) {
            for (var type : List.of(FakeApp.class, CrashingApp.class, HangingApp.class, SlowApp.class)) {
                var name = type.getName().replace('.', '/') + ".class";
                try (var bytes = type.getClassLoader().getResourceAsStream(name)) {
                    jar.putNextEntry(new JarEntry(name));
                    bytes.transferTo(jar);
                }
            }
        }
    }

    private AppRunner runner(Class<?> main) {
        return new AppRunner(dirs, Os.current(), false, main.getName(), Duration.ofSeconds(3));
    }

    private String log() throws IOException {
        return Files.readString(dirs.logs().resolve("crows.log"));
    }

    @Test
    void runs_from_a_path_with_spaces_accents_and_apostrophe() throws Exception {
        var ready = new AtomicInteger();
        assertEquals(StarterFlow.Outcome.CLOSED, runner(FakeApp.class).run(VERSION, ready::incrementAndGet));
        assertEquals(1, ready.get());
        assertTrue(log().contains("version 1.0.0"));
    }

    @Test
    void reports_an_app_that_dies_before_showing_its_window() throws Exception {
        var runner = new AppRunner(dirs, Os.current(), false, "missing.Main", Duration.ofSeconds(3));
        assertEquals(StarterFlow.Outcome.FAILED_TO_START, runner.run(VERSION, () -> { }));
    }

    @Test
    void keeps_accents_in_the_log() throws Exception {
        runner(FakeApp.class).run(VERSION, () -> { });
        assertTrue(log().contains("acentuação"));
    }

    @Test
    void puts_javafx_on_the_module_path() {
        var command = new AppRunner(dirs, Os.LINUX).command(VERSION);
        var modulePath = command.indexOf("--module-path");
        assertEquals(dirs.version(VERSION).resolve("lib").toString(), command.get(modulePath + 1));
        assertEquals("ALL-MODULE-PATH", command.get(command.indexOf("--add-modules") + 1));
        assertEquals("com.birblabs.crows.app.AppMain", command.getLast());
    }

    @Test
    void reports_a_crash_after_the_window_opened() throws Exception {
        assertEquals(StarterFlow.Outcome.CRASHED, runner(CrashingApp.class).run(VERSION, () -> { }));
    }

    @Test
    void stops_an_app_that_never_shows_its_window() {
        assertTimeoutPreemptively(Duration.ofSeconds(20), () -> assertEquals(
                StarterFlow.Outcome.FAILED_TO_START, runner(HangingApp.class).run(VERSION, () -> { })));
    }

    @Test
    void a_failure_while_recording_readiness_does_not_kill_the_app() throws Exception {
        var outcome = runner(SlowApp.class).run(VERSION, () -> {
            throw new UncheckedIOException(new IOException("state file locked"));
        });
        assertEquals(StarterFlow.Outcome.CLOSED, outcome);
        assertTrue(log().contains("still running"));
        assertTrue(log().contains("state file locked"));
    }

    @Test
    void keeps_the_log_of_earlier_launches() throws Exception {
        runner(FakeApp.class).run(VERSION, () -> { });
        runner(FakeApp.class).run(VERSION, () -> { });
        assertEquals(2, log().lines().filter("version 1.0.0"::equals).count());
    }
}
