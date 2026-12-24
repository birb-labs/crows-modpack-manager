package com.birblabs.crows.starter;

import com.birblabs.crows.core.DataDirs;
import com.birblabs.crows.core.Os;
import com.birblabs.crows.core.Protocol;
import com.birblabs.crows.core.Version;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class AppRunner implements StarterFlow.Launcher {
    private final DataDirs dirs;
    private final Os os;
    private final List<String> modules;
    private final String mainClass;

    public AppRunner(DataDirs dirs, Os os) {
        this(dirs, os, List.of("javafx.controls"), "com.birblabs.crows.app.AppMain");
    }

    AppRunner(DataDirs dirs, Os os, List<String> modules, String mainClass) {
        this.dirs = dirs;
        this.os = os;
        this.modules = modules;
        this.mainClass = mainClass;
    }

    List<String> command(Version version) {
        var directory = dirs.version(version);
        var command = new ArrayList<String>();
        command.add(Path.of(System.getProperty("java.home"), "bin", os == Os.WINDOWS ? "java.exe" : "java")
                .toString());
        if (!modules.isEmpty()) {
            command.addAll(List.of("--module-path", directory.resolve("lib").toString(),
                    "--add-modules", String.join(",", modules)));
        }
        command.add("-D" + Protocol.PARENT_PID + "=" + ProcessHandle.current().pid());
        command.add("-D" + Protocol.VERSION + "=" + version);
        command.addAll(List.of("-cp", directory.resolve("crows-app.jar").toString(), mainClass));
        return command;
    }

    @Override
    public boolean run(Version version, Runnable onReady) throws IOException, InterruptedException {
        Files.createDirectories(dirs.logs());
        var process = new ProcessBuilder(command(version)).redirectErrorStream(true).start();
        var stopChild = new Thread(process::destroy);
        Runtime.getRuntime().addShutdownHook(stopChild);
        var ready = false;
        try (var output = new BufferedReader(new InputStreamReader(process.getInputStream(), Charset.defaultCharset()));
                var log = new PrintWriter(
                        Files.newBufferedWriter(dirs.logs().resolve("crows.log"), StandardCharsets.UTF_8), true)) {
            for (String line; (line = output.readLine()) != null; ) {
                System.out.println(line);
                log.println(line);
                if (!ready && line.equals(Protocol.READY)) {
                    ready = true;
                    onReady.run();
                }
            }
            process.waitFor();
        } finally {
            process.destroy();
            Runtime.getRuntime().removeShutdownHook(stopChild);
        }
        return ready;
    }
}
