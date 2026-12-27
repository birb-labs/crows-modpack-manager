package com.birblabs.crows.modpack;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** What the game left behind the last time it failed. */
public final class Crashes {
    public enum Source { REPORT, JVM, LOG }

    /** The flags tell whether what was read may no longer describe the instance. */
    public record Evidence(Path file, Source source, Instant when, String text, boolean modsChanged, boolean ranAgain) {}

    private static final int LIMIT = 2 << 20;
    // The log is closed a little after the report of the same failure.
    private static final Duration SAME_RUN = Duration.ofMinutes(2);
    private static final Pattern FAILURE = Pattern.compile("/FATAL]|---- Minecraft Crash Report ----"
            + "|Incompatible mods? (found|set)!|Missing or unsupported mandatory dependencies"
            + "|java\\.lang\\.OutOfMemoryError|UnsupportedClassVersionError|Mixin apply .{0,200}failed"
            + "|Unreported exception thrown|Failed to start Minecraft");

    private record Found(Path file, Source source, Instant when) {}

    private Crashes() {
    }

    public static Optional<Evidence> latest(Instance instance) {
        var game = instance.gameDir();
        var reports = new ArrayList<Found>();
        list(game.resolve("crash-reports"), "crash-.*\\.txt").forEach(file -> found(file, Source.REPORT)
                .ifPresent(reports::add));
        list(game, "hs_err_pid\\d+\\.log").forEach(file -> found(file, Source.JVM).ifPresent(reports::add));
        var report = reports.stream().max(Comparator.comparing(Found::when));
        var log = found(game.resolve("logs").resolve("latest.log"), Source.LOG);
        var later = log.filter(found -> report.isEmpty()
                || found.when().isAfter(report.get().when().plus(SAME_RUN)));
        var failed = later.map(found -> read(found)).filter(text -> FAILURE.matcher(text).find());
        if (failed.isPresent()) {
            return Optional.of(evidence(instance, later.get(), failed.get(), false));
        }
        var ranAgain = later.isPresent();
        return report.map(found -> evidence(instance, found, read(found), ranAgain));
    }

    private static Evidence evidence(Instance instance, Found found, String text, boolean ranAgain) {
        return new Evidence(found.file(), found.source(), found.when(), text,
                changedSince(instance.folder(ContentKind.MOD), found.when()), ranAgain);
    }

    private static List<Path> list(Path folder, String name) {
        try (var files = Files.list(folder)) {
            return files.filter(file -> file.getFileName().toString().matches(name)).toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    private static Optional<Found> found(Path file, Source source) {
        try {
            return Files.isRegularFile(file)
                    ? Optional.of(new Found(file, source, Files.getLastModifiedTime(file).toInstant()))
                    : Optional.empty();
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    // A log ends with what went wrong; a report and a Java error begin with it.
    private static String read(Found found) {
        try (var channel = Files.newByteChannel(found.file())) {
            var length = (int) Math.min(channel.size(), LIMIT);
            if (found.source() == Source.LOG) {
                channel.position(channel.size() - length);
            }
            var buffer = ByteBuffer.allocate(length);
            while (buffer.hasRemaining() && channel.read(buffer) >= 0) {
                // Read until full or at the end.
            }
            return new String(buffer.array(), 0, buffer.position(), StandardCharsets.UTF_8).replace("\r\n", "\n");
        } catch (IOException e) {
            return "";
        }
    }

    // Adding, removing and renaming a mod touch the folder; replacing one in place touches the file.
    private static boolean changedSince(Path mods, Instant when) {
        try (var files = Files.list(mods)) {
            return Stream.concat(Stream.of(mods), files).anyMatch(file -> {
                try {
                    return Files.getLastModifiedTime(file).toInstant().isAfter(when);
                } catch (IOException e) {
                    return false;
                }
            });
        } catch (IOException e) {
            return false;
        }
    }
}
