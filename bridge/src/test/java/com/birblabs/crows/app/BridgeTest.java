package com.birblabs.crows.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.birblabs.crows.core.Language;
import com.birblabs.crows.core.Messages;
import com.birblabs.crows.core.Os;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.TimeUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

class BridgeTest {
    @TempDir
    Path dir;

    private final ByteArrayOutputStream output = new ByteArrayOutputStream();
    private final List<String> notices = new ArrayList<>();

    @Test
    void the_probe_tells_what_is_missing() {
        assertEquals(Probe.OK, Probe.classify(0, "", false));
        assertEquals(Probe.NO_WEBKIT, Probe.classify(127,
                "crows: error while loading shared libraries: libwebkit2gtk-4.1.so.0: cannot open", false));
        assertEquals(Probe.NO_WEBKIT, Probe.classify(127, "libjavascriptcoregtk-4.1.so.0: not found", false));
        assertEquals(Probe.NO_WEBKIT, Probe.classify(127, "crows: error while loading shared libraries: "
                + "libgdk-3.so.0: cannot open shared object file: No such file or directory", false));
        assertEquals(Probe.NO_WEBVIEW2, Probe.classify(3, "", true));
        assertEquals(Probe.OTHER, Probe.classify(3, "", false));
        assertEquals(Probe.OTHER, Probe.classify(127, "libc.so.6: version GLIBC_2.99 not found", false));
    }

    private Path script(Path folder, String body) throws IOException {
        var file = folder.resolve("native").resolve("crows");
        Files.createDirectories(file.getParent());
        return Files.writeString(file, "#!/bin/sh\n" + body);
    }

    private int run(Path folder, Map<String, String> env) throws IOException, InterruptedException {
        return new Bridge(folder, env, Os.LINUX, List.of("--version", "1.0.0", "--parent", "42"),
                Messages.load(Language.EN_US), notices::add, new PrintStream(output, true, StandardCharsets.UTF_8))
                .run();
    }

    @Test
    @EnabledOnOs(OS.LINUX)
    void runs_the_binary_with_the_arguments_and_returns_its_code() throws Exception {
        var seen = dir.resolve("seen");
        var binary = script(dir, "[ \"$1\" = --probe ] && exit 0\necho \"$@\" > '" + seen + "'\nexit 7\n");
        assertTrue(binary.toFile().setExecutable(false));

        assertEquals(7, run(dir, Map.of()));
        assertEquals("--version 1.0.0 --parent 42\n", Files.readString(seen));
        assertTrue(Files.isExecutable(binary));
        assertTrue(notices.isEmpty());
    }

    @Test
    @EnabledOnOs(OS.LINUX)
    void a_missing_webkit_is_explained_and_not_counted_as_a_failure() throws Exception {
        var launched = dir.resolve("launched");
        script(dir, "[ \"$1\" = --probe ] && { echo 'libwebkit2gtk-4.1.so.0: cannot open' >&2; exit 127; }\n"
                + "touch '" + launched + "'\n");

        assertEquals(0, run(dir, Map.of()));
        assertEquals("CROWS_READY" + System.lineSeparator(), output.toString(StandardCharsets.UTF_8));
        assertEquals(List.of(Messages.load(Language.EN_US).get("bridge.webkit")), notices);
        assertFalse(Files.exists(launched));
    }

    @Test
    void flatpak_is_refused() throws Exception {
        assertEquals(0, run(dir, Map.of("FLATPAK_ID", "org.prismlauncher.PrismLauncher")));
        assertEquals("CROWS_READY" + System.lineSeparator(), output.toString(StandardCharsets.UTF_8));
        assertEquals(List.of(Messages.load(Language.EN_US).get("bridge.flatpak")), notices);
    }

    @Test
    @EnabledOnOs(OS.LINUX)
    void stopping_the_bridge_stops_the_binary_in_a_folder_with_spaces_and_accents() throws Exception {
        var folder = Files.createDirectories(dir.resolve("pasta com espaço ç"));
        var jar = Files.copy(Path.of(System.getProperty("crows.bridgeJar")), folder.resolve("crows-app.jar"),
                StandardCopyOption.REPLACE_EXISTING);
        var pid = dir.resolve("pid");
        script(folder, "[ \"$1\" = --probe ] && exit 0\necho $$ > '" + pid + ".part'\nmv '" + pid + ".part' '"
                + pid + "'\nexec sleep 60\n");
        var java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        var bridge = new ProcessBuilder(java, "-cp", jar.toString(), "com.birblabs.crows.app.AppMain")
                .inheritIO().start();
        try {
            for (var i = 0; i < 200 && !Files.exists(pid); i++) {
                Thread.sleep(50);
            }
            var binary = ProcessHandle.of(Long.parseLong(Files.readString(pid).strip())).orElseThrow();

            bridge.destroy();

            binary.onExit().get(10, TimeUnit.SECONDS);
            assertTrue(bridge.waitFor(10, TimeUnit.SECONDS));
        } finally {
            bridge.destroyForcibly();
        }
    }
}
