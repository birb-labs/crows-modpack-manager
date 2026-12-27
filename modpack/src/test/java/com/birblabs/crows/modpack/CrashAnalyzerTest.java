package com.birblabs.crows.modpack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.birblabs.crows.modpack.Checkup.Finding;
import com.birblabs.crows.modpack.Crashes.Source;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CrashAnalyzerTest {
    @TempDir
    Path dir;

    private Instance instance() {
        return new Instance(dir, "A", "default", "1.20.1", Optional.of(Loader.FORGE), "47.4.10");
    }

    private Path jar(String name, Object... entries) {
        return Jars.jar(dir.resolve("minecraft/mods").resolve(name), entries);
    }

    private Path fabric(String id) {
        return jar(id + ".jar", "fabric.mod.json", "{\"id\":\"" + id + "\",\"version\":\"1.0.0\"}");
    }

    private CrashAnalyzer.Diagnosis analyze(Source source, String text) {
        var evidence = new Crashes.Evidence(dir.resolve("evidence"), source, Instant.EPOCH, text, false, false);
        return CrashAnalyzer.analyze(evidence, Library.list(instance(), ContentKind.MOD));
    }

    private Finding only(Source source, String text) {
        var causes = analyze(source, text).causes();
        assertEquals(1, causes.size(), () -> causes.toString());
        return causes.getFirst();
    }

    private static List<String> names(Finding finding) {
        return finding.files().stream().map(file -> file.getFileName().toString()).toList();
    }

    private static String report(String description, String stack, String more) {
        return "---- Minecraft Crash Report ----\n// Oops.\n\nTime: 2026-01-10\nDescription: " + description + "\n\n"
                + stack + "\n\nA detailed walkthrough of the error, its code path and all known details is as follows:\n"
                + more + "-- System Details --\nDetails:\n\tMinecraft Version: 1.20.1\n";
    }

    private static String javaError(String header, String frames) {
        return "#\n# A fatal error has been detected by the Java Runtime Environment:\n#\n" + header
                + "#\n\n---------------  S U M M A R Y ------------\n\nCommand Line: -Xmx8192m\n\n"
                + "---------------  T H R E A D  ---------------\n\n"
                + "Java frames: (J=compiled Java code, j=interpreted, Vv=VM code, C=native code)\n" + frames
                + "\nEvents (20 events):\nException 'java/lang/OutOfMemoryError' thrown at x\n";
    }

    @Test
    void aFullHeapIsNamed() {
        var found = only(Source.REPORT, report("Rendering overlay", "java.lang.OutOfMemoryError: Java heap space", ""));

        assertEquals("crash_memory", found.key());
        assertEquals(Checkup.Level.PROBLEM, found.level());
    }

    @Test
    void aComputerOutOfMemoryIsNamed() {
        var found = only(Source.JVM, javaError(
                "# There is insufficient memory for the Java Runtime Environment to continue.\n", ""));

        assertEquals("crash_system_memory", found.key());
    }

    @Test
    void theJavaThatWasNeededAndTheOneUsedAreTold() {
        var found = only(Source.LOG, "[12:00:00] [main/FATAL]: boom\njava.lang.UnsupportedClassVersionError: a/B has "
                + "been compiled by a more recent version of the Java Runtime (class file version 65.0), this version "
                + "of the Java Runtime only recognizes class file versions up to 61.0\n");

        assertEquals("crash_java", found.key());
        assertEquals(List.of("21", "17"), found.args());
    }

    @Test
    void aFabricModThatWantsANewerJavaIsTold() {
        var found = only(Source.LOG, "Incompatible mods found!\n\t - Mod 'Foo' (foo) 1.0 requires version 21 or later "
                + "of 'OpenJDK 64-Bit Server VM' (java), but only the wrong version is present: 17!\n");

        assertEquals("crash_java", found.key());
        assertEquals(List.of("21", "17"), found.args());
    }

    @Test
    void aMissingForgeDependencyCanBeSearchedFor() {
        fabric("addon");

        var found = only(Source.LOG, "Missing or unsupported mandatory dependencies:\n"
                + "\tMod ID: 'create', Requested by: 'addon', Expected range: '[0.5,)', Actual version: '[MISSING]'\n");

        assertEquals("crash_missing", found.key());
        assertEquals(List.of("create", "addon"), found.args());
        assertEquals("create", found.missing());
        assertEquals(List.of("addon.jar"), names(found));
    }

    @Test
    void aWrongVersionShowsBothModsAndSearchesNothing() {
        fabric("addon");
        fabric("create");

        var found = only(Source.LOG, "Missing or unsupported mandatory dependencies:\n"
                + "\tMod ID: 'create', Requested by: 'addon', Expected range: '[2,)', Actual version: '1.0.0'\n");

        assertEquals("", found.missing());
        assertEquals(List.of("addon.jar", "create.jar"), names(found));
    }

    @Test
    void fabricNamesEveryUnmetDependencyOnce() {
        fabric("iris");
        var line = "\t - Mod 'Iris' (iris) 1.6 requires any version of fabric-api, which is missing!\n";

        var causes = analyze(Source.LOG, "Incompatible mods found!\n" + line
                + "\t - Mod 'Sodium Extra' (sodium-extra) 0.5.4 requires version 0.5.8 of mod 'Sodium' (sodium), "
                + "which is missing!\n" + line).causes();

        assertEquals(List.of(List.of("fabric-api", "iris"), List.of("sodium", "sodium-extra")),
                causes.stream().map(Finding::args).toList());
        assertEquals(List.of("iris.jar"), names(causes.getFirst()));
    }

    @Test
    void aModTheLoaderCouldNotLoadIsNamed() {
        jar("create-0.5.jar", "META-INF/mods.toml", "[[mods]]\nmodId=\"create\"\n");

        var found = only(Source.REPORT, report("Mod loading error has occurred", "java.lang.Exception: Mod Loading",
                "-- MOD create --\nDetails:\n\tMod File: /somewhere/mods/create-0.5.jar\n"
                        + "\tFailure message: Create has failed to load correctly\n\t\tjava.lang.RuntimeException\n"));

        assertEquals("crash_loader", found.key());
        assertEquals(List.of("create", "Create has failed to load correctly"), found.args());
        assertEquals(List.of("create-0.5.jar"), names(found));
    }

    @Test
    void aCrashInsideTheVideoDriverIsNamed() {
        var found = only(Source.JVM, javaError(
                "#  EXCEPTION_ACCESS_VIOLATION (0xc0000005)\n#\n# Problematic frame:\n# C  [nvoglv64.dll+0x1a2b]\n", ""));

        assertEquals("crash_driver", found.key());
        assertEquals(List.of("nvoglv64.dll"), found.args());
    }

    @Test
    void anUnexplainedErrorIsShownWithoutAccusingAnyone() {
        fabric("iris");
        var diagnosis = analyze(Source.REPORT, report("Ticking entity",
                "java.lang.NullPointerException: boom\n\tat net.minecraft.world.Entity.tick(Entity.java:1)", ""));

        var found = diagnosis.causes().getFirst();
        assertEquals("crash_unknown", found.key());
        assertEquals(List.of("Ticking entity: java.lang.NullPointerException: boom"), found.args());
        assertTrue(found.files().isEmpty());
        assertTrue(diagnosis.excerpt().startsWith("Description: Ticking entity"));
        assertTrue(diagnosis.excerpt().contains("Entity.java:1"));
        assertTrue(!diagnosis.excerpt().contains("System Details"));
    }

    @Test
    void theExcerptOfAJavaErrorHasTheFrame() {
        var diagnosis = analyze(Source.JVM, javaError("#  SIGSEGV (0xb)\n# Problematic frame:\n# C  [libfoo.so+0x1]\n",
                "j  a.B.c()V+1\n"));

        assertTrue(diagnosis.excerpt().contains("libfoo.so+0x1"));
        assertTrue(diagnosis.excerpt().contains("a.B.c()V"));
        assertTrue(!diagnosis.excerpt().contains("Events ("));
    }

    @Test
    void theExcerptOfALogStartsAtTheFailure() {
        var diagnosis = analyze(Source.LOG, "[12:00:00] [main/INFO]: fine\n[12:00:01] [main/FATAL]: Failed\n"
                + "java.lang.IllegalStateException: no\n");

        assertTrue(diagnosis.excerpt().startsWith("[12:00:01] [main/FATAL]: Failed"));
        assertEquals(List.of("java.lang.IllegalStateException: no"), diagnosis.causes().getFirst().args());
    }
}
