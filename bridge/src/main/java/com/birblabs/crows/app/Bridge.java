package com.birblabs.crows.app;

import com.birblabs.crows.core.Messages;
import com.birblabs.crows.core.Os;
import com.birblabs.crows.core.Protocol;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

final class Bridge {
    private final Path folder;
    private final Map<String, String> env;
    private final Os os;
    private final List<String> arguments;
    private final Messages messages;
    private final Consumer<String> notice;
    private final PrintStream out;

    Bridge(Path folder, Map<String, String> env, Os os, List<String> arguments, Messages messages,
            Consumer<String> notice, PrintStream out) {
        this.folder = folder;
        this.env = env;
        this.os = os;
        this.arguments = arguments;
        this.messages = messages;
        this.notice = notice;
        this.out = out;
    }

    int run() throws IOException, InterruptedException {
        if (!env.getOrDefault("FLATPAK_ID", "").isBlank()) {
            return block("bridge.flatpak");
        }
        var binary = folder.resolve("native").resolve(os == Os.WINDOWS ? "crows.exe" : "crows");
        binary.toFile().setExecutable(true);
        return switch (probe(binary)) {
            case NO_WEBKIT -> block("bridge.webkit");
            case NO_WEBVIEW2 -> block("bridge.webview2");
            case OK, OTHER -> launch(binary);
        };
    }

    // Reported as ready, so the starter does not mark the version as broken.
    private int block(String message) {
        out.println(Protocol.READY);
        out.flush();
        notice.accept(messages.get(message));
        return 0;
    }

    private Probe probe(Path binary) throws IOException, InterruptedException {
        var output = Files.createTempFile("crows-probe", ".log");
        try {
            var process = new ProcessBuilder(binary.toString(), "--probe")
                    .redirectErrorStream(true)
                    .redirectOutput(output.toFile())
                    .start();
            if (!process.waitFor(20, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                return Probe.OTHER;
            }
            var said = new String(Files.readAllBytes(output), StandardCharsets.UTF_8);
            return Probe.classify(process.exitValue(), said, os == Os.WINDOWS);
        } finally {
            Files.deleteIfExists(output);
        }
    }

    private int launch(Path binary) throws IOException, InterruptedException {
        var command = new ArrayList<String>();
        command.add(binary.toString());
        command.addAll(arguments);
        var process = new ProcessBuilder(command).inheritIO().start();
        var stop = new Thread(() -> stop(process));
        Runtime.getRuntime().addShutdownHook(stop);
        try {
            return process.waitFor();
        } finally {
            try {
                Runtime.getRuntime().removeShutdownHook(stop);
            } catch (IllegalStateException e) {
                // Already shutting down, the hook is the one running.
            }
        }
    }

    private static void stop(Process process) {
        process.destroy();
        try {
            if (!process.waitFor(5, TimeUnit.SECONDS)) {
                process.destroyForcibly();
            }
        } catch (InterruptedException e) {
            process.destroyForcibly();
        }
    }
}
