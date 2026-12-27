package com.birblabs.crows.modpack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.birblabs.crows.account.FakeServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ChangesTest {
    private final FakeServer server = new FakeServer();
    private boolean running;

    @TempDir
    Path dir;

    private Instance instance;
    private Changes changes;

    @BeforeEach
    void start() throws IOException {
        var root = dir.resolve("instance");
        Files.createDirectories(root.resolve("minecraft/mods"));
        instance = new Instance(root, "A", "default", "1.20.1", Optional.of(Loader.FORGE), "47");
        changes = new Changes(dir.resolve("undo"), new ModrinthClient(server.uri(), "tests"), target -> running);
    }

    @AfterEach
    void stop() {
        server.close();
    }

    private Path mods() {
        return instance.folder(ContentKind.MOD);
    }

    private void file(String name, String content) throws IOException {
        var path = instance.gameDir().resolve(name);
        Files.createDirectories(path.getParent());
        Files.writeString(path, content);
    }

    private void record(String slug, String filename, String source) throws IOException {
        var update = source.equals("modrinth")
                ? "[update.modrinth]\nmod-id = '" + slug + "'\nversion = '" + slug + "1'\n"
                : "[update.curseforge]\nproject-id = 1\nfile-id = 2\n";
        file("mods/.index/" + slug + ".pw.toml", "filename = '" + filename + "'\nname = '" + slug + "'\n" + update);
    }

    private Installed installed(String title) {
        return Library.list(instance, ContentKind.MOD).stream()
                .filter(item -> item.title().equals(title))
                .findFirst()
                .orElseThrow();
    }

    private InstallPlan.Item item(InstallPlan.Action action, String slug, String filename, Installed current) {
        var content = ("content of " + filename).getBytes(StandardCharsets.UTF_8);
        server.reply("/files/" + slug, 200, "application/java-archive", content);
        var version = new ProjectVersion(ModRecord.Source.MODRINTH, slug + "2", slug, slug, "2", "release", "2026-01-02T00:00:00Z", "",
                List.of("forge"), List.of("1.20.1"), List.of(),
                new FileRef(server.uri() + "/files/" + slug, filename, "sha512", sha512(content), content.length));
        var project = new Project(ModRecord.Source.MODRINTH, slug, slug, slug, "", "", "", "", 0, 0, "", List.of(), List.of(), Map.of(), "",
                "both");
        return new InstallPlan.Item(action, project, version, Optional.ofNullable(current));
    }

    private static String sha512(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-512").digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private void apply(Change... list) {
        changes.apply(instance, ContentKind.MOD, List.of(list), "label");
    }

    private Change put(InstallPlan.Action action, String slug, String filename, Installed current) {
        return new Change.Put(item(action, slug, filename, current));
    }

    private Map<String, String> snapshot() {
        var files = new TreeMap<String, String>();
        try (Stream<Path> paths = Files.walk(instance.root())) {
            paths.filter(Files::isRegularFile).forEach(path -> {
                try {
                    files.put(instance.gameDir().relativize(path).toString().replace('\\', '/'),
                            Files.readString(path));
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return files;
    }

    private String code(Runnable action) {
        return assertThrows(ModrinthException.class, action::run).code();
    }

    @Test
    void installsFileAndRecord() throws IOException {
        apply(put(InstallPlan.Action.INSTALL, "a", "a.jar", null));

        assertEquals("content of a.jar", Files.readString(mods().resolve("a.jar")));
        var record = ModRecord.read(mods().resolve(".index/a.pw.toml")).orElseThrow();
        assertEquals("a2", record.versionId());
        assertEquals("a.jar", record.filename());
        assertEquals(Optional.of("label"), changes.undoable(instance));
    }

    @Test
    void replacingRemovesTheOldFileAndRecord() throws IOException {
        file("mods/a-1.jar", "old");
        record("oldslug", "a-1.jar", "modrinth");

        apply(put(InstallPlan.Action.REPLACE, "a", "a-2.jar", installed("oldslug")));

        assertEquals(List.of("mods/.index/a.pw.toml", "mods/a-2.jar"), List.copyOf(snapshot().keySet()));
    }

    @Test
    void replacingKeepsAModDisabledAndLocked() throws IOException {
        file("mods/a-1.jar.disabled", "old");
        record("a", "a-1.jar", "modrinth");
        changes.lock(instance, ContentKind.MOD, installed("a"), true);

        apply(put(InstallPlan.Action.REPLACE, "a", "a-2.jar", installed("a")));

        assertTrue(Files.exists(mods().resolve("a-2.jar.disabled")));
        assertFalse(Files.exists(mods().resolve("a-2.jar")));
        assertTrue(installed("a").record().orElseThrow().locked());
    }

    @Test
    void takesOverAFileOfTheSameName() throws IOException {
        file("mods/a.jar", "from elsewhere");
        record("a-curse", "a.jar", "curseforge");
        var before = snapshot();

        apply(put(InstallPlan.Action.INSTALL, "a", "a.jar", null));

        assertEquals(List.of("mods/.index/a.pw.toml", "mods/a.jar"), List.copyOf(snapshot().keySet()));

        changes.undo(instance);

        assertEquals(before, snapshot());
    }

    @Test
    void disablingRenamesAndKeepsTheRecord() throws IOException {
        file("mods/a.jar", "a");
        record("a", "a.jar", "modrinth");

        apply(new Change.Toggle(installed("a"), false));

        assertEquals(List.of("mods/.index/a.pw.toml", "mods/a.jar.disabled"), List.copyOf(snapshot().keySet()));
        assertFalse(installed("a").enabled());

        apply(put(InstallPlan.Action.ENABLE, "a", "a.jar", installed("a")));

        assertEquals("a", snapshot().get("mods/a.jar"));
        assertTrue(server.requests.isEmpty(), "enabling downloads nothing");
    }

    private Installed variant(boolean enabled) {
        return Library.list(instance, ContentKind.MOD).stream()
                .filter(item -> item.enabled() == enabled)
                .findFirst()
                .orElseThrow();
    }

    @Test
    void switchingNeverOverwritesADifferentFileOfThatName() throws IOException {
        file("mods/a.jar", "new");
        file("mods/a.jar.disabled", "old");
        record("a", "a.jar", "modrinth");
        var before = snapshot();

        assertEquals("name_taken", code(() -> apply(new Change.Toggle(variant(true), false))));
        assertEquals("name_taken", code(() -> apply(new Change.Toggle(variant(false), true))));

        assertEquals(before, snapshot());
    }

    @Test
    void disablingOverAnIdenticalCopyLeavesOne() throws IOException {
        file("mods/a.jar", "same");
        file("mods/a.jar.disabled", "same");

        apply(new Change.Toggle(variant(true), false));

        assertEquals(Map.of("mods/a.jar.disabled", "same"), snapshot());
    }

    @Test
    void removingOneOfTwoCopiesKeepsTheSharedRecord() throws IOException {
        file("mods/a.jar", "new");
        file("mods/a.jar.disabled", "old");
        record("a", "a.jar", "modrinth");

        apply(new Change.Remove(variant(false)));

        assertEquals(List.of("mods/.index/a.pw.toml", "mods/a.jar"), List.copyOf(snapshot().keySet()));
    }

    @Test
    void removingBothCopiesAlsoRemovesTheirRecord() throws IOException {
        file("mods/a.jar", "new");
        file("mods/a.jar.disabled", "old");
        record("a", "a.jar", "modrinth");

        apply(new Change.Remove(variant(true)), new Change.Remove(variant(false)));

        assertEquals(List.of(), List.copyOf(snapshot().keySet()));
    }

    @Test
    void togglingAnIdentifiedModWritesItsRecord() throws IOException {
        file("mods/b.jar", "b");
        var bare = installed("b.jar");
        var found = item(InstallPlan.Action.INSTALL, "b", "b.jar", null);
        var identified = new Installed(bare.file(), true, false,
                Optional.of(ModRecord.of(found.project(), found.version(), "b.jar")), Optional.empty());
        var before = snapshot();

        apply(new Change.Toggle(identified, false));

        assertEquals(List.of("mods/.index/b.pw.toml", "mods/b.jar.disabled"), List.copyOf(snapshot().keySet()));

        changes.undo(instance);

        assertEquals(before, snapshot());
    }

    @Test
    void removeThenUndoBringsBothBack() throws IOException {
        file("mods/a.jar", "a");
        record("a", "a.jar", "modrinth");
        var before = snapshot();

        apply(new Change.Remove(installed("a")));

        assertEquals(Map.of(), snapshot());

        changes.undo(instance);

        assertEquals(before, snapshot());
        assertEquals(Optional.empty(), changes.undoable(instance));
    }

    @Test
    void removesAFolderPackAndBringsItBack() throws IOException {
        file("resourcepacks/pack/pack.mcmeta", "{}");
        file("resourcepacks/pack/assets/a.txt", "a");
        var before = snapshot();
        var pack = Library.list(instance, ContentKind.RESOURCE_PACK).getFirst();

        changes.apply(instance, ContentKind.RESOURCE_PACK, List.of(new Change.Remove(pack)), "label");

        assertEquals(Map.of(), snapshot());

        changes.undo(instance);

        assertEquals(before, snapshot());
    }

    @Test
    void undoRemovesWhatWasInstalled() throws IOException {
        var before = snapshot();
        apply(put(InstallPlan.Action.INSTALL, "a", "a.jar", null));

        changes.undo(instance);

        assertEquals(before, snapshot());
    }

    @Test
    void undoesAWholeUpdateAtOnce() throws IOException {
        file("mods/a-1.jar", "a1");
        record("a", "a-1.jar", "modrinth");
        file("mods/b-1.jar", "b1");
        record("b", "b-1.jar", "modrinth");
        var before = snapshot();

        apply(put(InstallPlan.Action.REPLACE, "a", "a-2.jar", installed("a")),
                put(InstallPlan.Action.REPLACE, "b", "b-2.jar", installed("b")));
        changes.undo(instance);

        assertEquals(before, snapshot());
    }

    @Test
    void aFailedDownloadChangesNothing() throws IOException {
        file("mods/x.jar", "x");
        changes.apply(instance, ContentKind.MOD, List.of(new Change.Toggle(installed("x.jar"), false)), "first");
        var before = snapshot();
        var list = List.of(put(InstallPlan.Action.INSTALL, "a", "a.jar", null),
                put(InstallPlan.Action.INSTALL, "b", "b.jar", null),
                put(InstallPlan.Action.INSTALL, "c", "c.jar", null));
        server.json("/files/b", 500, "no");

        assertEquals("server_error", code(() -> changes.apply(instance, ContentKind.MOD, list, "second")));

        assertEquals(before, snapshot());
        assertEquals(Optional.of("first"), changes.undoable(instance));
        changes.undo(instance);
        assertEquals("x", snapshot().get("mods/x.jar"));
    }

    @Test
    void aFailedMoveRestoresTheRest() throws IOException {
        file("mods/a-1.jar", "a1");
        file("mods/.index", "not a folder");
        var before = snapshot();

        assertThrows(ModrinthException.class,
                () -> apply(put(InstallPlan.Action.REPLACE, "a", "a-2.jar", installed("a-1.jar"))));

        assertEquals(before, snapshot());
    }

    @Test
    void refusesToUndoOverOutsideChanges() throws IOException {
        apply(put(InstallPlan.Action.INSTALL, "a", "a.jar", null));
        file("mods/a.jar", "edited by someone else");
        var before = snapshot();

        assertEquals("undo_conflict", code(() -> changes.undo(instance)));

        assertEquals(before, snapshot());
    }

    @Test
    void refusesWhileTheGameRuns() throws IOException {
        apply(put(InstallPlan.Action.INSTALL, "a", "a.jar", null));
        var before = snapshot();
        running = true;

        assertEquals("instance_running", code(() -> apply(new Change.Remove(installed("a")))));
        assertEquals("instance_running", code(() -> changes.undo(instance)));

        assertEquals(before, snapshot());
    }

    @Test
    void writesNothingForAnUnsafeName() {
        assertEquals("unsafe_name", code(() -> apply(put(InstallPlan.Action.INSTALL, "a", "../a.jar", null))));
        assertEquals("unsafe_name", code(() -> apply(put(InstallPlan.Action.INSTALL, "../a", "a.jar", null))));

        assertEquals(Map.of(), snapshot());
        assertTrue(server.requests.isEmpty());
    }

    @Test
    void locksARecordAndWritesOneForAnIdentifiedFile() throws IOException {
        file("mods/a.jar", "a");
        record("a", "a.jar", "modrinth");
        file("mods/b.jar", "b");
        var bare = installed("b.jar");
        var found = ModRecord.of(item(InstallPlan.Action.INSTALL, "b", "b.jar", null).project(),
                item(InstallPlan.Action.INSTALL, "b", "b.jar", null).version(), "b.jar");

        changes.lock(instance, ContentKind.MOD, installed("a"), true);
        changes.lock(instance, ContentKind.MOD,
                new Installed(bare.file(), true, false, Optional.of(found), Optional.empty()), true);

        assertTrue(installed("a").record().orElseThrow().locked());
        assertTrue(installed("b").record().orElseThrow().locked());
        assertEquals(Optional.empty(), changes.undoable(instance));
    }

    private void crashAfter(int steps) throws IOException, InterruptedException {
        var java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        var child = new ProcessBuilder(java, "-cp", System.getProperty("java.class.path"),
                CrashingChange.class.getName(), dir.toString(), Integer.toString(steps)).inheritIO().start();
        assertEquals(9, child.waitFor(), "the child did not reach step " + steps);
    }

    private Map<String, String> threeMods() throws IOException {
        for (var name : List.of("a", "b", "c")) {
            file("mods/" + name + ".jar", name);
            record(name, name + ".jar", "modrinth");
        }
        return snapshot();
    }

    private boolean hasCopies(String content) throws IOException {
        try (var paths = Files.walk(dir.resolve("undo"))) {
            return paths.filter(Files::isRegularFile).anyMatch(path -> {
                try {
                    return Files.readString(path).equals(content);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });
        }
    }

    @Test
    void aChangeKilledHalfwayIsRolledBack() throws Exception {
        var before = threeMods();
        for (var steps = 1; steps <= 6; steps++) {
            crashAfter(steps);
            assertFalse(before.equals(snapshot()), "nothing had changed at step " + steps);

            changes.recover(instance);

            assertEquals(before, snapshot(), "step " + steps);
        }
    }

    @Test
    void theNextChangeDoesNotThrowAwayAnUnfinishedOne() throws Exception {
        threeMods();
        crashAfter(3);

        apply(new Change.Toggle(installed("c"), false));

        assertEquals("a", snapshot().get("mods/a.jar"));
        assertEquals("b", snapshot().get("mods/b.jar"));
        assertEquals("c", snapshot().get("mods/c.jar.disabled"));
    }

    @Test
    void recoveryLeavesWhatChangedSinceTheCrashAndKeepsTheCopy() throws Exception {
        threeMods();
        crashAfter(6);
        file("mods/a.jar.disabled", "edited by someone else");

        changes.recover(instance);

        assertEquals("edited by someone else", snapshot().get("mods/a.jar.disabled"));
        assertEquals("b", snapshot().get("mods/b.jar"));
        assertTrue(hasCopies("a"), "the copy of the file that was not restored is kept");
    }

    // What Prism leaves after updating a mod that is still listed here with its old file.
    private Installed updatedOutside() throws IOException {
        file("mods/a-1.jar", "one");
        record("a", "a-1.jar", "modrinth");
        var listed = installed("a");
        Files.delete(mods().resolve("a-1.jar"));
        file("mods/a-2.jar", "two");
        record("a", "a-2.jar", "modrinth");
        return listed;
    }

    @Test
    void refusesToActOnAModThatChangedOutside() throws IOException {
        var listed = updatedOutside();
        var before = snapshot();

        assertEquals("changed_outside",
                code(() -> apply(put(InstallPlan.Action.REPLACE, "a", "a-3.jar", listed))));
        assertEquals("changed_outside", code(() -> apply(new Change.Remove(listed))));
        assertEquals("changed_outside", code(() -> apply(new Change.Toggle(listed, false))));
        assertEquals("changed_outside", code(() -> changes.lock(instance, ContentKind.MOD, listed, true)));

        assertEquals(before, snapshot());
    }

    @Test
    void refusesToInstallWhatWasInstalledMeanwhile() throws IOException {
        var install = put(InstallPlan.Action.INSTALL, "a", "a-2.jar", null);
        file("mods/a-1.jar", "one");
        record("a", "a-1.jar", "modrinth");
        var before = snapshot();

        assertEquals("changed_outside", code(() -> apply(install)));

        assertEquals(before, snapshot());
    }

    @Test
    void lockingAfterAChangeStillAllowsUndo() throws IOException {
        file("mods/a-1.jar", "old");
        record("a", "a-1.jar", "modrinth");
        var before = snapshot();
        apply(put(InstallPlan.Action.REPLACE, "a", "a-2.jar", installed("a")));

        changes.lock(instance, ContentKind.MOD, installed("a"), true);
        changes.undo(instance);

        assertEquals(before, snapshot());
    }

    private InstallPlan.Item fromCurseForge(String filename, String sum) throws IOException {
        var content = ("content of " + filename).getBytes(StandardCharsets.UTF_8);
        server.reply("/files/cf", 200, "application/java-archive", content);
        var right = Sums.of(Files.write(dir.resolve("expected"), content), "sha1");
        var version = new ProjectVersion(ModRecord.Source.CURSEFORGE, "20", "1", filename, filename, "release",
                "2026-01-02T00:00:00Z", "", List.of("forge"), List.of("1.20.1"), List.of(),
                new FileRef(server.uri() + "/files/cf", filename, "sha1", sum == null ? right : sum, content.length));
        var project = new Project(ModRecord.Source.CURSEFORGE, "1", "cf-mod", "cf-mod", "", "", "", "", 0, 0, "",
                List.of(), List.of(), Map.of(), "", "");
        return new InstallPlan.Item(InstallPlan.Action.INSTALL, project, version, Optional.empty());
    }

    @Test
    void verifiesASha1Download() throws IOException {
        apply(new Change.Put(fromCurseForge("cf.jar", null)));

        assertEquals(List.of("mods/.index/cf-mod.pw.toml", "mods/cf.jar"), List.copyOf(snapshot().keySet()));
        assertEquals(ModRecord.Source.CURSEFORGE, installed("cf-mod").record().orElseThrow().source());
    }

    @Test
    void refusesAWrongSha1() throws IOException {
        var wrong = fromCurseForge("cf.jar", "0".repeat(40));

        var error = assertThrows(ModrinthException.class, () -> apply(new Change.Put(wrong)));

        assertEquals("bad_download", error.code());
        assertEquals(List.of(), List.copyOf(snapshot().keySet()));
    }

    private InstallPlan.Item blockedOnCurseForge(String filename) throws IOException {
        return blockedOnCurseForge(filename, null);
    }

    private InstallPlan.Item blockedOnCurseForge(String filename, String sum) throws IOException {
        var item = fromCurseForge(filename, null);
        var version = item.version();
        var file = version.file();
        return new InstallPlan.Item(item.action(), item.project(), new ProjectVersion(version.source(), version.id(),
                version.projectId(), version.name(), version.number(), version.type(), version.published(),
                version.changelog(), version.loaders(), version.gameVersions(), version.dependencies(),
                new FileRef("", file.filename(), file.hashFormat(), sum == null ? file.hash() : sum, file.size())),
                item.current());
    }

    private Path downloaded(String name, String content) throws IOException {
        var folder = Files.createDirectories(dir.resolve("downloads"));
        return Files.writeString(folder.resolve(name), content);
    }

    @Test
    void installsFromALocalFileAndKeepsIt() throws IOException {
        var local = downloaded("cf (1).jar", "content of cf.jar");

        apply(put(InstallPlan.Action.INSTALL, "a", "a.jar", null),
                new Change.Put(blockedOnCurseForge("cf.jar"), Optional.of(local)));

        assertTrue(Files.exists(local));
        assertEquals(ModRecord.Source.CURSEFORGE, installed("cf-mod").record().orElseThrow().source());
        assertEquals("content of cf.jar", Files.readString(mods().resolve("cf.jar")));

        changes.undo(instance);

        assertEquals(List.of(), List.copyOf(snapshot().keySet()));
    }

    @Test
    void refusesALocalFileThatIsNotTheOne() throws IOException {
        var item = blockedOnCurseForge("cf.jar");
        var local = downloaded("cf.jar", "something else");

        var error = assertThrows(ModrinthException.class,
                () -> apply(new Change.Put(item, Optional.of(local))));

        assertEquals("bad_download", error.code());
        assertEquals(List.of(), List.copyOf(snapshot().keySet()));
    }

    @Test
    void installsALocalFileThatHasNoSumWhenItsSizeMatches() throws IOException {
        var item = blockedOnCurseForge("cf.jar", "");
        var shorter = downloaded("cf (1).jar", "content");

        var error = assertThrows(ModrinthException.class, () -> apply(new Change.Put(item, Optional.of(shorter))));
        assertEquals("bad_download", error.code());

        apply(new Change.Put(item, Optional.of(downloaded("cf.jar", "content of cf.jar"))));

        assertEquals("content of cf.jar", Files.readString(mods().resolve("cf.jar")));
    }

    @Test
    void changesNothingWhileAFileIsStillMissing() throws IOException {
        var item = blockedOnCurseForge("cf.jar");

        var error = assertThrows(ModrinthException.class,
                () -> apply(put(InstallPlan.Action.INSTALL, "a", "a.jar", null), new Change.Put(item)));

        assertEquals("blocked", error.code());
        assertEquals(List.of(), List.copyOf(snapshot().keySet()));
    }

    @Test
    void refusesAModThatCameMeanwhileFromCurseForge() throws IOException {
        var item = fromCurseForge("cf.jar", null);
        file("mods/other.jar", "other");
        record("other", "other.jar", "curseforge");

        var error = assertThrows(ModrinthException.class, () -> apply(new Change.Put(item)));

        assertEquals("changed_outside", error.code());
    }

    private Changes.Step write(Path file, String content) {
        return new Changes.Step(new Change.Write(file, content.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void aWriteIsTakenBackByUndo() throws IOException {
        file("options.txt", "old");
        var organize = instance.root().resolve(Organization.FILE);
        var nested = instance.gameDir().resolve("config/a/b.toml");

        changes.apply(instance, List.of(write(instance.gameDir().resolve("options.txt"), "new"),
                write(nested, "x"), write(organize, "{}")), "label");

        assertEquals("new", Files.readString(instance.gameDir().resolve("options.txt")));
        assertEquals("x", Files.readString(nested));
        assertEquals("{}", Files.readString(organize));

        changes.undo(instance);

        assertEquals("old", Files.readString(instance.gameDir().resolve("options.txt")));
        assertFalse(Files.exists(nested));
        assertFalse(Files.exists(organize));
    }

    @Test
    void oneChangeReachesSeveralFolders() throws IOException {
        file("mods/a.jar", "a");
        file("resourcepacks/p.zip", "p");
        var pack = Library.list(instance, ContentKind.RESOURCE_PACK).getFirst();

        changes.apply(instance, List.of(new Changes.Step(ContentKind.MOD, new Change.Remove(installed("a.jar"))),
                new Changes.Step(ContentKind.RESOURCE_PACK, new Change.Toggle(pack, false))), "label");

        assertFalse(Files.exists(mods().resolve("a.jar")));
        assertTrue(Files.exists(instance.gameDir().resolve("resourcepacks/p.zip.disabled")));

        changes.undo(instance);

        assertTrue(Files.exists(mods().resolve("a.jar")));
        assertTrue(Files.exists(instance.gameDir().resolve("resourcepacks/p.zip")));
    }

    @Test
    void aFailedStepLeavesNothingWritten() throws IOException {
        file("options.txt", "old");
        var item = item(InstallPlan.Action.INSTALL, "a", "a.jar", null);
        server.reply("/files/a", 404, "text/plain", new byte[0]);

        assertThrows(ModrinthException.class, () -> changes.apply(instance, List.of(
                write(instance.gameDir().resolve("options.txt"), "new"),
                new Changes.Step(ContentKind.MOD, new Change.Put(item))), "label"));

        assertEquals("old", Files.readString(instance.gameDir().resolve("options.txt")));
    }

    @Test
    void refusesToWriteOutsideTheInstanceOrOverAFolder() throws IOException {
        var outside = Files.createDirectories(dir.resolve("outside"));
        Files.createSymbolicLink(instance.gameDir().resolve("config"), outside);
        Files.createDirectories(instance.gameDir().resolve("options.txt"));

        for (var target : List.of(dir.resolve("x.txt"), instance.gameDir().resolve("../../x.txt"),
                instance.gameDir().resolve("config/x.txt"), instance.gameDir().resolve("options.txt"))) {
            assertEquals("disk_error", code(() -> changes.apply(instance, List.of(write(target, "x")), "label")));
        }
        assertFalse(Files.exists(dir.resolve("x.txt")));
        assertFalse(Files.exists(outside.resolve("x.txt")));
        assertTrue(Files.isDirectory(instance.gameDir().resolve("options.txt")));
    }

    @Test
    void aPutCanLeaveTheModDisabledWithTheRecordItHad() throws IOException {
        var item = item(InstallPlan.Action.INSTALL, "a", "a.jar", null);
        var record = ModRecord.of(item.project(), item.version(), "a.jar");
        record.setLocked(true);

        apply(new Change.Put(item, Optional.empty(), Optional.of(false), Optional.of(record)));

        assertTrue(Files.exists(mods().resolve("a.jar.disabled")));
        assertEquals(record.toToml(), Files.readString(mods().resolve(".index/a.pw.toml")));
    }

    @Test
    void undoDoesNotMindTheOrganisationTheProgramRewroteSince() throws IOException {
        var organize = instance.root().resolve(Organization.FILE);
        Files.writeString(organize, "before");
        changes.apply(instance, List.of(write(organize, "restored")), "label");
        Files.writeString(organize, "a group was closed");

        changes.undo(instance);

        assertEquals("before", Files.readString(organize));
    }

    @Test
    void aFileMayTakeTheNameOfOneBeingRemoved() throws IOException {
        file("mods/foo.jar", "newer");
        file("mods/foo.jar.disabled", "older");
        var listed = Library.list(instance, ContentKind.MOD);
        var enabled = listed.stream().filter(Installed::enabled).findFirst().orElseThrow();
        var disabled = listed.stream().filter(item -> !item.enabled()).findFirst().orElseThrow();

        apply(new Change.Remove(enabled), new Change.Toggle(disabled, true));

        assertEquals("older", Files.readString(mods().resolve("foo.jar")));
        assertFalse(Files.exists(mods().resolve("foo.jar.disabled")));
    }

    private static final String FOLDER_A = """
            {"shelves":{"MOD":{"folders":[{"id":"1","name":"A","parent":""}]}}}""";

    @Test
    void undoKeepsTheNotesWrittenSince() throws IOException {
        var organize = instance.root().resolve(Organization.FILE);
        Files.writeString(organize, FOLDER_A);
        var changed = FOLDER_A.replace("\"A\"", "\"B\"");
        changes.apply(instance, List.of(write(organize, changed)), "label");
        Files.writeString(organize, changed.replace("}]}}}", "}],\"notes\":{\"modrinth:a\":\"since\"}}}}"));

        changes.undo(instance);

        var now = Files.readString(organize);
        assertTrue(now.contains("\"A\"") && now.contains("since") && !now.contains("\"B\""), now);
    }

    @Test
    void undoKeepsNotesWhenThereWasNoFileBefore() throws IOException {
        var organize = instance.root().resolve(Organization.FILE);
        changes.apply(instance, List.of(write(organize, FOLDER_A)), "label");
        Files.writeString(organize, FOLDER_A.replace("}]}}}", "}],\"notes\":{\"modrinth:a\":\"since\"}}}}"));

        changes.undo(instance);

        var now = Files.readString(organize);
        assertTrue(now.contains("since") && !now.contains("\"A\""), now);
    }

    @Test
    void a_dependency_goes_into_its_own_folder() {
        var mod = put(InstallPlan.Action.INSTALL, "sodium", "sodium.jar", null);
        var item = item(InstallPlan.Action.INSTALL, "fluid", "fluid.zip", null);
        var pack = new Change.Put(new InstallPlan.Item(item.action(), item.project(), item.version(), item.current(),
                ContentKind.RESOURCE_PACK));
        var before = snapshot();

        apply(mod, pack);

        assertTrue(Files.exists(instance.folder(ContentKind.RESOURCE_PACK).resolve("fluid.zip")));
        assertTrue(Files.exists(instance.folder(ContentKind.RESOURCE_PACK).resolve(".index/fluid.pw.toml")));
        assertTrue(Files.exists(mods().resolve("sodium.jar")));

        changes.undo(instance);

        assertEquals(before, snapshot());
    }
}
