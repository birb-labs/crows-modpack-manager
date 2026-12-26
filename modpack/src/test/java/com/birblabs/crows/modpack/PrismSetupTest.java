package com.birblabs.crows.modpack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.birblabs.crows.account.FakeServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PrismSetupTest {
    private static final long GIB = 1L << 30;

    @TempDir
    Path prism;

    private final FakeServer server = new FakeServer();

    @AfterEach
    void stop() {
        server.close();
    }

    private Path write(String path, String text) {
        try {
            var file = prism.resolve(path);
            Files.createDirectories(file.getParent());
            return Files.writeString(file, text);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private Instance instance(String config) {
        write("instances/a/instance.cfg", config);
        return new Instance(prism.resolve("instances/a"), "A", "default", "1.20.1", Optional.empty(), "");
    }

    // Prism writes paths with forward slashes on every system; a backslash starts an escape there.
    private String java(String name, String version) {
        write(name + "/release", "IMPLEMENTOR=\"x\"\nJAVA_VERSION=\"" + version + "\"\n");
        return write(name + "/bin/java", "").toString().replace('\\', '/');
    }

    private PrismSetup.Setup read(String config) {
        return PrismSetup.read(instance(config), prism, 16 * GIB);
    }

    @Test
    void theInstanceOverridesTheGlobalSettings() {
        var global = java("jdk8", "1.8.0_402");
        var own = java("jdk21", "21.0.2");
        write("prismlauncher.cfg", "[General]\nAutomaticJavaSwitch=false\nJavaPath=" + global
                + "\nMaxMemAlloc=4096\nMinMemAlloc=512\nJvmArgs=-Xss1M\n");

        assertEquals(new PrismSetup.Setup(Optional.of(8), 4096, 512, List.of("-Xss1M"), 16384, false, false), read("[General]\n"));
        assertEquals(new PrismSetup.Setup(Optional.of(21), 6000, 1000, List.of("-Xmx2G", "-XX:+UseZGC"), 16384, false, false),
                read("[General]\nOverrideJavaLocation=true\nJavaPath=" + own + "\nOverrideMemory=true\n"
                        + "MaxMemAlloc=6000\nMinMemAlloc=1000\nOverrideJavaArgs=true\nJvmArgs=-Xmx2G  -XX:+UseZGC\n"));
    }

    @Test
    void aJavaThatPrismChoosesByItselfIsNotJudged() {
        var global = java("jdk8", "1.8.0_402");
        write("prismlauncher.cfg", "[General]\nAutomaticJavaSwitch=true\nJavaPath=" + global + "\n");

        assertEquals(Optional.empty(), read("[General]\n").javaMajor());
        assertEquals(Optional.of(8),
                read("[General]\nOverrideJavaLocation=true\nJavaPath=" + global + "\n").javaMajor());
    }

    @Test
    void aJavaPathRelativeToPrismIsFollowed() {
        java("java/gamma", "17.0.8");
        write("prismlauncher.cfg", "[General]\nAutomaticJavaSwitch=false\nJavaPath=java/gamma/bin/java\n");

        assertEquals(Optional.of(17), read("[General]\n").javaMajor());
    }

    @Test
    void missingFilesLeaveEverythingUnknown() {
        assertEquals(new PrismSetup.Setup(Optional.empty(), 0, 0, List.of(), 16384, false, false), read("[General]\n"));
        write("prismlauncher.cfg", "[General]\nAutomaticJavaSwitch=false\nJavaPath=/nowhere/bin/java\n"
                + "MaxMemAlloc=lots\n");
        assertEquals(new PrismSetup.Setup(Optional.empty(), 0, 0, List.of(), 16384, false, true), read("[General]\n"));
    }

    @Test
    void theChoiceToIgnoreCompatibilityIsKept() {
        assertEquals(true, read("[General]\nIgnoreJavaCompatibility=true\n").ignoresJava());
    }

    @Test
    void acceptedJavaComesFromPrismAndThenFromItsSite() {
        write("meta/net.minecraft/1.20.1.json", "{\"compatibleJavaMajors\":[17,21]}");
        server.json("/net.minecraft/1.16.5.json", 200, "{\"compatibleJavaMajors\":[8]}");
        var meta = new MetaClient(server.uri(), "tests");

        assertEquals(List.of(17, 21), PrismSetup.majors("1.20.1", prism, meta));
        assertEquals(List.of(8), PrismSetup.majors("1.16.5", prism, meta));
        assertEquals(List.of(), PrismSetup.majors("1.12.2", prism, meta));
        assertEquals(List.of(), PrismSetup.majors("", prism, meta));
        assertEquals(List.of(), PrismSetup.majors("../../x", prism, meta));
    }

    @Test
    void aJavaThatCannotBeReadIsToldApartFromOnePrismPicks() {
        write("prismlauncher.cfg", "[General]\nAutomaticJavaSwitch=false\nJavaPath=/nowhere/bin/java\n");
        var chosen = read("[General]\n");
        assertEquals(Optional.empty(), chosen.javaMajor());
        assertTrue(chosen.unknownJava());

        write("prismlauncher.cfg", "[General]\nAutomaticJavaSwitch=true\nJavaPath=/nowhere/bin/java\n");
        assertFalse(read("[General]\n").unknownJava());
    }
}
