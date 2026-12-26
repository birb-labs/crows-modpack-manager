package com.birblabs.crows.modpack;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

class RunningInstancesTest {
    @TempDir
    Path dir;

    @Test
    @EnabledOnOs(OS.LINUX)
    void seesAProcessInsideTheInstance() throws IOException, InterruptedException {
        var instance = new Instance(dir, "A", "default", "1.20.1", Optional.empty(), "");
        Files.createDirectories(instance.gameDir());
        assertFalse(RunningInstances.running(instance));

        var process = new ProcessBuilder("sleep", "30").directory(instance.gameDir().toFile()).start();
        try {
            assertTrue(RunningInstances.running(instance));
        } finally {
            process.destroy();
            process.waitFor();
        }
    }
}
