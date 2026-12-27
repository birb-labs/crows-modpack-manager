package com.birblabs.crows.modpack;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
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
    private static final Pattern FAILURE = Pattern.compile("---- Minecraft Crash Report ----"
            + "|Incompatible mods? (found|set)!|Incompatibilities between mods|Missing or unsupported mandatory "
            + "dependencies|Error during pre-loading phase|Failed to create mod instance|Failed to wait for future"
            + "|(Unr|R)eported exception thrown|Failed to start Minecraft|java\\.lang\\.OutOfMemoryError"
            + "|UnsupportedClassVersionError");
    // Runs that go well log these too, so they only count when the game did not close normally.
    private static final Pattern DOUBTFUL = Pattern.compile("/FATAL]|Mixin apply .{0,200}failed");
    private static final Pattern HARMLESS = Pattern.compile("/WARN]|\\[TrustManager/]");
    private static final Pattern LINE_TIME =
            Pattern.compile("^\\[[^\\]\n]*?([01]\\d|2[0-3]):([0-5]\\d):([0-5]\\d)");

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
                || found.when().isAfter(report.get().when().plus(SAME_RUN))
                || found.when().isAfter(report.get().when()) && startedAfter(found.file(), report.get().when()));
        var text = later.map(Crashes::read).orElse("");
        // A log that names the report is of the same run, however long the error screen stayed open.
        var ranAgain = later.isPresent()
                && report.filter(found -> text.contains(found.file().getFileName().toString())).isEmpty();
        if (ranAgain && failureStart(text) >= 0) {
            return Optional.of(evidence(instance, later.get(), text, false));
        }
        return report.map(found -> evidence(instance, found, read(found), ranAgain));
    }

    // Log lines carry only the time of day, which is enough to tell a run that began just after the crash.
    private static boolean startedAfter(Path log, Instant crash) {
        try (var in = Files.newInputStream(log)) {
            var time = LINE_TIME.matcher(new String(in.readNBytes(200), StandardCharsets.UTF_8));
            if (!time.find()) {
                return false;
            }
            var start = LocalTime.of(Integer.parseInt(time.group(1)), Integer.parseInt(time.group(2)),
                    Integer.parseInt(time.group(3)));
            var after = Math.floorMod(Duration.between(LocalTime.ofInstant(crash, ZoneId.systemDefault()), start)
                    .toSeconds(), Duration.ofDays(1).toSeconds());
            return after > 0 && after <= SAME_RUN.toSeconds();
        } catch (IOException e) {
            return false;
        }
    }

    /** Where the first line telling of a failure starts, or -1 when the log shows none. */
    static int failureStart(String log) {
        var stopped = log.lastIndexOf("]: Stopping!");
        var start = 0;
        while (start < log.length()) {
            var end = log.indexOf('\n', start);
            end = end < 0 ? log.length() : end;
            var line = log.substring(start, end);
            if (!line.contains("[CHAT]") && (FAILURE.matcher(line).find()
                    || start > stopped && DOUBTFUL.matcher(line).find() && !HARMLESS.matcher(line).find())) {
                return start;
            }
            start = end + 1;
        }
        return -1;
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
