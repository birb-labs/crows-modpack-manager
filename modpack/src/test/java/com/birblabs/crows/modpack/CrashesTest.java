package com.birblabs.crows.modpack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.birblabs.crows.modpack.Crashes.Source;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CrashesTest {
    private static final Instant THEN = Instant.parse("2026-01-10T12:00:00Z");
    private static final String BROKEN = "[12:00:00] [main/FATAL]: Failed to start\njava.lang.RuntimeException: x\n";

    @TempDir
    Path dir;

    private Instance instance() {
        return new Instance(dir, "A", "default", "1.20.1", Optional.of(Loader.FABRIC), "0.15.11");
    }

    private Path game(String path, String text, Duration after) throws IOException {
        var file = dir.resolve("minecraft").resolve(path);
        Files.createDirectories(file.getParent());
        Files.writeString(file, text);
        Files.setLastModifiedTime(file, FileTime.from(THEN.plus(after)));
        return file;
    }

    // Folders made by the test are as new as the run; they are set back to before the crash.
    private void age(String folder) throws IOException {
        Files.setLastModifiedTime(dir.resolve("minecraft").resolve(folder),
                FileTime.from(THEN.minus(Duration.ofDays(1))));
    }

    private Crashes.Evidence latest() {
        return Crashes.latest(instance()).orElseThrow();
    }

    @Test
    void anInstanceThatNeverFailedHasNoEvidence() throws IOException {
        assertTrue(Crashes.latest(instance()).isEmpty());

        game("logs/latest.log", "[12:00:00] [main/ERROR]: Missing texture\n[12:00:01] [main/INFO]: Stopping!\n",
                Duration.ZERO);

        assertTrue(Crashes.latest(instance()).isEmpty());
    }

    @Test
    void aCrashReportIsRead() throws IOException {
        var report = game("crash-reports/crash-2026-01-10_12.00.00-client.txt", "---- Minecraft Crash Report ----\n",
                Duration.ZERO);

        var found = latest();

        assertEquals(report, found.file());
        assertEquals(Source.REPORT, found.source());
        assertEquals(THEN, found.when());
        assertEquals("---- Minecraft Crash Report ----\n", found.text());
        assertFalse(found.modsChanged());
        assertFalse(found.ranAgain());
    }

    @Test
    void theNewestOfTheReportsAndTheJavaErrorsWins() throws IOException {
        game("crash-reports/crash-old.txt", "old", Duration.ZERO);
        var jvm = game("hs_err_pid42.log", "# A fatal error", Duration.ofHours(1));
        game("hs_err_notes.txt", "not one", Duration.ofHours(2));

        assertEquals(jvm, latest().file());
        assertEquals(Source.JVM, latest().source());
    }

    @Test
    void aLogThatShowsAFailureIsEvidence() throws IOException {
        var log = game("logs/latest.log", BROKEN, Duration.ZERO);

        assertEquals(log, latest().file());
        assertEquals(Source.LOG, latest().source());
    }

    @Test
    void theLogOfTheSameCrashDoesNotReplaceItsReport() throws IOException {
        game("crash-reports/crash-a.txt", "report", Duration.ZERO);
        game("logs/latest.log", BROKEN, Duration.ofSeconds(30));

        assertEquals(Source.REPORT, latest().source());
        assertFalse(latest().ranAgain());
    }

    private static String started(Duration after, String format) {
        return "[" + DateTimeFormatter.ofPattern(format, Locale.US).withZone(ZoneId.systemDefault())
                .format(THEN.plus(after)) + "] [main/INFO]: Loading\n";
    }

    @Test
    void aFailureOfARunStartedRightAfterACrashReplacesItsReport() throws IOException {
        game("crash-reports/crash-a.txt", "report", Duration.ZERO);
        game("logs/latest.log", started(Duration.ofSeconds(20), "HH:mm:ss") + BROKEN, Duration.ofSeconds(60));

        assertEquals(Source.LOG, latest().source());
    }

    @Test
    void aGoodRunStartedRightAfterACrashIsTold() throws IOException {
        game("crash-reports/crash-a.txt", "report", Duration.ZERO);
        game("logs/latest.log", started(Duration.ofSeconds(20), "ddMMMyyyy HH:mm:ss.SSS")
                + "[12:00:00] [main/INFO]: Stopping!\n", Duration.ofSeconds(60));

        assertEquals(Source.REPORT, latest().source());
        assertTrue(latest().ranAgain());
    }

    @Test
    void aLaterFailureInTheLogReplacesAnOlderReport() throws IOException {
        game("crash-reports/crash-a.txt", "report", Duration.ZERO);
        game("logs/latest.log", BROKEN, Duration.ofHours(1));

        assertEquals(Source.LOG, latest().source());
    }

    @Test
    void aLaterGoodRunIsTold() throws IOException {
        game("crash-reports/crash-a.txt", "report", Duration.ZERO);
        game("logs/latest.log", "[13:00:00] [main/INFO]: Stopping!\n", Duration.ofHours(1));

        assertEquals(Source.REPORT, latest().source());
        assertTrue(latest().ranAgain());
    }

    @Test
    void modsChangedAfterTheCrashAreTold() throws IOException {
        game("crash-reports/crash-a.txt", "report", Duration.ZERO);
        game("mods/old.jar", "x", Duration.ofDays(-2));
        age("mods");
        assertFalse(latest().modsChanged());

        game("mods/new.jar", "x", Duration.ofMinutes(5));
        age("mods");

        assertTrue(latest().modsChanged());
    }

    @Test
    void aRemovedModCountsAsAChange() throws IOException {
        game("crash-reports/crash-a.txt", "report", Duration.ZERO);
        game("mods/old.jar", "x", Duration.ofDays(-2));
        Files.setLastModifiedTime(dir.resolve("minecraft/mods"), FileTime.from(THEN.plusSeconds(60)));

        assertTrue(latest().modsChanged());
    }

    @Test
    void aHugeLogKeepsItsEnd() throws IOException {
        game("logs/latest.log", "first line\n" + "x".repeat(3 << 20) + "\n" + BROKEN, Duration.ZERO);

        var text = latest().text();

        assertTrue(text.length() <= 2 << 20);
        assertTrue(text.endsWith(BROKEN));
    }

    @Test
    void aHugeReportKeepsItsStart() throws IOException {
        game("crash-reports/crash-a.txt", "first line\n" + "x".repeat(3 << 20), Duration.ZERO);

        var text = latest().text();

        assertTrue(text.length() <= 2 << 20);
        assertTrue(text.startsWith("first line\n"));
    }

    @Test
    void whatAHealthyRunAlsoLogsIsNotAFailure() throws IOException {
        var trust = "[12:00:00] [worker/FATAL] [TrustManager/]: Could not determine mod trust worthiness\n";
        for (var text : java.util.List.of(trust,
                "[12:00:00] [main/WARN]: Mixin apply for mod foo failed foo.mixins.json:A\n",
                "[12:00:00] [main/INFO]: [System] [CHAT] java.lang.OutOfMemoryError\n",
                "[12:00:00] [main/FATAL]: odd\n[12:00:09] [Render thread/INFO] [x/]: Stopping!\n")) {
            game("logs/latest.log", text, Duration.ZERO);

            assertTrue(Crashes.latest(instance()).isEmpty(), text);
        }
    }

    @Test
    void aLoadingErrorCountsThoughTheGameWasClosedNormally() throws IOException {
        game("logs/latest.log", "[12:00:00] [main/FATAL]: Failed to wait for future Mod Construction\n"
                + "[12:00:09] [main/INFO]: Stopping!\n", Duration.ZERO);

        assertEquals(Source.LOG, latest().source());
    }

    @Test
    void theLogThatNamesTheReportBelongsToItHoweverLongTheGameStayedOpen() throws IOException {
        game("crash-reports/crash-a.txt", "report", Duration.ZERO);
        game("logs/latest.log", BROKEN + "Crash report saved to /x/crash-reports/crash-a.txt\n", Duration.ofHours(1));

        assertEquals(Source.REPORT, latest().source());
        assertFalse(latest().ranAgain());
    }
}
