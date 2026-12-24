package com.birblabs.crows.starter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.birblabs.crows.core.DataDirs;
import com.birblabs.crows.core.Os;
import com.birblabs.crows.core.Version;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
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
        var name = FakeApp.class.getName().replace('.', '/') + ".class";
        try (var jar = new JarOutputStream(Files.newOutputStream(dirs.version(VERSION).resolve("crows-app.jar")));
                var bytes = FakeApp.class.getClassLoader().getResourceAsStream(name)) {
            jar.putNextEntry(new JarEntry(name));
            bytes.transferTo(jar);
        }
    }

    @Test
    void runs_from_a_path_with_spaces_accents_and_apostrophe() throws Exception {
        var ready = new AtomicInteger();
        var runner = new AppRunner(dirs, Os.current(), List.of(), FakeApp.class.getName());
        assertTrue(runner.run(VERSION, ready::incrementAndGet));
        assertEquals(1, ready.get());
        assertTrue(Files.readString(dirs.logs().resolve("crows.log")).contains("version 1.0.0"));
    }

    @Test
    void reports_an_app_that_dies_before_showing_its_window() throws Exception {
        var runner = new AppRunner(dirs, Os.current(), List.of(), "missing.Main");
        assertFalse(runner.run(VERSION, () -> { }));
    }

    @Test
    void puts_javafx_on_the_module_path() {
        var command = new AppRunner(dirs, Os.LINUX).command(VERSION);
        var modulePath = command.indexOf("--module-path");
        assertEquals(dirs.version(VERSION).resolve("lib").toString(), command.get(modulePath + 1));
        assertEquals("com.birblabs.crows.app.AppMain", command.getLast());
    }
}
