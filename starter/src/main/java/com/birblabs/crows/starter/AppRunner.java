package com.birblabs.crows.starter;

import com.birblabs.crows.core.DataDirs;
import com.birblabs.crows.core.Os;
import com.birblabs.crows.core.Protocol;
import com.birblabs.crows.core.Version;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

public final class AppRunner implements StarterFlow.Launcher {
    private final DataDirs dirs;
    private final Os os;
    private final boolean modular;
    private final String mainClass;
    private final Duration readyTimeout;

    public AppRunner(DataDirs dirs, Os os) {
        this(dirs, os, true, "com.birblabs.crows.app.AppMain", Duration.ofMinutes(3));
    }

    AppRunner(DataDirs dirs, Os os, boolean modular, String mainClass, Duration readyTimeout) {
        this.dirs = dirs;
        this.os = os;
        this.modular = modular;
        this.mainClass = mainClass;
        this.readyTimeout = readyTimeout;
    }

    List<String> command(Version version) {
        var directory = dirs.version(version);
        var command = new ArrayList<String>();
        command.add(Path.of(System.getProperty("java.home"), "bin", os == Os.WINDOWS ? "java.exe" : "java")
                .toString());
        command.add("-Dstdout.encoding=UTF-8");
        command.add("-Dstderr.encoding=UTF-8");
        if (modular) {
            command.addAll(List.of("--module-path", directory.resolve("lib").toString(),
                    "--add-modules", "ALL-MODULE-PATH"));
        }
        command.add("-D" + Protocol.PARENT_PID + "=" + ProcessHandle.current().pid());
        command.add("-D" + Protocol.VERSION + "=" + version);
        command.addAll(List.of("-cp", directory.resolve("crows-app.jar").toString(), mainClass));
        return command;
    }

    @Override
    public StarterFlow.Outcome run(Version version, Runnable onReady) throws IOException, InterruptedException {
        var log = new StarterLog(dirs);
        var process = new ProcessBuilder(command(version)).redirectErrorStream(true).start();
        var stopping = new AtomicBoolean();
        var stopChild = new Thread(() -> {
            stopping.set(true);
            process.destroy();
        });
        Runtime.getRuntime().addShutdownHook(stopChild);
        var ready = new AtomicBoolean();
        var watchdog = Thread.ofVirtual().start(() -> {
            try {
                Thread.sleep(readyTimeout);
                if (!ready.get()) {
                    log.line("No window after " + readyTimeout.toSeconds() + " s, stopping the program");
                    process.toHandle().destroyForcibly();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        int code;
        try (var output = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            for (String line; (line = output.readLine()) != null; ) {
                System.out.println(line);
                log.line(line);
                if (line.equals(Protocol.READY) && ready.compareAndSet(false, true)) {
                    record(onReady, log);
                }
            }
            code = process.waitFor();
        } finally {
            watchdog.interrupt();
            process.destroy();
            if (!stopping.get()) {
                Runtime.getRuntime().removeShutdownHook(stopChild);
            }
        }
        if (stopping.get()) {
            return StarterFlow.Outcome.CLOSED;
        }
        if (!ready.get()) {
            return StarterFlow.Outcome.FAILED_TO_START;
        }
        return code == 0 ? StarterFlow.Outcome.CLOSED : StarterFlow.Outcome.CRASHED;
    }

    private static void record(Runnable onReady, StarterLog log) {
        try {
            onReady.run();
        } catch (RuntimeException e) {
            log.error(e);
        }
    }
}
