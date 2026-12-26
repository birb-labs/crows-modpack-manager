package com.birblabs.crows.modpack;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.birblabs.crows.account.FakeServer;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class HistoryTest {
    private final FakeServer server = new FakeServer();
    private final History history = new History(new Planner(new ModrinthClient(server.uri(), "tests"),
            new CurseForgeClient(server::uri, () -> "session", "tests"), () -> ModRecord.Source.MODRINTH));

    @TempDir
    Path dir;

    private Instance instance;

    @BeforeEach
    void start() throws IOException {
        var root = dir.resolve("instance");
        Files.createDirectories(root.resolve("minecraft/mods/.index"));
        instance = new Instance(root, "A", "default", "1.20.1", Optional.of(Loader.FORGE), "47");
    }

    @AfterEach
    void stop() {
        server.close();
    }

    private Path file(String name, String content) throws IOException {
        var path = instance.gameDir().resolve(name);
        Files.createDirectories(path.getParent());
        return Files.writeString(path, content);
    }

    private void mod(String slug) throws IOException {
        file("mods/" + slug + ".jar", slug);
        file("mods/.index/" + slug + ".pw.toml", """
                filename = '%s.jar'
                name = '%s'
                [update.modrinth]
                mod-id = '%s'
                version = '%s-1'""".formatted(slug, slug.toUpperCase(), slug, slug));
    }

    private History.Item only() {
        var items = history.current(instance).items();
        assertEquals(1, items.size());
        return items.getFirst();
    }

    private List<History.Kind> kinds() {
        return history.points(instance).stream().map(History.Point::kind).toList();
    }

    @Test
    void aPointIsMadeOnlyWhenSomethingChanged() throws IOException {
        mod("a");

        assertTrue(history.save(instance, History.Kind.START, "").isPresent());
        assertTrue(history.save(instance, History.Kind.OTHER, "").isEmpty());
        file("config/a.toml", "x = 1");
        assertTrue(history.save(instance, History.Kind.CHANGE, "A").isPresent());
        assertTrue(history.save(instance, History.Kind.NAMED, "Before the update").isPresent());

        assertEquals(List.of(History.Kind.NAMED, History.Kind.CHANGE, History.Kind.START), kinds());
        assertEquals("Before the update", history.points(instance).getFirst().detail());
        assertNotNull(history.points(instance).getFirst().at());
    }

    @Test
    void anInstanceWithoutHistoryHasNoPoints() {
        assertEquals(List.of(), history.points(instance));
        assertTrue(!Files.exists(instance.root().resolve(History.FOLDER)));
    }

    @Test
    void aRecordedModIsKeptAsItsRecordAlone() throws IOException {
        mod("a");

        var item = only();

        assertEquals("a", item.recorded().orElseThrow().projectId());
        assertNull(item.blob());
        assertTrue(item.enabled());
    }

    @Test
    void aFileNobodyKnowsIsKeptWholeAndSurvivesItsRemoval() throws IOException {
        var own = file("mods/own.jar.disabled", "mine");
        history.save(instance, History.Kind.START, "");
        var first = history.points(instance).getFirst().id();
        Files.delete(own);
        history.save(instance, History.Kind.OTHER, "");

        var item = history.read(instance, first).items().getFirst();

        assertEquals("own.jar", item.filename());
        assertTrue(!item.enabled());
        assertArrayEquals("mine".getBytes(StandardCharsets.UTF_8), history.blob(instance, item.blob()));
    }

    @Test
    void aFileTheSiteRecognisesIsKeptAsARecord() throws IOException, NoSuchAlgorithmException {
        file("mods/found.jar", "found");
        var sha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-512")
                .digest("found".getBytes(StandardCharsets.UTF_8)));
        server.json("/version_files", 200, """
                {"%s":{"id":"f1","project_id":"f","name":"F","version_number":"1.0","version_type":"release",
                 "date_published":"2026-01-01T00:00:00Z","files":[{"url":"https://example.com/found.jar",
                 "filename":"found.jar","primary":true,"size":5,"hashes":{"sha512":"%s"}}]}}""".formatted(sha, sha));
        server.json("/projects", 200, "[{\"id\":\"f\",\"slug\":\"found\",\"title\":\"Found\"}]");

        var item = only();

        assertEquals("f1", item.recorded().orElseThrow().versionId());
        assertNull(item.blob());

        history.save(instance, History.Kind.START, "");
        var asked = server.requests.size();
        history.current(instance);
        assertEquals(asked, server.requests.size(), "what was identified is not asked again");
    }

    @Test
    void settingsAndOrganisationGoAlongAndTheRestStaysOut() throws IOException {
        file("config/sub/a.toml", "x = 1");
        file("config/huge.json", "x".repeat(3 * 1024 * 1024));
        file("options.txt", "fov:1");
        file("servers.dat", "s");
        file("saves/world/level.dat", "w");
        file("logs/latest.log", "l");
        Files.writeString(instance.root().resolve(Organization.FILE), "{}");

        var snapshot = history.current(instance);

        assertEquals(Set.of("config/sub/a.toml", "options.txt", "servers.dat", "../" + Organization.FILE),
                snapshot.files().keySet());
        assertEquals("1.20.1", snapshot.minecraft());
        assertEquals("FORGE", snapshot.loader());
        assertEquals("47", snapshot.loaderVersion());
    }

    @Test
    void linksAreNotFollowed() throws IOException {
        assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("posix"));
        var outside = Files.writeString(dir.resolve("secret.txt"), "secret");
        Files.createDirectories(instance.gameDir().resolve("config"));
        Files.createSymbolicLink(instance.gameDir().resolve("config/link.txt"), outside);
        Files.createSymbolicLink(instance.gameDir().resolve("options.txt"), outside);

        assertEquals(Set.of(), history.current(instance).files().keySet());
    }
}
