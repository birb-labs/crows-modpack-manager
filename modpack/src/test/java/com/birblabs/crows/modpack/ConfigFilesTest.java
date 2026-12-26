package com.birblabs.crows.modpack;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ConfigFilesTest {
    @TempDir
    Path dir;

    private Instance instance;

    @BeforeEach
    void start() throws IOException {
        var root = dir.resolve("instance");
        Files.createDirectories(root.resolve("minecraft/config"));
        instance = new Instance(root, "A", "default", "1.20.1", Optional.of(Loader.FORGE), "47");
    }

    private Path file(String name, byte[] content) throws IOException {
        var path = instance.gameDir().resolve(name);
        Files.createDirectories(path.getParent());
        return Files.write(path, content);
    }

    private Path file(String name, String content) throws IOException {
        return file(name, content.getBytes(StandardCharsets.UTF_8));
    }

    private String code(String path) {
        return assertThrows(ModrinthException.class, () -> ConfigFiles.read(instance, path)).code();
    }

    @Test
    void listsTextSettingsOnly() throws IOException {
        file("config/sodium.json", "{}");
        file("config/sub/Jade.toml", "a = 1");
        file("config/huge.txt", "x".repeat(600 * 1024));
        file("options.txt", "fov:1");
        file("servers.dat", "s");
        file("mods/a.jar", "a");

        assertEquals(List.of("options.txt", "config/sodium.json", "config/sub/Jade.toml"),
                ConfigFiles.list(instance));
    }

    @Test
    void roundTripsLineEndingsAndTheByteOrderMark() throws IOException {
        var bytes = "\uFEFFa=1\r\nb=ção\r\n".getBytes(StandardCharsets.UTF_8);
        file("config/a.properties", bytes);

        var read = ConfigFiles.read(instance, "config/a.properties");

        assertEquals("a=1\nb=ção\n", read.text());
        assertArrayEquals(bytes, ConfigFiles.encode(read, read.text()));
        assertArrayEquals("\uFEFFa=2\r\n".getBytes(StandardCharsets.UTF_8), ConfigFiles.encode(read, "a=2\n"));
    }

    @Test
    void refusesWhatIsNotTextAndWhatIsNotListed() throws IOException {
        file("config/blob.bin", new byte[] {1, 0, 2});
        file("config/latin.cfg", new byte[] {(byte) 0xE7, 'a'});
        file("config/huge.txt", "x".repeat(600 * 1024));
        file("../outside.txt", "x");

        assertEquals("not_text", code("config/blob.bin"));
        assertEquals("not_text", code("config/latin.cfg"));
        assertEquals("not_found", code("config/huge.txt"));
        assertEquals("not_found", code("../outside.txt"));
        assertEquals("not_found", code("config/gone.json"));
    }

    // The editor drops what it cannot show, and saving would take it out of the file.
    @Test
    void refusesCharactersTheEditorWouldDrop() throws IOException {
        file("config/old.cfg", "a\rb");
        file("config/page.cfg", "a\fb");
        file("config/tabs.cfg", "a\tb\r\n");

        assertEquals("not_text", code("config/old.cfg"));
        assertEquals("not_text", code("config/page.cfg"));
        assertEquals("a\tb\n", ConfigFiles.read(instance, "config/tabs.cfg").text());
    }

    @Test
    void findsSyntaxErrorsInJsonAndToml() {
        assertTrue(ConfigFiles.problem("config/a.json", "{\"a\": ").isPresent());
        assertTrue(ConfigFiles.problem("config/a.toml", "a = [1,").isPresent());
        assertEquals(Optional.empty(), ConfigFiles.problem("config/a.json", "// note\n{\"a\": 1}"));
        assertEquals(Optional.empty(), ConfigFiles.problem("config/a.toml", "a = 1"));
        assertEquals(Optional.empty(), ConfigFiles.problem("config/a.cfg", "{"));
    }

    @Test
    void aFileWithBothKindsOfLineEndingKeepsTheCommonOne() throws IOException {
        file("config/mostly-lf.cfg", "a\r\nb\nc\n");
        file("config/mostly-crlf.cfg", "a\r\nb\r\nc\n");

        assertEquals(false, ConfigFiles.read(instance, "config/mostly-lf.cfg").crlf());
        assertEquals(true, ConfigFiles.read(instance, "config/mostly-crlf.cfg").crlf());
        assertEquals("a\nb\nc\n", ConfigFiles.read(instance, "config/mostly-lf.cfg").text());
    }

    @Test
    void trailingCommasTheGameAcceptsAreNotMistakes() {
        assertEquals(Optional.empty(), ConfigFiles.problem("config/a.json", "{\"a\":1,}"));
        assertEquals(Optional.empty(), ConfigFiles.problem("config/a.json", "{\"a\":[1,], // last\n /* c */ }"));
        assertTrue(ConfigFiles.problem("config/a.json", "{\"a\": ,}").isPresent());
        assertTrue(ConfigFiles.problem("config/a.json", "{\"a\":\",}\", }x").isPresent());
    }
}
