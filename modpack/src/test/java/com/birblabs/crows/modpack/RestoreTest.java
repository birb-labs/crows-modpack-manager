package com.birblabs.crows.modpack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.birblabs.crows.account.FakeServer;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RestoreTest {
    private final FakeServer server = new FakeServer();
    private final ModrinthClient modrinth = new ModrinthClient(server.uri(), "tests");
    private final Planner planner = new Planner(modrinth,
            new CurseForgeClient(server::uri, () -> "session", "tests"), () -> ModRecord.Source.MODRINTH);
    private final History history = new History(planner);

    @TempDir
    Path dir;

    private Instance instance;
    private Changes changes;

    @BeforeEach
    void start() throws IOException {
        var root = dir.resolve("instance");
        Files.createDirectories(root.resolve("minecraft/mods/.index"));
        instance = new Instance(root, "A", "default", "1.20.1", Optional.of(Loader.FORGE), "47");
        changes = new Changes(dir.resolve("undo"), modrinth, target -> false);
    }

    @AfterEach
    void stop() {
        server.close();
    }

    private Path path(String name) {
        return instance.gameDir().resolve(name);
    }

    private void file(String name, String content) throws IOException {
        Files.createDirectories(path(name).getParent());
        Files.writeString(path(name), content);
    }

    private String read(String name) throws IOException {
        return Files.readString(path(name));
    }

    private void mod(String filename, String version) throws IOException {
        file("mods/.index/a.pw.toml", """
                filename = '%s'
                name = 'A'
                [update.modrinth]
                mod-id = 'a'
                version = '%s'""".formatted(filename, version));
    }

    private String point() {
        return history.save(instance, History.Kind.START, "").orElseThrow().id();
    }

    private Restore.Plan plan(String point) {
        return Restore.plan(instance, history.read(instance, point), history, planner);
    }

    private void apply(Restore.Plan plan) {
        changes.apply(instance, plan.steps(), "label");
    }

    private String listed(String version) {
        return """
                {"id":"%s","project_id":"a","name":"A","version_number":"1","version_type":"release",
                 "date_published":"2026-01-01T00:00:00Z","files":[{"url":"https://example.com/a.jar",
                 "filename":"a.jar","primary":true,"size":1,"hashes":{"sha512":"0"}}]}""".formatted(version);
    }

    private void onSite(String version, String filename, String content) throws NoSuchAlgorithmException {
        var bytes = content.getBytes(StandardCharsets.UTF_8);
        var sha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-512").digest(bytes));
        server.reply("/files/" + version, 200, "application/java-archive", bytes);
        server.json("/versions", 200, """
                [{"id":"%s","project_id":"a","name":"A","version_number":"1","version_type":"release",
                  "date_published":"2026-01-01T00:00:00Z","files":[{"url":"%s/files/%s","filename":"%s",
                  "primary":true,"size":%d,"hashes":{"sha512":"%s"}}]},%s]"""
                .formatted(version, server.uri(), version, filename, bytes.length, sha, listed("v2")));
        server.json("/projects", 200, "[{\"id\":\"a\",\"slug\":\"a\",\"title\":\"A\"}]");
    }

    @Test
    void bringsBackKeptFilesAndSettingsAndCanBeUndone() throws IOException {
        file("mods/own.jar", "mine");
        file("options.txt", "a");
        var point = point();
        Files.delete(path("mods/own.jar"));
        file("mods/new.jar", "new");
        file("options.txt", "b");
        file("config/later.toml", "kept");

        var plan = plan(point);

        assertEquals(List.of("own.jar"), plan.install());
        assertEquals(List.of("new.jar"), plan.remove());
        assertEquals(List.of("options.txt"), plan.overwrite());
        assertEquals(List.of(), plan.unavailable());

        apply(plan);

        assertEquals("mine", read("mods/own.jar"));
        assertFalse(Files.exists(path("mods/new.jar")));
        assertEquals("a", read("options.txt"));
        assertEquals("kept", read("config/later.toml"));

        changes.undo(instance);

        assertEquals("new", read("mods/new.jar"));
        assertEquals("b", read("options.txt"));
        assertFalse(Files.exists(path("mods/own.jar")));
    }

    @Test
    void switchesBackWhatWasTurnedOnOrOff() throws IOException {
        file("mods/own.jar", "mine");
        var point = point();
        Files.move(path("mods/own.jar"), path("mods/own.jar.disabled"));

        var plan = plan(point);
        apply(plan);

        assertEquals(List.of("own.jar"), plan.enable());
        assertEquals("mine", read("mods/own.jar"));
    }

    @Test
    void fetchesAnOlderVersionFromItsSite() throws Exception {
        file("mods/a-1.jar", "one");
        mod("a-1.jar", "v1");
        var record = ModRecord.read(path("mods/.index/a.pw.toml")).orElseThrow().toToml();
        var point = point();
        Files.delete(path("mods/a-1.jar"));
        file("mods/a-2.jar", "two");
        mod("a-2.jar", "v2");
        onSite("v1", "a-1.jar", "one");

        var plan = plan(point);
        apply(plan);

        assertEquals(List.of("A"), plan.overwrite());
        assertEquals("one", read("mods/a-1.jar"));
        assertFalse(Files.exists(path("mods/a-2.jar")));
        assertEquals(record, read("mods/.index/a.pw.toml"));
    }

    @Test
    void keepsTheCurrentFileWhenTheOldVersionIsGoneOrTheSiteIsSilent() throws Exception {
        file("mods/a-1.jar", "one");
        mod("a-1.jar", "v1");
        file("options.txt", "a");
        var point = point();
        Files.delete(path("mods/a-1.jar"));
        file("mods/a-2.jar", "two");
        mod("a-2.jar", "v2");
        file("options.txt", "b");

        for (var status : List.of(200, 500)) {
            server.json("/versions", status, "[]");
            server.json("/projects", status, "[]");

            var plan = plan(point);

            assertEquals(List.of("A"), plan.unavailable(), "status " + status);
            assertEquals(List.of("options.txt"), plan.overwrite());
            assertEquals(1, plan.steps().size());
            assertEquals(status == 500 ? List.of(ModRecord.Source.MODRINTH) : List.of(), plan.silent());
        }
    }

    @Test
    void neverRemovesWhatItCouldNotPutBack() throws IOException {
        var point = point();
        try (var huge = new RandomAccessFile(path("mods/huge.jar").toFile(), "rw")) {
            huge.setLength(64L * 1024 * 1024 + 1);
        }

        var plan = plan(point);

        assertEquals(List.of("huge.jar"), plan.unavailable());
        assertTrue(plan.steps().isEmpty());
    }

    @Test
    void writesNothingThroughALinkOrOverWhatHistoryDoesNotHold() throws IOException {
        file("config/a.toml", "old");
        file("options.txt", "old");
        var point = point();
        var outside = Files.createDirectories(dir.resolve("outside"));
        Files.delete(path("config/a.toml"));
        Files.delete(path("config"));
        Files.createSymbolicLink(path("config"), outside);
        file("options.txt", "x".repeat(3 * 1024 * 1024));

        var plan = plan(point);

        assertEquals(List.of("config/a.toml", "options.txt"), plan.unavailable());
        assertTrue(plan.steps().isEmpty());
    }

    @Test
    void tellsWhenTheInstanceRunsAnotherMinecraft() throws IOException {
        var point = point();
        instance = new Instance(instance.root(), "A", "default", "1.21", Optional.of(Loader.FABRIC), "0.16");

        assertEquals(Optional.of(new HistoryDiff.Update("", "1.21 Fabric 0.16", "1.20.1 Forge 47")),
                plan(point).platform());
    }

    private void sparse(String name, long size) throws IOException {
        try (var file = new RandomAccessFile(path(name).toFile(), "rw")) {
            file.setLength(size);
        }
    }

    @Test
    void bringsBackAKeptFileTooLargeToHoldAtOnce() throws IOException {
        sparse("mods/big.jar", 55L * 1024 * 1024);
        var point = point();
        Files.delete(path("mods/big.jar"));

        apply(plan(point));

        assertEquals(55L * 1024 * 1024, Files.size(path("mods/big.jar")));
    }

    @Test
    void neverRemovesAVersionItsSiteNoLongerGives() throws Exception {
        var point = point();
        file("mods/a-1.jar", "one");
        mod("a-1.jar", "v1");

        for (var status : List.of(200, 500)) {
            server.json("/versions", status, "[]");

            var plan = plan(point);

            assertEquals(List.of("A"), plan.unavailable(), "status " + status);
            assertEquals(List.of(), plan.remove());
            assertTrue(plan.steps().isEmpty());
        }
        server.json("/versions", 200, "[" + listed("v1") + "]");

        assertEquals(List.of("A"), plan(point).remove());
    }

    @Test
    void listsANameThisSystemCannotWrite() throws IOException {
        file("mods/odd.jar", "mine");
        var read = history.read(instance, point());
        Files.delete(path("mods/odd.jar"));
        var item = read.items().getFirst();
        var elsewhere = new History.Snapshot(read.minecraft(), read.loader(), read.loaderVersion(),
                List.of(new History.Item(item.kind(), "od:d.jar", item.enabled(), item.record(), item.slug(),
                        item.blob(), item.size())),
                read.files());

        var plan = Restore.plan(instance, elsewhere, history, planner);

        assertEquals(List.of("od:d.jar"), plan.unavailable());
        assertTrue(plan.steps().isEmpty());
    }

    @Test
    void writesBackOnlyWhatAHistoryHolds() throws IOException {
        file("options.txt", "a");
        var point = point();
        var read = history.read(instance, point);
        var blob = read.files().get("options.txt");
        var crafted = new History.Snapshot(read.minecraft(), read.loader(), read.loaderVersion(), read.items(),
                java.util.Map.of("../instance.cfg", blob, "logs/x.log", blob, "config/../../instance.cfg", blob));

        var plan = Restore.plan(instance, crafted, history, planner);

        assertEquals(List.of("../instance.cfg", "config/../../instance.cfg", "logs/x.log"), plan.unavailable());
        assertTrue(plan.steps().isEmpty());
    }

    @Test
    void restoresTheUpdateLock() throws IOException {
        file("mods/a-1.jar", "one");
        mod("a-1.jar", "v1");
        var point = point();
        var record = path("mods/.index/a.pw.toml");
        Files.writeString(record, "x-prismlauncher-lock-update = true\n" + Files.readString(record));

        var plan = plan(point);
        apply(plan);

        assertEquals(List.of("A"), plan.overwrite());
        assertFalse(ModRecord.read(record).orElseThrow().locked());
    }

    @Test
    void goingBackThroughALinkedGameFolderCanBeUndone() throws IOException {
        var elsewhere = dir.resolve("elsewhere/game");
        Files.createDirectories(elsewhere.getParent());
        Files.move(instance.gameDir(), elsewhere);
        Files.createSymbolicLink(instance.gameDir(), elsewhere);
        var organize = instance.root().resolve(Organization.FILE);
        var first = """
                {"shelves":{"MOD":{"folders":[{"id":"1","name":"A","parent":""}],"members":{},"closed":[]}}}""";
        Files.writeString(organize, first);
        var point = point();
        var second = first.replace("\"A\"", "\"B\"");
        Files.writeString(organize, second);

        apply(plan(point));
        assertTrue(Files.readString(organize).contains("\"A\""));
        changes.undo(instance);

        assertEquals(second, Files.readString(organize));
    }

    @Test
    void goingBackKeepsTheNotes() throws IOException {
        var organize = instance.root().resolve(Organization.FILE);
        var first = """
                {"shelves":{"MOD":{"folders":[{"id":"1","name":"A","parent":""}],"notes":{"modrinth:a":"old"}}}}""";
        Files.writeString(organize, first);
        var point = point();
        Files.writeString(organize, first.replace("\"A\"", "\"B\"").replace("\"old\"", "\"new\""));

        apply(plan(point));

        var now = Files.readString(organize);
        assertTrue(now.contains("\"A\"") && now.contains("\"new\"") && !now.contains("\"old\""), now);
    }
}
