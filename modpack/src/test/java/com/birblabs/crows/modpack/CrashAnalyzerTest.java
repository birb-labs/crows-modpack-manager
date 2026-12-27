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
        assertTrue(diagnosis.excerpt().lines().noneMatch(line -> line.equals("#")));
        assertTrue(!diagnosis.excerpt().contains("Events ("));
    }

    private Path forge(String id, String... more) {
        var entries = new java.util.ArrayList<Object>(List.of("META-INF/mods.toml", "[[mods]]\nmodId=\"" + id + "\"\n"));
        entries.addAll(List.of((Object[]) more));
        return jar(id + ".jar", entries.toArray());
    }

    private List<String> accused(Source source, String text) {
        return analyze(source, text).causes().stream()
                .map(found -> found.key() + " " + String.join(" ", found.args()))
                .toList();
    }

    private static String frames(String... lines) {
        return report("Ticking entity", "java.lang.NullPointerException: boom\n\tat " + String.join("\n\tat ", lines),
                "");
    }

    @Test
    void theModsOfTheStackAreSuspectsInTheirOrder() {
        forge("create");
        forge("sodium");

        var causes = analyze(Source.REPORT, frames(
                "TRANSFORMER/create@0.5.1/com.simibubi.create.Belt.tick(Belt.java:1)",
                "a.B.c(B.java:2) ~[sodium.jar%2342!/:?] {re:classloading}",
                "TRANSFORMER/create@0.5.1/com.simibubi.create.Belt.run(Belt.java:3)")).causes();

        assertEquals(List.of("crash_suspect", "crash_suspect"), causes.stream().map(Finding::key).toList());
        assertEquals(List.of("create.jar"), names(causes.get(0)));
        assertEquals(List.of("sodium.jar"), names(causes.get(1)));
    }

    @Test
    void noMoreThanThreeAreAccused() {
        List.of("aa", "bb", "cc", "dd").forEach(this::forge);

        var accused = accused(Source.REPORT, frames("TRANSFORMER/aa@1/x.Y.z(Y.java:1)",
                "TRANSFORMER/bb@1/x.Y.z(Y.java:1)", "TRANSFORMER/cc@1/x.Y.z(Y.java:1)",
                "TRANSFORMER/dd@1/x.Y.z(Y.java:1)"));

        assertEquals(List.of("crash_suspect aa.jar", "crash_suspect bb.jar", "crash_suspect cc.jar"), accused);
    }

    @Test
    void aClassIsLookedForInTheJarsAndTheOnesPackedInThem() {
        jar("outer.jar", "me/owner/Thing.class", "x");
        jar("holder.jar", "META-INF/jars/lib.jar", Jars.bytes("me/lib/Other.class", "x"));

        var accused = accused(Source.REPORT, frames("knot//me.owner.Thing.run(Thing.java:1)",
                "me.lib.Other$Inner.run(Other.java:1)"));

        assertEquals(List.of("crash_suspect outer.jar", "crash_suspect holder.jar"), accused);
    }

    @Test
    void theGameAndTheLoadersAccuseNobody() {
        jar("fabric-api.jar", "net/fabricmc/fabric/impl/Event.class", "x");
        jar("shadowed.jar", "com/google/gson/Gson.class", "x", "net/minecraft/Thing.class", "x");

        var accused = accused(Source.REPORT, frames("net.fabricmc.fabric.impl.Event.fire(Event.java:1) "
                + "~[fabric-api.jar:?]", "net.minecraft.Thing.run(Thing.java:1) ~[shadowed.jar:?]",
                "com.google.gson.Gson.toJson(Gson.java:1)", "gone.Mod.run(Mod.java:1) ~[removed.jar:?]"));

        assertEquals(List.of("crash_unknown Ticking entity: java.lang.NullPointerException: boom"), accused);
    }

    @Test
    void aKnownCauseIsNotBuriedUnderSuspects() {
        forge("create");

        var accused = accused(Source.REPORT, report("Tick", "java.lang.OutOfMemoryError: Java heap space\n"
                + "\tat TRANSFORMER/create@0.5.1/com.simibubi.create.Belt.tick(Belt.java:1)", ""));

        assertEquals(List.of("crash_memory"), accused.stream().map(String::strip).toList());
    }

    // The frames of a real Java error: ids after each method, and mixin handlers inside game classes.
    @Test
    void aNativeCrashUnderTheCodeOfAModIsItsLibrary() {
        forge("physicsmod");

        var found = only(Source.JVM, javaError("#  SIGSEGV (0xb)\n# Problematic frame:\n"
                + "# C  [libPhysXJniBindings_64.so+0x367e47]  physx::Sc::NPhaseCore::remove()+0x57\n",
                "J 70344  physx.physics.PxScene._removeActor(JJ)V physicsmod@3.0.20 (0 bytes) @ 0x0\n"
                        + "j  net.minecraft.client.main.Main.main([Ljava/lang/String;)V+1586 minecraft@1.20.1\n"));

        assertEquals("crash_native", found.key());
        assertEquals(List.of("libPhysXJniBindings_64.so", "physicsmod.jar"), found.args());
        assertEquals(List.of("physicsmod.jar"), names(found));
    }

    @Test
    void aNativeLibraryIsTracedToTheJarThatBringsIt() {
        jar("voice.jar", "natives/linux/libopus4j.so", "x");

        var found = only(Source.JVM, javaError(
                "#  SIGSEGV (0xb)\n# Problematic frame:\n# C  [libopus4j.so+0x1]\n", ""));

        assertEquals(List.of("libopus4j.so", "voice.jar"), found.args());
    }

    @Test
    void aJavaLibraryIsNotBlamedOnTheModThatWasRunning() {
        forge("physicsmod");

        var accused = accused(Source.JVM, javaError("#  SIGSEGV (0xb)\n# Problematic frame:\n# V  [libjvm.so+0x1]\n",
                "j  a.B.c()V+1 physicsmod@3.0.20\n"));

        assertEquals(List.of("crash_suspect physicsmod.jar"), accused);
    }

    @Test
    void aMixinHandlerNamesTheModThatPutItThere() {
        forge("physicsmod");

        var accused = accused(Source.JVM, javaError("#  SIGSEGV (0xb)\n# Problematic frame:\n# V  [libjvm.so+0x1]\n",
                "J 90060 c2 net.minecraft.client.renderer.GameRenderer.handler$ike000$physicsmod$render(F)V "
                        + "minecraft@1.20.1 (431 bytes)\n"));

        assertEquals(List.of("crash_suspect physicsmod.jar"), accused);
    }

    @Test
    void aFailedMixinNamesItsMod() {
        forge("create");

        var found = only(Source.LOG, "[12:00:00] [main/FATAL]: Mixin apply for mod create failed "
                + "create.mixins.json:BeltMixin from mod create -> net.minecraft.world.Level: broke\n"
                + "\tat TRANSFORMER/create@1/a.B.c(B.java:1)\n");

        assertEquals("crash_mixin", found.key());
        assertEquals(List.of("create.jar", "create.mixins.json"), found.args());
        assertEquals(List.of("create.jar"), names(found));
    }

    @Test
    void aMixinWithoutAModIsTracedByItsSettings() {
        jar("lights.jar", "mixins.lights.json", "{}");

        var accused = accused(Source.REPORT, report("Init", "org.spongepowered.asm.mixin.injection.throwables."
                + "InjectionError: Critical injection failure in [PREINJECT Applicator Phase -> "
                + "mixins.lights.json:client.LightMixin -> Prepare Injections]", ""));

        assertEquals(List.of("crash_mixin lights.jar mixins.lights.json"), accused);
    }

    // Every transformed frame lists the mixins applied to its class; that is not a failure.
    @Test
    void theMixinsListedBesideAFrameAccuseNobody() {
        forge("other");

        var accused = accused(Source.REPORT, frames("net.minecraft.world.Level.tick(Level.java:1) "
                + "{re:mixin,pl:accesstransformer:B,pl:mixin:APP:other.mixins.json:LevelMixin from mod other,pl:mixin:A}"));

        assertEquals(List.of("crash_unknown Ticking entity: java.lang.NullPointerException: boom"), accused);
    }

    @Test
    @org.junit.jupiter.api.Timeout(10)
    void aHugeLineNeitherHangsNorFloodsTheScreen() {
        var long1 = "mixin error " + "a".repeat(1 << 20);
        var long2 = "java.lang.RuntimeException: " + "b".repeat(1 << 19);

        var diagnosis = analyze(Source.LOG, "[12:00:01] [main/FATAL]: " + long1 + "\n" + long2 + "\n");

        assertTrue(diagnosis.excerpt().length() < 2000);
        assertTrue(diagnosis.causes().getFirst().args().getFirst().length() <= 500);
    }

    @Test
    @org.junit.jupiter.api.Timeout(3)
    void manyLongMixinLinesAreReadQuickly() {
        analyze(Source.LOG, "[12:00:01] [main/FATAL]: boom\n" + ("mixin ".repeat(330) + "\n").repeat(1000));
    }

    @Test
    void theExcerptOfALogStartsAtTheFailure() {
        var diagnosis = analyze(Source.LOG, "[12:00:00] [main/INFO]: fine\n[12:00:01] [main/FATAL]: Failed\n"
                + "java.lang.IllegalStateException: no\n");

        assertTrue(diagnosis.excerpt().startsWith("[12:00:01] [main/FATAL]: Failed"));
        assertEquals(List.of("java.lang.IllegalStateException: no"), diagnosis.causes().getFirst().args());
    }

    private static String neoForge(String id, String file, String message) {
        return report("Mod loading failures have occurred", "java.lang.Exception: Mod Loading has failed",
                "-- Head --\nThread: main\n-- Mod loading issue for: " + id + " --\nDetails:\n\tMod file: " + file
                        + "\n\tFailure message: " + message + "\n\tMod version: 1.0\n");
    }

    @Test
    void aNeoForgeLoadingIssueIsExplained() {
        forge("create");

        var diagnosis = analyze(Source.REPORT, neoForge("create", "/x/mods/create.jar", "Create broke"));

        assertEquals(List.of("crash_loader"), diagnosis.causes().stream().map(Finding::key).toList());
        assertEquals(List.of("create", "Create broke"), diagnosis.causes().getFirst().args());
        assertEquals(List.of("create.jar"), names(diagnosis.causes().getFirst()));
        assertTrue(diagnosis.excerpt().startsWith("Description: Mod loading failures"));
        assertTrue(diagnosis.excerpt().contains("Failure message: Create broke"));
    }

    @Test
    void aNeoForgeMissingDependencyCanBeSearchedFor() {
        forge("addon");

        var found = only(Source.REPORT, neoForge("addon", "/x/mods/addon.jar",
                "Mod addon requires create 6.0 or above\n\t\tCurrently, create is not installed"));

        assertEquals("crash_missing", found.key());
        assertEquals(List.of("create", "addon"), found.args());
        assertEquals("create", found.missing());
    }

    @Test
    void incompatibleModsAreBothShownOnce() {
        forge("aa");
        forge("bb");

        var found = only(Source.LOG, "[22:23:27] [main/ERROR]: Incompatibilities between mods:\n"
                + "\tMod 'aa' is incompatible with 'bb', versions: '[0,)'; Version found: '1.0'\n"
                + "[22:23:37] [Render thread/FATAL] [x/CORE]: Error during pre-loading phase: Mod aa is incompatible "
                + "with bb 0 or above\nCurrently, bb is 1.0\n");

        assertEquals("crash_incompatible", found.key());
        assertEquals(List.of("aa", "bb"), found.args());
        assertEquals(List.of("aa.jar", "bb.jar"), names(found));
    }

    @Test
    void theModThatFailedToStartIsNamedInsteadOfTheOnesThatBrokeAfterIt() {
        forge("sodium");
        forge("xaero");

        var found = only(Source.LOG, "[21:35:51] [worker/ERROR] [x/LOADING]: Failed to create mod instance. ModID: "
                + "xaero, class a.B\njava.lang.IllegalStateException: boom\n"
                + "[21:35:53] [Render thread/FATAL] [x/LOADING]: Failed to wait for future Mod Construction\n"
                + "\tat TRANSFORMER/sodium@1/a.B.c(B.java:1)\n");

        assertEquals("crash_loader", found.key());
        assertEquals(List.of("xaero", "java.lang.IllegalStateException: boom"), found.args());
        assertEquals(List.of("xaero.jar"), names(found));
    }

    @Test
    void theModFabricSaysFailedToStartIsTheOnlyOneNamed() {
        fabric("jei");
        var text = report("Initializing game", "java.lang.RuntimeException: Could not execute entrypoint stage 'main' "
                + "due to errors, provided by 'amecs' at 'x.Y'!\n\tat knot//x.Y.handler$fhe000$jei$z(Y.java:1)\n"
                + "Caused by: java.lang.NoClassDefFoundError: a/B", "");

        var gone = only(Source.REPORT, text);
        assertEquals("crash_loader", gone.key());
        assertEquals(List.of("amecs", "java.lang.NoClassDefFoundError: a/B"), gone.args());
        assertTrue(gone.files().isEmpty());

        fabric("amecs");
        assertEquals(List.of("amecs.jar"), names(only(Source.REPORT, text)));
    }

    @Test
    void theLibrariesPackedInAModAccuseNobody() {
        jar("config.jar", "com/electronwill/nightconfig/core/Parser.class", "x", "org/joml/Math.class", "x",
                "com/llamalad7/mixinextras/Wrap.class", "x");

        var accused = accused(Source.REPORT, frames("com.electronwill.nightconfig.core.Parser.parse(Parser.java:1)",
                "org.joml.Math.sin(Math.java:1)", "com.llamalad7.mixinextras.Wrap.run(Wrap.java:1)"));

        assertEquals(List.of("crash_unknown Ticking entity: java.lang.NullPointerException: boom"), accused);
    }

    @Test
    void aFrameOfAJarThatIsGoneAccusesOnlyTheModThatPacksIt() {
        jar("foo.jar", "gone/Mod.class", "x");
        jar("holder.jar", "META-INF/jarjar/lib.jar", Jars.bytes("me/lib/Other.class", "x"));

        var accused = accused(Source.REPORT, frames("gone.Mod.run(Mod.java:1) ~[removed.jar:?]",
                "me.lib.Other.run(Other.java:1) ~[lib.jar%2312!/:?]"));

        assertEquals(List.of("crash_suspect holder.jar"), accused);
    }

    @Test
    void theEnabledCopyOfAModIsTheOneAccused() {
        var mod = "[[mods]]\nmodId=\"alib\"\n";
        jar("alib-1.0.jar.disabled", "META-INF/mods.toml", mod, "me/alib/Thing.class", "x");
        jar("alib-2.0.jar", "META-INF/mods.toml", mod, "me/alib/Thing.class", "x");

        for (var line : List.of("TRANSFORMER/alib@2.0/me.alib.Thing.run(Thing.java:1)",
                "me.alib.Thing.run(Thing.java:1)")) {
            assertEquals(List.of("alib-2.0.jar"), names(only(Source.REPORT, frames(line))));
        }
    }

    @Test
    void theGraphicsLibrariesOfTheSystemAreNotBlamedOnMods() {
        forge("sodium");

        for (var library : List.of("libLLVM.so.18.1", "libGLdispatch.so.0", "libEGL_mesa.so.0", "opengl32.dll",
                "AppleMetalOpenGLRenderer")) {
            var found = only(Source.JVM, javaError("#  SIGSEGV (0xb)\n# Problematic frame:\n# C  [" + library
                    + "+0x1]\n", "j  a.B.c()V+0 sodium@1\n"));
            assertEquals("crash_driver", found.key(), library);
        }
        for (var library : List.of("libX11.so.6", "USER32.dll")) {
            var accused = accused(Source.JVM, javaError("#  SIGSEGV (0xb)\n# Problematic frame:\n# C  [" + library
                    + "+0x1]\n", "j  a.B.c()V+0 sodium@1\n"));
            assertEquals(List.of("crash_suspect sodium.jar"), accused, library);
        }
    }

    @Test
    void anUnknownLibraryIsOnlyPinnedOnAModThatCalledIntoNativeCode() {
        forge("sodium");

        var accused = accused(Source.JVM, javaError("#  SIGSEGV (0xb)\n# Problematic frame:\n# C  [libfoo.so+0x1]\n",
                "j  a.B.c()V+12 sodium@1\n"));

        assertEquals(List.of("crash_suspect sodium.jar"), accused);
    }

    @Test
    void anUnreadableJarPackedInAModStopsNothing() throws java.io.IOException {
        var packed = new java.io.ByteArrayOutputStream();
        try (var zip = new java.util.zip.ZipOutputStream(packed, java.nio.charset.StandardCharsets.ISO_8859_1)) {
            zip.putNextEntry(new java.util.zip.ZipEntry("\u00e9.class"));
        }
        jar("odd.jar", "META-INF/jars/lib.jar", packed.toByteArray());

        var accused = accused(Source.REPORT, frames("me.gone.Thing.run(Thing.java:1)"));

        assertEquals(List.of("crash_unknown Ticking entity: java.lang.NullPointerException: boom"), accused);
    }

    @Test
    void anImpossibleClassVersionIsIgnored() {
        var found = only(Source.REPORT, report("Init", "java.lang.UnsupportedClassVersionError: a/B (class file "
                + "version 99999999999.0), this version of the Java Runtime only recognizes class file versions up to "
                + "61.0", ""));

        assertEquals("crash_unknown", found.key());
    }

    @Test
    void noRoomForAThreadIsNotSolvedByAskingForMoreMemory() {
        var found = only(Source.REPORT,
                report("Init", "java.lang.OutOfMemoryError: unable to create native thread: possibly out of memory", ""));

        assertEquals("crash_system_memory", found.key());
    }

    @Test
    void whatPlayersSayInChatIsNotRead() {
        var found = only(Source.LOG, "[12:00:00] [main/FATAL]: Failed\njava.lang.IllegalStateException: no\n"
                + "[12:00:01] [Render thread/INFO]: [System] [CHAT] java.lang.OutOfMemoryError\n");

        assertEquals("crash_unknown", found.key());
    }
}
