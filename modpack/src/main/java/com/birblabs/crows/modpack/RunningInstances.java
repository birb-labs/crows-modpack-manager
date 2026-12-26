package com.birblabs.crows.modpack;

import com.birblabs.crows.core.Os;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class RunningInstances {
    private RunningInstances() {
    }

    // The game runs inside its own folder. Windows has no such view, but refuses to move files in use.
    public static boolean running(Instance instance) {
        if (Os.current() != Os.LINUX) {
            return false;
        }
        try {
            var game = instance.gameDir().toRealPath();
            var self = ProcessHandle.current().pid();
            return ProcessHandle.allProcesses()
                    .anyMatch(process -> process.pid() != self && game.equals(workingFolder(process.pid())));
        } catch (IOException e) {
            return false;
        }
    }

    private static Path workingFolder(long pid) {
        try {
            return Files.readSymbolicLink(Path.of("/proc", Long.toString(pid), "cwd"));
        } catch (IOException | SecurityException e) {
            return null;
        }
    }
}
