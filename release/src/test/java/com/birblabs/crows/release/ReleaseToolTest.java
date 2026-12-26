package com.birblabs.crows.release;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.birblabs.crows.core.Channel;
import com.birblabs.crows.core.Language;
import com.birblabs.crows.core.Os;
import com.birblabs.crows.core.update.Manifest;
import com.birblabs.crows.core.update.ManifestCodec;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PublicKey;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ReleaseToolTest {
    @TempDir
    Path dir;

    private final KeyPair keys = generate();

    private static KeyPair generate() {
        try {
            return KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private void write(String path, String content) throws IOException {
        var file = dir.resolve(path);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }

    private Manifest generateManifest() throws IOException {
        return generateManifest(keys.getPublic());
    }

    private Manifest generateManifest(PublicKey expected) throws IOException {
        var out = dir.resolve("out/alpha.txt");
        ReleaseTool.run(new String[] {"manifest", "--version", "0.1.0-alpha.1",
                "--assets", dir.resolve("assets").toString(), "--url-base", "https://example.com/v1/",
                "--notes", dir.resolve("notes").toString(), "--out", out.toString()},
                Base64.getEncoder().encodeToString(keys.getPrivate().getEncoded()), expected);
        return ManifestCodec.parse(Files.readString(out), keys.getPublic());
    }

    @Test
    void manifest_command_produces_a_manifest_the_client_accepts() throws IOException {
        write("assets/crows-app.jar", "abc");
        write("assets/javafx/linux/javafx-base-21.0.13.1-linux.jar", "linux");
        write("assets/javafx/windows/javafx-base-21.0.13.1-win.jar", "windows");
        for (var module : List.of("media", "web")) {
            write("assets/javafx/linux/javafx-" + module + "-21.0.13.1-linux.jar", "linux");
            write("assets/javafx/windows/javafx-" + module + "-21.0.13.1-win.jar", "windows");
        }
        write("notes/pt-BR.txt", "Primeira\n\nSegunda\n");

        var manifest = generateManifest();

        assertEquals(Channel.ALPHA, manifest.channel());
        assertEquals(Map.of(Language.PT_BR, List.of("Primeira", "Segunda")), manifest.notes());
        var windows = manifest.filesFor(Os.WINDOWS);
        assertEquals(List.of("crows-app.jar", "lib/javafx-base.jar", "lib/javafx-media.jar", "lib/javafx-web.jar"),
                windows.stream().map(Manifest.Entry::path).toList());
        assertEquals(new Manifest.Entry("any", "crows-app.jar", 3,
                "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
                URI.create("https://example.com/v1/crows-app.jar")), windows.getFirst());
        assertEquals(URI.create("https://repo1.maven.org/maven2/org/openjfx/javafx-base/21.0.13.1/"
                + "javafx-base-21.0.13.1-win.jar"), windows.get(1).url());
    }

    @Test
    void refuses_to_publish_without_the_libraries_of_both_systems() throws IOException {
        write("assets/crows-app.jar", "abc");
        write("assets/javafx/linux/javafx-base-21.0.13.1-linux.jar", "linux");
        write("notes/pt-BR.txt", "x");
        assertThrows(IOException.class, this::generateManifest);
    }

    @Test
    void refuses_a_key_the_program_would_reject() throws IOException {
        write("assets/crows-app.jar", "abc");
        write("assets/javafx/linux/javafx-base-21.0.13.1-linux.jar", "linux");
        write("assets/javafx/windows/javafx-base-21.0.13.1-win.jar", "windows");
        write("notes/pt-BR.txt", "x");
        assertThrows(IllegalStateException.class, () -> generateManifest(generate().getPublic()));
        assertFalse(Files.exists(dir.resolve("out/alpha.txt")));
    }
}
