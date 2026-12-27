package com.birblabs.crows.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.birblabs.crows.modpack.Checkup;
import com.birblabs.crows.account.FakeServer;
import com.birblabs.crows.app.view.ModpacksState;
import com.birblabs.crows.app.view.Start;
import com.birblabs.crows.modpack.Changes;
import com.birblabs.crows.modpack.ContentKind;
import com.birblabs.crows.modpack.ModCollection;
import com.birblabs.crows.modpack.CurseForgeClient;
import com.birblabs.crows.modpack.Discovery;
import com.birblabs.crows.modpack.History;
import com.birblabs.crows.modpack.Installed;
import com.birblabs.crows.modpack.InstanceGroups;
import com.birblabs.crows.modpack.PrismGroups;
import com.birblabs.crows.modpack.Instance;
import com.birblabs.crows.modpack.Instances;
import com.birblabs.crows.modpack.ItemKeys;
import com.birblabs.crows.modpack.Tag;
import com.birblabs.crows.modpack.TagGroup;
import com.birblabs.crows.modpack.Loader;
import com.birblabs.crows.modpack.MetaClient;
import com.birblabs.crows.modpack.ModRecord;
import com.birblabs.crows.modpack.ModrinthClient;
import com.birblabs.crows.modpack.Sums;
import com.birblabs.crows.modpack.Planner;
import com.birblabs.crows.modpack.SearchFilters;
import com.birblabs.crows.modpack.SearchQuery;
import com.birblabs.crows.modpack.SearchSort;
import com.birblabs.crows.modpack.SearchTag;
import com.birblabs.crows.modpack.ProjectRef;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingQueue;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ModpacksControllerTest {
    private final FakeServer server = new FakeServer();
    private final LinkedBlockingQueue<Runnable> ui = new LinkedBlockingQueue<>();
    private ModpacksController controller;
    private boolean running;
    private Executor details = Runnable::run;
    private Executor worker = Runnable::run;
    private Executor identifier = Runnable::run;
    private ModRecord.Source preferred = ModRecord.Source.MODRINTH;

    @TempDir
    Path dir;

    private CurseForgeClient forge;

    private UserIcons userIcons;

    @BeforeEach
    void start() throws IOException {
        instance("alpha", "Alpha");
        mod("alpha", "a", "a-1.jar");
        var client = new ModrinthClient(server.uri(), "tests");
        forge = new CurseForgeClient(server::uri, () -> "session", "tests");
        userIcons = new UserIcons(dir.resolve("user-icons"));
        controller = new ModpacksController(new Instances(dir.resolve("instances"), dir.resolve("own")),
                new Planner(client, forge, () -> preferred), new Changes(dir.resolve("undo"), client, target -> running),
                new Discovery(client, forge, () -> preferred),
                Map.of(ModRecord.Source.MODRINTH, client, ModRecord.Source.CURSEFORGE, forge),
                new MetaClient(server.uri(), "tests"), () -> preferred, dir.resolve("downloads"), dir.resolve("library.json"), userIcons, task -> worker.execute(task),
                task -> details.execute(task), task -> identifier.execute(task), ui::add, () -> {});
        server.json("/versions", 200, "[]");
    }

    @AfterEach
    void stop() {
        server.close();
    }

    private Path mods(String folder) {
        return dir.resolve("instances/" + folder + "/minecraft/mods");
    }

    private void instance(String folder, String name) throws IOException {
        Files.createDirectories(mods(folder));
        var root = dir.resolve("instances/" + folder);
        Files.writeString(root.resolve("instance.cfg"), "[General]\nname=" + name + "\n");
        Files.writeString(root.resolve("mmc-pack.json"), """
                {"components":[{"uid":"net.minecraft","version":"1.20.1"},
                               {"uid":"net.minecraftforge","version":"47.4.10"}],"formatVersion":1}""");
    }

    private void mod(String folder, String id, String filename, String... requires) throws IOException {
        Files.writeString(mods(folder).resolve(filename), filename);
        var dependencies = new StringBuilder();
        for (var required : requires) {
            dependencies.append("[[x-prismlauncher-dependencies]]\naddonId = '%s'\ntype = 'REQUIRED'\n"
                    .formatted(required));
        }
        var index = Files.createDirectories(mods(folder).resolve(".index"));
        Files.writeString(index.resolve(id + ".pw.toml"), """
                filename = '%s'
                name = '%s'
                x-prismlauncher-release-type = 'release'
                [update.modrinth]
                mod-id = '%s'
                version = '%s-1'
                %s""".formatted(filename, id.toUpperCase(), id, id, dependencies));
    }

    private String version(String project, String id, String published) {
        var content = (id + ".jar").getBytes(StandardCharsets.UTF_8);
        server.reply("/files/" + id, 200, "application/java-archive", content);
        try {
            var sha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-512").digest(content));
            return """
                    {"id":"%s","project_id":"%s","name":"%s","version_number":"%s","version_type":"release",
                     "date_published":"%s","loaders":["forge"],"game_versions":["1.20.1"],"dependencies":[],
                     "files":[{"url":"%s/files/%s","filename":"%s.jar","primary":true,"size":1,
                               "hashes":{"sha512":"%s"}}]}"""
                    .formatted(id, project, id, id, published, server.uri(), id, id, sha);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private void catalogue(String id) {
        server.json("/projects", 200,
                "[{\"id\":\"%s\",\"slug\":\"%s\",\"title\":\"%s\"}]".formatted(id, id, id.toUpperCase()));
    }

    private void offersB() {
        catalogue("b");
        server.json("/project/b/version", 200, "[" + version("b", "b-1", "2026-01-01T00:00:00Z") + "]");
    }

    private void drain() {
        for (var task = ui.poll(); task != null; task = ui.poll()) {
            task.run();
        }
    }

    private ModpacksState.Open open() {
        return controller.state().open();
    }

    private void openAlpha() {
        controller.refresh();
        drain();
        controller.open(controller.state().instances().getFirst().instance());
        drain();
    }

    private Installed installed(String title) {
        return open().installed().stream().filter(item -> item.title().equals(title)).findFirst().orElseThrow();
    }

    private List<String> titles() {
        return open().installed().stream().map(Installed::title).toList();
    }

    private String folder(String name) {
        return open().shelf().folders().stream().filter(folder -> folder.name().equals(name)).findFirst()
                .orElseThrow().id();
    }

    @Test
    void namesAreLookedUpApartFromTheQueueThatListsFiles() {
        var later = new ArrayList<Runnable>();
        identifier = later::add;

        openAlpha();

        assertEquals(List.of("A"), titles());
        assertEquals(0, asked("/projects"));
        later.forEach(Runnable::run);
        drain();
        assertTrue(asked("/projects") > 0);
    }

    @Test
    void namesOfAnInstanceAlreadyLeftAreNotAskedFor() {
        var later = new ArrayList<Runnable>();
        identifier = later::add;
        openAlpha();
        controller.close();
        drain();

        var before = server.requests.size();
        later.forEach(Runnable::run);
        drain();

        assertEquals(before, server.requests.size());
    }

    @Test
    void aFolderSurvivesReopeningTheInstance() throws IOException {
        openAlpha();
        controller.createFolder("", "Perf");
        controller.moveToFolder(List.of(installed("A")), folder("Perf"));
        controller.openGroup("folder:x", false);

        controller.close();
        drain();
        controller.open(controller.state().instances().getFirst().instance());
        drain();

        assertEquals(folder("Perf"), open().shelf().folderOf(List.of("modrinth:a")));
        assertEquals(Set.of("folder:x"), open().shelf().closed());
        assertTrue(Files.exists(dir.resolve("instances/alpha/crows-organize.json")));
    }

    @Test
    void aTakenFolderNameIsExplained() {
        openAlpha();
        controller.createFolder("", "Perf");

        controller.createFolder("", "perf");

        assertEquals("error.folder_name", controller.state().messageKey());
        assertEquals(1, open().shelf().folders().size());
    }

    @Test
    void switchingAGroupIsOneUndoStep() throws IOException {
        mod("alpha", "c", "c.jar");
        openAlpha();

        controller.enableAll(open().installed(), false);
        drain();

        assertEquals(List.of(false, false), open().installed().stream().map(Installed::enabled).toList());

        controller.undo();
        drain();

        assertEquals(List.of(true, true), open().installed().stream().map(Installed::enabled).toList());
        assertNull(open().undoable());
    }

    @Test
    void switchingWhatIsAlreadyThereChangesNothing() {
        openAlpha();

        controller.enableAll(open().installed(), true);
        drain();

        assertNull(open().undoable());
    }

    @Test
    void aDamagedOrganisationFileIsReportedAndKept() throws IOException {
        Files.writeString(dir.resolve("instances/alpha/crows-organize.json"), "{oops");

        openAlpha();

        assertEquals("error.organize_damaged", controller.state().messageKey());
        assertEquals("{oops", Files.readString(dir.resolve("instances/alpha/crows-organize.json.broken-1")));
        assertEquals(List.of(), open().shelf().folders());
    }

    @Test
    void aTagFollowsTheModToAnotherInstance() throws IOException {
        instance("beta", "Beta");
        mod("beta", "a", "a-2.jar");
        openAlpha();
        controller.saveTag(new Tag("", "Perf", 0, ""));
        var tag = controller.state().library().tags().getFirst().id();

        controller.tag(List.of(installed("A")), tag, true);
        controller.close();
        drain();
        controller.open(controller.state().instances().get(1).instance());
        drain();

        var item = open().installed().getFirst();
        assertEquals("Perf", controller.state().library()
                .tagsOf(ItemKeys.read(item, Optional.empty())).getFirst().name());
        assertTrue(Files.exists(dir.resolve("library.json")));
    }

    @Test
    void groupsAreKeptReorderedAndDeleted() throws IOException {
        openAlpha();

        controller.saveGroup(new TagGroup("", "Kind", "#112233", "line.star"));
        controller.saveGroup(new TagGroup("", "Mood", "#445566", "line.leaf"));
        var groups = controller.state().library().groups();
        controller.moveGroup(groups.get(1).id(), 0);
        controller.deleteGroup(groups.get(0).id());

        assertEquals(List.of("Mood", ""),
                controller.state().library().groups().stream().map(TagGroup::name).toList());
        assertTrue(Files.readString(dir.resolve("library.json")).contains("Mood"));
        controller.saveGroup(new TagGroup("", "mood", "", ""));
        assertEquals("error.group_name", controller.state().messageKey());

        // A field losing focus may still save the group just deleted.
        controller.saveGroup(new TagGroup(groups.get(0).id(), "Kind", "#112233", "line.star"));
        assertEquals(List.of("Mood", ""),
                controller.state().library().groups().stream().map(TagGroup::name).toList());
    }

    @Test
    void aTakenTagNameIsExplained() {
        openAlpha();
        controller.saveTag(new Tag("", "Perf", 0, ""));

        controller.saveTag(new Tag("", "perf", 0, ""));

        assertEquals("error.tag_name", controller.state().messageKey());
    }

    private String collection() {
        return controller.state().library().collections().getFirst().id();
    }

    @Test
    void unrecordedFilesStayOutAndAreCounted() throws IOException {
        Files.writeString(mods("alpha").resolve("x.jar"), "x");
        openAlpha();

        controller.collect("", "Kit", open().installed());

        var made = controller.state().library().collections().getFirst();
        assertEquals("Kit", made.name());
        assertEquals(List.of("A"), made.entries().stream().map(ModCollection.Entry::name).toList());
        assertEquals("modpacks.collect_skipped", controller.state().messageKey());
        assertEquals("1", controller.state().messageArg());
    }

    @Test
    void installingACollectionAsksBeforeChanging() {
        openAlpha();
        controller.close();
        drain();
        offersB();
        controller.createCollection("Kit");
        controller.collectProject(collection(), "", onModrinth("b"), "B");

        controller.installCollection(collection(), ContentKind.MOD,
                controller.state().instances().getFirst().instance());
        drain();

        assertEquals("B", open().pending().items().getFirst().project().title());
        assertEquals(List.of("A"), titles());
        assertFalse(Files.exists(mods("alpha").resolve("b-1.jar")));
    }

    @Test
    void theEntriesOfACollectionGetTheirDetails() {
        controller.createCollection("Kit");
        controller.collectProject(collection(), "", onModrinth("b"), "B");
        catalogue("b");

        controller.describeEntries(collection());
        drain();

        assertEquals("B", controller.state().about().get(onModrinth("b")).title());
    }

    @Test
    void listsInstancesAndOpensOne() {
        controller.refresh();
        assertTrue(controller.state().busy());
        drain();

        var summary = controller.state().instances().getFirst();
        assertEquals("Alpha", summary.instance().name());
        assertEquals(1, summary.mods());
        assertFalse(controller.state().busy());

        controller.open(summary.instance());
        drain();

        assertEquals(List.of("A"), titles());
    }

    @Test
    void installingAsksForConfirmationFirst() {
        openAlpha();
        offersB();

        controller.install(onModrinth("b"), null);
        drain();

        assertEquals("B", open().pending().items().getFirst().project().title());
        assertFalse(Files.exists(mods("alpha").resolve("b-1.jar")));

        controller.confirm();
        drain();

        assertNull(open().pending());
        assertTrue(Files.exists(mods("alpha").resolve("b-1.jar")));
        assertEquals(List.of("A", "B"), titles());
        assertEquals("B", open().undoable());
    }

    @Test
    void undoNamesOnlyTheFirstOfManyItems() {
        assertEquals("B", ModpacksController.label(List.of("B")));
        assertEquals("B, C", ModpacksController.label(List.of("B", "C")));
        assertEquals("B +2", ModpacksController.label(List.of("B", "C", "D")));
    }

    @Test
    void offersUndoAfterAChange() {
        openAlpha();

        controller.enable(installed("A"), false);
        drain();

        assertFalse(installed("A").enabled());
        assertEquals("A", open().undoable());

        controller.undo();
        drain();

        assertTrue(installed("A").enabled());
        assertNull(open().undoable());
    }

    @Test
    void removingANeededModWarnsAndWaits() throws IOException {
        mod("alpha", "c", "c.jar", "a");
        openAlpha();

        controller.remove(installed("A"));
        drain();

        assertEquals(List.of("C"), open().warnings());
        assertEquals(List.of("A", "C"), titles());

        controller.remove(installed("A"));
        drain();

        assertEquals(List.of("C"), titles());
        assertEquals(List.of(), open().warnings());
    }

    @Test
    void removingAPackAModNeedsWarns() throws IOException {
        mod("alpha", "c", "c.jar", "pack");
        var index = Files.createDirectories(mods("alpha").resolveSibling("resourcepacks").resolve(".index"));
        Files.writeString(index.resolveSibling("pack.zip"), "p");
        Files.writeString(index.resolve("pack.pw.toml"),
                "filename = 'pack.zip'\nname = 'Pack'\n[update.modrinth]\nmod-id = 'pack'\nversion = 'pack-1'\n");
        openAlpha();
        controller.kind(ContentKind.RESOURCE_PACK);
        drain();

        controller.remove(installed("Pack"));
        drain();

        assertEquals(List.of("C"), open().warnings());
    }

    @Test
    void removingSeveralIsOneUndoStep() throws IOException {
        mod("alpha", "c", "c.jar");
        openAlpha();

        controller.remove(open().installed());
        drain();

        assertEquals(List.of(), titles());

        controller.undo();
        drain();

        assertEquals(List.of("A", "C"), titles());
        assertNull(open().undoable());
    }

    @Test
    void removingSeveralWarnsOnlyAboutWhatStays() throws IOException {
        mod("alpha", "c", "c.jar", "a");
        mod("alpha", "d", "d.jar");
        openAlpha();

        controller.remove(List.of(installed("A"), installed("D")));
        drain();

        assertEquals(List.of("C"), open().warnings());
        assertEquals(List.of("A", "C", "D"), titles());

        controller.remove(List.of(installed("A"), installed("D")));
        drain();

        assertEquals(List.of("C"), titles());
    }

    @Test
    void removingAModTogetherWithWhatNeedsItDoesNotWarn() throws IOException {
        mod("alpha", "c", "c.jar", "a");
        openAlpha();

        controller.remove(List.of(installed("A"), installed("C")));
        drain();

        assertEquals(List.of(), titles());
    }

    @Test
    void updatingSeveralLeavesALockedOneAlone() throws IOException {
        openAlpha();
        var current = version("a", "a-1", "2026-01-01T00:00:00Z");
        var newer = version("a", "a-2", "2026-02-01T00:00:00Z");
        var hash = Sums.of(mods("alpha").resolve("a-1.jar"), "sha512");
        server.json("/version_files", 200, "{\"%s\":%s}".formatted(hash, current));
        server.json("/version_files/update", 200, "{\"%s\":%s}".formatted(hash, newer));
        catalogue("a");
        controller.lock(installed("A"), true);
        drain();
        controller.checkUpdates();
        drain();

        controller.update(open().installed());
        drain();

        assertNull(open().pending());
        controller.lock(installed("A"), false);
        drain();
        controller.checkUpdates();
        drain();
        controller.update(open().installed());
        drain();
        controller.confirm();
        drain();

        assertTrue(Files.exists(mods("alpha").resolve("a-2.jar")));
    }

    @Test
    void updatesWaitForConfirmationAndALockedModDropsOut() throws IOException {
        openAlpha();
        var current = version("a", "a-1", "2026-01-01T00:00:00Z");
        var newer = version("a", "a-2", "2026-02-01T00:00:00Z");
        var hash = Sums.of(mods("alpha").resolve("a-1.jar"), "sha512");
        server.json("/version_files", 200, "{\"%s\":%s}".formatted(hash, current));
        server.json("/version_files/update", 200, "{\"%s\":%s}".formatted(hash, newer));
        catalogue("a");

        controller.checkUpdates();
        drain();
        assertEquals(1, open().updates().size());

        controller.lock(installed("A"), true);
        drain();
        assertEquals(0, open().updates().size());

        controller.lock(installed("A"), false);
        drain();
        controller.checkUpdates();
        drain();
        controller.updateAll();
        drain();
        controller.confirm();
        drain();

        assertTrue(Files.exists(mods("alpha").resolve("a-2.jar")));
        assertFalse(Files.exists(mods("alpha").resolve("a-1.jar")));
        assertEquals(0, open().updates().size());
    }

    @Test
    void saysWhenEverythingIsUpToDate() {
        openAlpha();
        server.json("/version_files", 200, "{}");
        server.json("/version_files/update", 200, "{}");
        server.json("/projects", 200, "[]");

        controller.checkUpdates();
        drain();

        assertEquals("modpacks.up_to_date", controller.state().messageKey());
    }

    @Test
    void namesModsThatCameWithoutARecord() throws IOException {
        Files.writeString(mods("alpha").resolve("zz.jar"), "zz");
        var hash = Sums.of(mods("alpha").resolve("zz.jar"), "sha512");
        server.json("/version_files", 200, "{\"%s\":%s}".formatted(hash, version("z", "z-1", "2026-01-01T00:00:00Z")));
        catalogue("z");

        openAlpha();

        assertEquals(List.of("A", "Z"), titles());
        assertFalse(Files.exists(mods("alpha").resolve(".index/z.pw.toml")));
    }

    @Test
    void aSlowReplyForAClosedInstanceIsIgnored() throws IOException {
        instance("beta", "Beta");
        controller.refresh();
        drain();
        var alpha = controller.state().instances().get(0).instance();
        var beta = controller.state().instances().get(1).instance();

        controller.open(alpha);
        controller.open(beta);
        drain();
        assertEquals(List.of(), titles());

        controller.open(alpha);
        controller.close();
        drain();
        assertNull(open());
        assertFalse(controller.state().busy());
    }

    @Test
    void showsOfflineWithoutLosingTheList() {
        openAlpha();
        server.close();

        controller.searching(true);
        drain();

        assertEquals("error.offline", controller.state().messageKey());
        assertEquals(List.of("A"), titles());
        assertFalse(controller.state().busy());
    }

    @Test
    void createsAndOpensTheNewInstance() {
        server.json("/net.minecraft/index.json", 200, """
                {"versions":[{"version":"1.20.1","type":"release","releaseTime":"2023-06-12T00:00:00+00:00"}]}""");
        server.json("/net.minecraftforge/index.json", 200, """
                {"versions":[{"version":"47.4.10","recommended":true,"releaseTime":"2025-01-01T00:00:00+00:00",
                              "requires":[{"uid":"net.minecraft","equals":"1.20.1"}]}]}""");

        controller.newInstance();
        drain();
        assertEquals("1.20.1", controller.state().draft().minecraft());

        controller.choose("1.20.1", Loader.FORGE, null);
        drain();
        assertEquals("47.4.10", controller.state().draft().loaderVersion());

        controller.create(" ", "default", "", "");
        drain();
        assertEquals("error.invalid_name", controller.state().messageKey());

        controller.create("My pack", "default", "", "");
        drain();

        assertNull(controller.state().draft());
        assertEquals("My pack", open().instance().name());
        assertEquals("47.4.10", open().instance().loaderVersion());
        assertEquals(2, controller.state().instances().size());
    }

    @Test
    void errorsBecomeMessages() throws IOException {
        openAlpha();

        running = true;
        controller.enable(installed("A"), false);
        drain();
        assertEquals("error.instance_running", controller.state().messageKey());
        running = false;

        controller.enable(installed("A"), false);
        drain();
        Files.writeString(mods("alpha").resolve("a-1.jar.disabled"), "changed outside");
        controller.undo();
        drain();
        assertEquals("error.undo_conflict", controller.state().messageKey());

        offersB();
        controller.install(onModrinth("b"), null);
        drain();
        server.json("/files/b-1", 500, "no");
        controller.confirm();
        drain();
        assertEquals("error.server_error", controller.state().messageKey());

        server.reply("/search", 200, "text/html", "<html>".getBytes(StandardCharsets.UTF_8));
        server.reply("/api/curseforge/search", 200, "text/html", "<html>".getBytes(StandardCharsets.UTF_8));
        controller.search("x");
        drain();
        assertEquals("error.server_error", controller.state().messageKey());
    }

    // The layout the change engine leaves behind when the program dies between removing a file and finishing.
    private void unfinishedRemoval() throws IOException, NoSuchAlgorithmException {
        var root = dir.resolve("instances/alpha").toAbsolutePath().normalize().toString();
        var slot = dir.resolve("undo").resolve(HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(root.getBytes(StandardCharsets.UTF_8))));
        var pending = Files.createDirectories(slot.resolve("new"));
        Files.move(mods("alpha").resolve("a-1.jar"), pending.resolve("0"));
        Files.writeString(pending.resolve("journal.json"),
                "{\"label\":\"x\",\"entries\":[{\"path\":\"mods/a-1.jar\",\"backup\":\"0\"}]}");
    }

    @Test
    void putsBackAnUnfinishedChangeWhenTheProgramStarts() throws Exception {
        unfinishedRemoval();

        controller.recover();

        assertTrue(Files.exists(mods("alpha").resolve("a-1.jar")));
    }

    @Test
    void putsBackAnUnfinishedChangeBeforeListing() throws Exception {
        unfinishedRemoval();

        controller.refresh();
        drain();

        assertEquals(1, controller.state().instances().getFirst().mods());
        assertTrue(Files.exists(mods("alpha").resolve("a-1.jar")));
    }

    @Test
    void readsTheListAgainWhenPrismChangedTheModMeanwhile() throws IOException {
        openAlpha();
        var listed = installed("A");
        Files.delete(mods("alpha").resolve("a-1.jar"));
        mod("alpha", "a", "a-2.jar");

        controller.remove(listed);
        drain();

        assertEquals("error.changed_outside", controller.state().messageKey());
        assertEquals("a-2.jar", installed("A").filename());
    }

    @Test
    void showsWhatPrismDidWhenTheWindowComesBack() throws IOException {
        openAlpha();
        mod("alpha", "z", "z.jar");

        controller.sync();

        assertFalse(controller.state().busy(), "reading in the background must not block the screen");
        drain();
        assertEquals(List.of("A", "Z"), titles());
    }

    @Test
    void showsAnInstanceMadeInPrismWhenTheWindowComesBack() throws IOException {
        controller.refresh();
        drain();
        instance("beta", "Beta");

        controller.sync();
        drain();

        assertEquals(2, controller.state().instances().size());
    }

    @Test
    void aChangeThatFailsIsReportedAfterLeavingTheInstance() throws IOException {
        openAlpha();
        offersB();
        controller.install(onModrinth("b"), null);
        drain();
        server.json("/files/b-1", 500, "no");

        controller.confirm();
        controller.close();
        drain();

        assertEquals("error.server_error", controller.state().messageKey());
    }

    @Test
    void aChangeRefusedForOutsideEditsIsReportedAfterLeavingTheInstance() throws IOException {
        openAlpha();
        var listed = installed("A");
        Files.delete(mods("alpha").resolve("a-1.jar"));

        controller.enable(listed, false);
        controller.close();
        drain();

        assertEquals("error.changed_outside", controller.state().messageKey());
    }

    @Test
    void doesNotSearchModsForAnInstanceWithoutALoader() throws IOException {
        Files.writeString(dir.resolve("instances/alpha/mmc-pack.json"),
                "{\"components\":[{\"uid\":\"net.minecraft\",\"version\":\"1.20.1\"}]}");
        openAlpha();

        controller.searching(true);
        drain();

        assertEquals("error.no_loader", controller.state().messageKey());
        assertEquals(List.of(), open().results());
        assertTrue(server.requests.stream().noneMatch(request -> request.toString().contains("/search")));
    }

    @Test
    void aBrokenIconKeyDoesNotHideTheInstances() throws IOException {
        instance("beta", "Beta");
        Files.writeString(dir.resolve("instances/beta/instance.cfg"), "[General]\nname=Beta\niconKey=a\\x0\n");

        controller.refresh();
        drain();

        var listed = controller.state().instances();
        assertEquals(List.of("Alpha", "Beta"), listed.stream().map(summary -> summary.instance().name()).toList());
        assertEquals(Optional.empty(), listed.getLast().icon());
    }

    @Test
    void anUnreadableModsFolderDoesNotHideTheInstances() throws IOException {
        assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("posix"));
        instance("beta", "Beta");
        Files.setPosixFilePermissions(mods("beta"), Set.of());
        try {
            controller.refresh();
            drain();

            var listed = controller.state().instances();
            assertEquals(List.of("Alpha", "Beta"), listed.stream().map(summary -> summary.instance().name()).toList());
            assertEquals(1, listed.getFirst().mods());
            assertEquals(-1, listed.getLast().mods());
        } finally {
            Files.setPosixFilePermissions(mods("beta"), PosixFilePermissions.fromString("rwxr-xr-x"));
        }
    }

    private static ProjectRef onModrinth(String id) {
        return new ProjectRef(ModRecord.Source.MODRINTH, id);
    }

    private static ProjectRef onCurseForge(int id) {
        return new ProjectRef(ModRecord.Source.CURSEFORGE, Integer.toString(id));
    }

    private static String forgeMod(int id, String slug) {
        return "{\"id\":%d,\"slug\":\"%s\",\"name\":\"%s\"}".formatted(id, slug, slug.toUpperCase());
    }

    private static String forgeFile(int id, int mod, String sha1, long size, String url, int... requires) {
        var dependencies = IntStream.of(requires)
                .mapToObj(needed -> "{\"modId\":" + needed + ",\"relationType\":3}")
                .collect(Collectors.joining(","));
        return """
                {"id":%d,"modId":%d,"displayName":"f%d","fileName":"f%d.jar","releaseType":1,
                 "fileDate":"2026-01-01T00:00:00Z","fileLength":%d,"downloadUrl":%s,
                 "hashes":[{"value":"%s","algo":1}],"gameVersions":["1.20.1","Forge"],"dependencies":[%s]}"""
                .formatted(id, mod, id, id, size, url == null ? "null" : "\"" + url + "\"", sha1, dependencies);
    }

    private void forgeSearch(String... mods) {
        server.json("/api/curseforge/search", 200, "{\"data\":[" + String.join(",", mods) + "]}");
    }

    private void forgePage(int id, String slug, String... files) {
        server.json("/api/curseforge/mods/" + id, 200, "{\"data\":" + forgeMod(id, slug) + "}");
        server.json("/api/curseforge/mods/" + id + "/description", 200, "{\"data\":\"<p>x</p>\"}");
        server.json("/api/curseforge/mods/" + id + "/files", 200, "{\"data\":[" + String.join(",", files) + "]}");
    }

    private void modrinthPage(String id, String... versions) {
        server.json("/project/" + id, 200,
                "{\"id\":\"%s\",\"slug\":\"%s\",\"title\":\"%s\"}".formatted(id, id, id.toUpperCase()));
        server.json("/project/" + id + "/members", 200, "[]");
        server.json("/project/" + id + "/version", 200, "[" + String.join(",", versions) + "]");
    }

    private static String hits(String... slugs) {
        return "{\"hits\":[" + Stream.of(slugs)
                .map(slug -> "{\"project_id\":\"%s\",\"slug\":\"%s\",\"title\":\"%s\"}"
                        .formatted(slug, slug, slug.toUpperCase()))
                .collect(Collectors.joining(",")) + "]}";
    }

    private List<String> found() {
        return open().results().stream().map(entry -> entry.shown().slug()).toList();
    }

    private long asked(String part) {
        return server.requests.stream().filter(request -> request.path().contains(part)).count();
    }

    @Test
    void searchShowsOneListAndSaysWhoIsMissing() {
        openAlpha();
        server.json("/search", 200, hits("b"));
        forgeSearch(forgeMod(5, "b"), forgeMod(6, "c"));
        server.json("/projects", 200, "[]");

        controller.searching(true);
        drain();

        assertEquals(List.of("b", "c"), found());
        assertEquals(Optional.of(onCurseForge(5)), open().results().getFirst().other());
        assertEquals(Map.of(), open().missing());
        assertFalse(open().further());

        server.json("/api/curseforge/search", 503, "{}");
        controller.search("b");
        drain();

        assertEquals(List.of("b"), found());
        assertEquals(Map.of("curseforge", "curseforge_unavailable"), open().missing());
        assertNull(controller.state().messageKey());
    }

    @Test
    void theFiltersGoToTheSitesAndStayWithTheInstance() {
        server.json("/net.minecraft/index.json", 200, """
                {"versions":[{"version":"1.20.1","type":"release","releaseTime":"2023-06-12T00:00:00+00:00"},
                             {"version":"1.21.1","type":"release","releaseTime":"2024-08-08T00:00:00+00:00"}]}""");
        server.json("/tag/category", 200, "[{\"name\":\"magic\",\"project_type\":\"mod\"}]");
        server.json("/api/curseforge/categories", 200, "{\"data\":[{\"id\":419,\"name\":\"Magic\"}]}");
        server.json("/search", 200, hits("b"));
        server.json("/projects", 200, "[]");
        forgeSearch();
        openAlpha();

        controller.searching(true);
        drain();

        var search = open().search();
        assertEquals(SearchFilters.of("1.20.1", Optional.of(Loader.FORGE)), search.filters());
        assertEquals(List.of("1.21.1", "1.20.1"), search.versions());
        assertEquals(List.of(new SearchTag("Magic", "magic", null), new SearchTag("Magic", null, 419)),
                search.tags());

        var wanted = search.filters().withMinecraft(List.of("1.21.1")).withSort(SearchSort.UPDATED);
        controller.filters(wanted);
        drain();

        assertEquals(wanted, open().search().filters());
        assertEquals(1, asked("index=updated"));
        assertEquals(1, asked("sortField=3&"));

        controller.close();
        openAlpha();
        controller.searching(true);
        drain();

        assertEquals(wanted, open().search().filters());
    }

    @Test
    void aCategoryListMissingASiteIsAskedAgain() {
        server.json("/tag/category", 200, "[{\"name\":\"magic\",\"project_type\":\"mod\"}]");
        server.json("/api/curseforge/categories", 500, "{}");
        server.json("/search", 200, hits("b"));
        server.json("/projects", 200, "[]");
        forgeSearch();
        openAlpha();
        controller.searching(true);
        drain();
        assertEquals(List.of(new SearchTag("Magic", "magic", null)), open().search().tags());

        server.json("/api/curseforge/categories", 200, "{\"data\":[{\"id\":419,\"name\":\"Magic\"}]}");
        controller.search("");
        drain();

        assertEquals(List.of(new SearchTag("Magic", "magic", null), new SearchTag("Magic", null, 419)),
                open().search().tags());
    }

    @Test
    void theSearchSaysWhatTheInstanceAsksForByItself() {
        server.json("/search", 200, hits("b"));
        server.json("/projects", 200, "[]");
        forgeSearch();
        openAlpha();
        controller.searching(true);
        drain();

        controller.filters(open().search().filters().withSort(SearchSort.FOLLOWS));
        drain();

        assertEquals(SearchFilters.of("1.20.1", Optional.of(Loader.FORGE)), open().search().base());
    }

    @Test
    void instancesComeArrangedByPrismsGroups() throws IOException {
        Files.writeString(dir.resolve("instgroups.json"),
                "{\"formatVersion\":\"1\",\"groups\":{\"Mine\":{\"hidden\":false,\"instances\":[\"alpha\"]}}}");
        instance("beta", "Beta");

        controller.refresh();
        drain();

        var groups = controller.state().groups();
        assertEquals(List.of("Mine", ""), groups.stream().map(InstanceGroups.View::name).toList());
        assertEquals(List.of("alpha"), groups.getFirst().instances());
        assertEquals(List.of("beta"), groups.getLast().instances());
    }

    @Test
    void movingAnInstanceWritesPrismsFileAndSurvivesPrismOverwritingIt() throws IOException {
        var file = dir.resolve("instgroups.json");
        var original = "{\"formatVersion\":\"1\",\"groups\":{}}";
        Files.writeString(file, original);
        controller.refresh();
        drain();
        var alpha = controller.state().instances().getFirst().instance();

        controller.moveInstance(alpha, "Mine", "");
        drain();
        assertEquals("Mine", new PrismGroups(dir).read().get("alpha"));

        // Reading back its own write does not mean Prism has taken it.
        controller.refresh();
        drain();
        Files.writeString(file, original);
        controller.refresh();
        drain();
        assertEquals("Mine", new PrismGroups(dir).read().get("alpha"));
    }

    @Test
    void groupsAndSubgroupsKeepTheirLooks() {
        controller.refresh();
        drain();

        controller.saveInstanceGroup("", "Mine", "#ff0000", "line.house");
        drain();
        controller.saveSubgroup(new InstanceGroups.Sub("", "Mine", "Servers", "", ""));
        drain();

        var mine = controller.state().groups().getFirst();
        assertEquals("#ff0000", mine.color());
        var servers = mine.subgroups().getFirst();
        assertFalse(servers.id().isEmpty());

        controller.moveInstance(controller.state().instances().getFirst().instance(), "Mine", servers.id());
        drain();
        assertEquals(List.of("alpha"), controller.state().groups().getFirst().subgroups().getFirst().instances());

        controller.deleteSubgroup(servers.id());
        drain();
        assertEquals(List.of("alpha"), controller.state().groups().getFirst().instances());

        controller.deleteInstanceGroup("Mine");
        drain();
        assertEquals(List.of(""), controller.state().groups().stream().map(InstanceGroups.View::name).toList());
    }

    @Test
    void anUnreadableGroupFileIsSaidAndCostsNothing() throws IOException {
        var file = dir.resolve("instgroups.json");
        var original = "{\"formatVersion\":\"1\",\"groups\":{"
                + "\"Old\":{\"hidden\":false,\"instances\":[\"alpha\"]}}}";
        Files.writeString(file, original);
        controller.refresh();
        drain();
        controller.moveInstance(controller.state().instances().getFirst().instance(), "Mine", "");
        drain();

        Files.writeString(file, "broken");
        controller.refresh();
        drain();
        assertEquals("error.groups_file", controller.state().messageKey());
        controller.deleteInstanceGroup("Old");
        drain();
        assertEquals("error.groups_file", controller.state().messageKey());

        Files.writeString(file, original);
        controller.refresh();
        drain();
        assertEquals("Mine", new PrismGroups(dir).read().get("alpha"));
    }

    @Test
    void aGroupCannotTakeTheNameOfAnother() throws IOException {
        var file = dir.resolve("instgroups.json");
        Files.writeString(file, "{\"formatVersion\":\"1\",\"groups\":{"
                + "\"A\":{\"hidden\":false,\"instances\":[\"alpha\"]},"
                + "\"B\":{\"hidden\":false,\"instances\":[\"beta\"]}}}");
        instance("beta", "Beta");
        controller.refresh();
        drain();
        var before = Files.readString(file);

        controller.saveInstanceGroup("A", "b", "", "");
        drain();

        assertEquals("error.group_name", controller.state().messageKey());
        assertEquals(before, Files.readString(file));
    }

    @Test
    void aGroupFileThatCannotBeReadIsReportedAndKept() throws IOException {
        Files.writeString(dir.resolve("instgroups.json"), "broken");
        controller.refresh();
        drain();

        controller.moveInstance(controller.state().instances().getFirst().instance(), "Mine", "");
        drain();

        assertEquals("error.groups_file", controller.state().messageKey());
        assertEquals("broken", Files.readString(dir.resolve("instgroups.json")));
    }

    private void findsTwoMods() {
        server.json("/projects", 200,
                "[{\"id\":\"b\",\"slug\":\"b\",\"title\":\"B\"},{\"id\":\"c\",\"slug\":\"c\",\"title\":\"C\"}]");
        server.json("/project/b/version", 200, "[" + version("b", "b-1", "2026-01-01T00:00:00Z") + "]");
        server.json("/project/c/version", 200, "[" + version("c", "c-1", "2026-01-01T00:00:00Z") + "]");
    }

    @Test
    void severalMarkedResultsAreInstalledInOnePlan() {
        openAlpha();
        findsTwoMods();
        controller.pick(onModrinth("b"), "B", true);
        controller.pick(onModrinth("c"), "C", true);
        assertEquals(Set.of(onModrinth("b"), onModrinth("c")), open().picked().keySet());

        controller.installPicked();
        drain();
        assertEquals(2, open().pending().items().size());

        controller.cancel();
        assertEquals(2, open().picked().size());

        controller.installPicked();
        drain();
        controller.confirm();
        drain();

        assertTrue(open().picked().isEmpty());
        assertEquals(List.of("A", "B", "C"), titles());
    }

    @Test
    void marksAreDroppedOnRequestAndWithAnotherKindOfContent() {
        openAlpha();
        controller.pick(onModrinth("b"), "B", true);
        controller.pick(onModrinth("b"), "B", false);
        assertTrue(open().picked().isEmpty());

        controller.pick(onModrinth("b"), "B", true);
        controller.clearPicked();
        assertTrue(open().picked().isEmpty());

        controller.pick(onModrinth("b"), "B", true);
        controller.kind(ContentKind.RESOURCE_PACK);
        drain();
        assertTrue(open().picked().isEmpty());
    }

    @Test
    void aSingleInstallKeepsTheMarks() {
        openAlpha();
        findsTwoMods();
        controller.pick(onModrinth("c"), "C", true);

        controller.install(onModrinth("b"), null);
        drain();
        controller.confirm();
        drain();

        assertEquals(Set.of(onModrinth("c")), open().picked().keySet());
    }

    @Test
    void anUpdateConfirmedAfterACancelledPlanKeepsTheMarks() throws IOException {
        openAlpha();
        findsTwoMods();
        controller.pick(onModrinth("c"), "C", true);
        controller.installPicked();
        drain();
        controller.cancel();

        var hash = Sums.of(mods("alpha").resolve("a-1.jar"), "sha512");
        server.json("/version_files", 200,
                "{\"%s\":%s}".formatted(hash, version("a", "a-1", "2026-01-01T00:00:00Z")));
        server.json("/version_files/update", 200,
                "{\"%s\":%s}".formatted(hash, version("a", "a-2", "2026-02-01T00:00:00Z")));
        catalogue("a");
        controller.checkUpdates();
        drain();
        controller.updateAll();
        drain();
        controller.confirm();
        drain();

        assertEquals(Set.of(onModrinth("c")), open().picked().keySet());
    }

    @Test
    void markedResultsTakeTheLoaderSearchedFor() {
        openAlpha();
        findsAFabricMod();
        controller.searching(true);
        drain();
        controller.filters(open().search().filters().withLoaders(Set.of(Loader.FABRIC)));
        drain();
        controller.pick(onModrinth("b"), "B", true);

        controller.installPicked();
        drain();

        assertEquals("b-2", open().pending().items().getFirst().version().id());
    }

    private void findsFortyMods() {
        server.json("/search", 200, hits(IntStream.range(0, 20).mapToObj(i -> "m" + i).toArray(String[]::new)));
        forgeSearch(IntStream.range(0, 20).mapToObj(i -> forgeMod(100 + i, "c" + i)).toArray(String[]::new));
        server.json("/projects", 200, "[]");
    }

    @Test
    void resultsComeInPagesOfTwenty() {
        openAlpha();
        findsFortyMods();
        controller.searching(true);
        drain();
        var first = found();
        assertEquals(20, first.size());
        assertEquals(2, open().search().pages());
        assertEquals(0, open().search().page());
        assertTrue(open().further());

        controller.resultsPage(1);
        drain();

        assertEquals(20, found().size());
        assertEquals(1, open().search().page());
        assertTrue(first.stream().noneMatch(found()::contains));
        assertFalse(open().further());
        assertEquals(1, asked("offset=0&limit=50"));

        controller.resultsPage(3);
        drain();
        assertEquals(1, open().search().page());

        controller.resultsPage(0);
        drain();
        assertEquals(first, found());
        assertTrue(open().further());
    }

    private void findsFiveHundredMods() {
        var hits = hits(IntStream.range(0, 50).mapToObj(i -> "m" + i).toArray(String[]::new));
        server.json("/search", 200, hits.substring(0, hits.length() - 1) + ",\"total_hits\":500}");
        forgeSearch();
        server.json("/projects", 200, "[]");
    }

    @Test
    void theOtherPagesOfTheWindowAreReadAhead() {
        openAlpha();
        findsFiveHundredMods();

        controller.searching(true);
        drain();

        assertEquals(1, asked("offset=50&"));
        assertEquals(0, asked("offset=100&"));
        var before = asked("/search?");
        controller.resultsPage(3);
        assertEquals(3, open().search().page());
        drain();
        assertTrue(asked("/search?") > before);
        assertEquals(1, asked("offset=100&"));
    }

    @Test
    void readingAheadStopsWhenCurseForgeTakesFewMoreRequests() {
        openAlpha();
        findsFiveHundredMods();
        var query = new SearchQuery("", ContentKind.MOD, SearchFilters.of("1.20.1", Optional.empty()), 0);
        for (var i = 0; i < 200; i++) {
            forge.slice(query, 20);
        }

        controller.searching(true);
        drain();

        assertEquals(0, asked("offset=50&"));
    }

    @Test
    void anotherPageSizeStartsOver() {
        openAlpha();
        findsFiveHundredMods();
        controller.searching(true);
        drain();
        controller.resultsPage(1);
        drain();

        controller.pageSize(50);
        drain();

        assertEquals(0, open().search().page());
        assertEquals(10, open().search().pages());
        assertEquals(50, open().search().size());
        assertEquals(50, found().size());
    }

    @Test
    void versionsAreAskedOnlyForThePageOnScreen() {
        openAlpha();
        findsFortyMods();
        controller.searching(true);
        drain();

        assertEquals(1, asked("/project/m0/version"));
        assertEquals(0, asked("/project/m10/version"));

        controller.resultsPage(1);
        drain();
        assertEquals(1, asked("/project/m10/version"));
    }

    @Test
    void aNewSearchStartsAtTheFirstPage() {
        openAlpha();
        findsFortyMods();
        controller.searching(true);
        drain();
        controller.resultsPage(1);
        drain();

        controller.search("m");
        drain();

        assertEquals(0, open().search().page());
    }

    @Test
    void opensThePreferredSideAndSwitches() {
        openAlpha();
        modrinthPage("b", version("b", "b-1", "2026-01-01T00:00:00Z"));
        forgePage(5, "b", forgeFile(7, 5, "ab", 1, null));

        controller.view(onCurseForge(5), Optional.of(onModrinth("b")));
        drain();

        assertEquals(ModRecord.Source.MODRINTH, open().page().project().source());
        assertEquals(Optional.of(onCurseForge(5)), open().page().other());

        controller.viewOther();
        drain();

        assertEquals(onCurseForge(5), open().page().project().ref());
        assertEquals(Optional.of(onModrinth("b")), open().page().other());

        preferred = ModRecord.Source.CURSEFORGE;
        controller.closePage();
        controller.view(onModrinth("b"), Optional.of(onCurseForge(5)));
        drain();

        assertEquals(ModRecord.Source.CURSEFORGE, open().page().project().source());
    }

    @Test
    void opensTheSideTheModWasInstalledFrom() throws IOException {
        Files.writeString(mods("alpha").resolve("c.jar"), "c");
        Files.writeString(mods("alpha").resolve(".index/c.pw.toml"),
                "filename = 'c.jar'\nname = 'C'\n[update.curseforge]\nproject-id = 5\nfile-id = 7\n");
        openAlpha();
        modrinthPage("b", version("b", "b-1", "2026-01-01T00:00:00Z"));
        forgePage(5, "b", forgeFile(7, 5, "ab", 1, null));

        controller.view(onModrinth("b"), Optional.of(onCurseForge(5)));
        drain();

        assertEquals(onCurseForge(5), open().page().project().ref());
        assertEquals(Optional.of(onModrinth("b")), open().page().other());
    }

    @Test
    void opensTheOtherSideWhenThePreferredHasNoVersion() {
        openAlpha();
        modrinthPage("b");
        forgePage(5, "b", forgeFile(7, 5, "ab", 1, null));

        controller.view(onModrinth("b"), Optional.of(onCurseForge(5)));
        drain();

        assertEquals(onCurseForge(5), open().page().project().ref());
        assertEquals(Optional.of(onModrinth("b")), open().page().other());
    }

    @Test
    void choosingAVersionOnTheOtherSideReplacesTheInstalledMod() throws IOException {
        Files.writeString(mods("alpha").resolve("c.jar"), "c");
        Files.writeString(mods("alpha").resolve(".index/c.pw.toml"),
                "filename = 'c.jar'\nname = 'C'\n[update.curseforge]\nproject-id = 5\nfile-id = 7\n");
        openAlpha();
        catalogue("b");
        modrinthPage("b", version("b", "b-1", "2026-01-01T00:00:00Z"));
        forgePage(5, "b", forgeFile(7, 5, "ab", 1, null));
        server.json("/version_files", 200, "{}");
        server.json("POST", "/api/curseforge/files", 200, "{\"data\":[" + forgeFile(7, 5, "ab", 1, null) + "]}");
        controller.view(onModrinth("b"), Optional.of(onCurseForge(5)));
        drain();
        controller.viewOther();
        drain();

        controller.install(onModrinth("b"), null);
        drain();

        assertNull(controller.state().messageKey());
        var item = open().pending().items().getFirst();
        assertEquals(com.birblabs.crows.modpack.InstallPlan.Action.REPLACE, item.action());
        assertEquals("c.jar", item.current().orElseThrow().filename());
    }

    @Test
    void opensTheOtherSideWhenTheFirstOneFails() {
        preferred = ModRecord.Source.CURSEFORGE;
        openAlpha();
        modrinthPage("b", version("b", "b-1", "2026-01-01T00:00:00Z"));
        server.json("/api/curseforge/mods/5/files", 503, "{}");

        controller.view(onModrinth("b"), Optional.of(onCurseForge(5)));
        drain();

        assertEquals(onModrinth("b"), open().page().project().ref());
        assertEquals(Optional.of(onCurseForge(5)), open().page().other());
        assertNull(controller.state().messageKey());
    }

    @Test
    void findsTheTwinOfAPageOpenedWithoutOne() {
        openAlpha();
        modrinthPage("b", version("b", "b-1", "2026-01-01T00:00:00Z"));
        forgeSearch(forgeMod(5, "b"));

        controller.view(onModrinth("b"), Optional.empty());
        drain();

        assertEquals(Optional.of(onCurseForge(5)), open().page().other());

        server.json("/api/curseforge/search", 503, "{}");
        controller.closePage();
        controller.view(onModrinth("b"), Optional.empty());
        drain();

        assertEquals(Optional.empty(), open().page().other());
        assertNull(controller.state().messageKey());
    }

    @Test
    void aStaleAnswerForAClosedPageIsDropped() {
        openAlpha();
        forgePage(5, "b", forgeFile(7, 5, "ab", 1, null));

        controller.view(onCurseForge(5), Optional.empty());
        controller.closePage();
        drain();

        assertNull(open().page());
        assertFalse(controller.state().busy());
    }

    @Test
    void fetchesACurseForgeChangelogWhenAVersionIsPicked() {
        openAlpha();
        forgePage(5, "b", forgeFile(7, 5, "ab", 1, null));
        server.json("/api/curseforge/mods/5/files/7/changelog", 200, "{\"data\":\"Fixed things\"}");
        controller.versions(onCurseForge(5), Optional.empty());
        drain();

        controller.selectVersion("7");
        drain();
        controller.selectVersion("7");
        drain();

        assertEquals(Map.of("7", Optional.of("Fixed things")), open().chooser().changelogs());
        assertEquals(1, asked("/changelog"));
    }

    @Test
    void aChangelogOnItsWayIsNotAskedForTwice() {
        openAlpha();
        forgePage(5, "b", forgeFile(7, 5, "ab", 1, null));
        controller.versions(onCurseForge(5), Optional.empty());
        drain();
        var queued = new ArrayDeque<Runnable>();
        worker = queued::add;

        controller.selectVersion("7");
        controller.selectVersion("7");

        assertEquals(1, queued.size());
    }

    @Test
    void creatorsThatCouldNotBeReadAreAskedForAgain() {
        server.json("/projects", 200, "[{\"id\":\"a\",\"slug\":\"a\",\"title\":\"A\",\"team\":\"t1\"}]");
        server.json("/teams", 500, "{}");
        openAlpha();
        server.json("/teams", 200,
                "[[{\"team_id\":\"t1\",\"role\":\"Owner\",\"user\":{\"username\":\"maker\"}}]]");

        controller.enable(installed("A"), false);
        drain();

        assertEquals(List.of("maker"), open().about().get(onModrinth("a")).creators());
    }

    @Test
    void remembersThatAChangelogCouldNotBeRead() {
        openAlpha();
        forgePage(5, "b", forgeFile(7, 5, "ab", 1, null));
        server.json("/api/curseforge/mods/5/files/7/changelog", 503, "{}");
        controller.versions(onCurseForge(5), Optional.empty());
        drain();

        controller.selectVersion("7");
        drain();
        controller.selectVersion("7");
        drain();

        assertEquals(Map.of("7", Optional.empty()), open().chooser().changelogs());
        assertEquals(1, asked("/changelog"));
    }

    @Test
    void theVersionChooserAsksForEveryVersionAndInstallsTheOnePicked() {
        openAlpha();
        catalogue("b");
        server.json("/project/b/version", 200, "[" + version("b", "b-1", "2026-01-01T00:00:00Z") + ","
                + version("b", "b-2", "2026-02-01T00:00:00Z") + "]");
        server.json("/version/b-1", 200, version("b", "b-1", "2026-01-01T00:00:00Z"));

        controller.versions(onModrinth("b"), Optional.empty());
        drain();

        assertEquals(List.of("b-2", "b-1"),
                open().chooser().versions().stream().map(found -> found.id()).toList());
        assertFalse(server.requests.stream().anyMatch(request -> request.path().contains("game_versions")
                && request.path().startsWith("/project/b/version")));

        controller.install(onModrinth("b"), "b-1");
        drain();

        assertNull(open().chooser());
        assertEquals("b-1", open().pending().items().getFirst().version().id());
    }

    @Test
    void theDetailsOfAFileNobodyKnowsAskNothing() throws IOException {
        Files.writeString(mods("alpha").resolve("z.jar"), "z");
        openAlpha();
        var before = server.requests.size();
        var file = installed("z.jar").file();

        controller.details(file);
        drain();

        assertEquals(file, open().panel().file());
        assertTrue(open().panel().details());
        assertNull(open().page());
        assertEquals(before, server.requests.size());
    }

    @Test
    void onlyTheLastRowClickedAsksForItsPage() throws IOException {
        mod("alpha", "b", "b-0.jar");
        openAlpha();
        var queued = new ArrayDeque<Runnable>();
        worker = queued::add;
        var before = server.requests.size();

        controller.details(installed("A").file());
        controller.details(installed("B").file());
        while (!queued.isEmpty()) {
            queued.poll().run();
            drain();
        }

        var asked = server.requests.subList(before, server.requests.size()).stream()
                .map(request -> request.path()).toList();
        assertTrue(asked.stream().noneMatch(path -> path.startsWith("/project/a")), asked.toString());
        assertTrue(asked.stream().anyMatch(path -> path.startsWith("/project/b")), asked.toString());
    }

    @Test
    void thePanelFollowsItsFileThroughAChange() {
        openAlpha();
        modrinthPage("a", version("a", "a-1", "2026-01-01T00:00:00Z"));
        controller.details(installed("A").file());
        drain();
        assertEquals(onModrinth("a"), open().page().project().ref());

        controller.enable(installed("A"), false);
        drain();
        assertEquals(installed("A").file(), open().panel().file());

        controller.closePage();
        assertNull(open().panel());
        assertNull(open().page());
    }

    @Test
    void viewingAPageOfSomethingInstalledKeepsItsFileAtHand() {
        openAlpha();
        modrinthPage("a", version("a", "a-1", "2026-01-01T00:00:00Z"));

        controller.view(onModrinth("a"), Optional.empty());
        drain();

        assertEquals(installed("A").file(), open().panel().file());
        assertFalse(open().panel().details());
    }

    // Installing CurseForge mod 5, which needs mod 6, neither of which the site lets be downloaded.
    private void planTwoBlockedMods() throws IOException {
        openAlpha();
        var first = dir.resolve("expected/f7.jar");
        var second = dir.resolve("expected/f8.jar");
        Files.createDirectories(first.getParent());
        Files.writeString(first, "content of seven");
        Files.writeString(second, "content of the eighth");
        var seven = forgeFile(7, 5, Sums.of(first, "sha1"), Files.size(first), null, 6);
        var eight = forgeFile(8, 6, Sums.of(second, "sha1"), Files.size(second), null);
        server.json("/api/curseforge/mods/5/files/7", 200, "{\"data\":" + seven + "}");
        server.json("/api/curseforge/mods/6/files", 200, "{\"data\":[" + eight + "]}");
        server.json("POST", "/api/curseforge/mods", 200,
                "{\"data\":[" + forgeMod(5, "five") + "," + forgeMod(6, "six") + "]}");
        server.json("POST", "/api/curseforge/fingerprints", 200, "{\"data\":{\"exactMatches\":[]}}");
        server.json("/version_files", 200, "{}");

        controller.install(onCurseForge(5), "7");
        drain();
        assertEquals(2, open().pending().items().size());
        controller.confirm();
        drain();
    }

    private Path download(String name, String content) throws IOException {
        var folder = Files.createDirectories(dir.resolve("downloads"));
        return Files.writeString(folder.resolve(name), content);
    }

    @Test
    void waitsForBlockedFilesThenAppliesEverythingAtOnce() throws IOException {
        planTwoBlockedMods();

        assertNull(open().pending());
        assertEquals(2, open().blocked().size());
        assertEquals(List.of("A"), titles());

        download("f7 (1).jar", "content of seven");
        controller.scanDownloads();
        drain();

        assertEquals(1, open().blocked().stream().filter(waiting -> waiting.found().isPresent()).count());
        assertEquals(List.of("A"), titles());
        assertFalse(Files.exists(mods("alpha").resolve("f7.jar")));

        download("f8.jar", "content of the eighth");
        controller.scanDownloads();
        drain();

        assertEquals(List.of(), open().blocked());
        assertEquals(List.of("A", "FIVE", "SIX"), titles());

        controller.undo();
        drain();

        assertEquals(List.of("A"), titles());
    }

    @Test
    void cancellingBlockedChangesNothing() throws IOException {
        planTwoBlockedMods();

        controller.cancel();
        download("f7.jar", "content of seven");
        download("f8.jar", "content of the eighth");
        controller.scanDownloads();
        drain();

        assertEquals(List.of(), open().blocked());
        assertEquals(List.of("A"), titles());
    }

    @Test
    void aWrongSuppliedFileIsRefused() throws IOException {
        planTwoBlockedMods();
        var wrong = dir.resolve("wrong.jar");
        Files.writeString(wrong, "not it");

        controller.supply(wrong);
        drain();

        assertEquals("error.bad_download", controller.state().messageKey());
        assertEquals(2, open().blocked().size());

        var right = dir.resolve("renamed.bin");
        Files.writeString(right, "content of seven");
        controller.supply(right);
        drain();

        assertEquals(Optional.of(right), open().blocked().getFirst().found());
        assertNull(controller.state().messageKey());
    }

    @Test
    void removingWarnsThroughTheTwin() throws IOException {
        Files.writeString(mods("alpha").resolve("c.jar"), "c");
        Files.writeString(mods("alpha").resolve(".index/c.pw.toml"), """
                filename = 'c.jar'
                name = 'C'
                [update.curseforge]
                project-id = 9
                file-id = 1
                [[x-prismlauncher-dependencies]]
                addonId = '5'
                type = 'REQUIRED'
                """);
        var print = Sums.fingerprint(mods("alpha").resolve("a-1.jar"));
        server.json("POST", "/api/curseforge/fingerprints", 200, "{\"data\":{\"exactMatches\":[{\"file\":"
                + forgeFile(7, 5, "ab", 1, null).replaceFirst("\\{", "{\"fileFingerprint\":" + print + ",")
                + "}]}}");
        server.json("/version_files", 200, "{}");

        openAlpha();

        assertEquals(List.of(onCurseForge(5)), List.copyOf(open().twins().values()));

        controller.remove(installed("A"));
        drain();

        assertEquals(List.of("C"), open().warnings());
        assertEquals(List.of("A", "C"), titles());
    }

    @Test
    void updatesSayWhenOneSiteFailed() throws IOException {
        Files.writeString(mods("alpha").resolve("c.jar"), "c");
        Files.writeString(mods("alpha").resolve(".index/c.pw.toml"),
                "filename = 'c.jar'\nname = 'C'\n[update.curseforge]\nproject-id = 9\nfile-id = 1\n");
        openAlpha();
        server.json("/version_files", 200, "{}");
        server.json("/version_files/update", 200, "{}");
        server.json("POST", "/api/curseforge/mods", 503, "{}");

        controller.checkUpdates();
        drain();

        assertEquals("error.curseforge_unavailable", controller.state().messageKey());
        assertEquals(ModRecord.Source.CURSEFORGE, controller.state().messageSite());

        controller.refresh();
        drain();

        assertNull(controller.state().messageSite());
    }

    @Test
    void theListKnowsWhoMadeEachModAndWhatIsMissing() throws IOException {
        mod("alpha", "c", "c-1.jar", "lib");
        server.json("/projects", 200, "[{\"id\":\"a\",\"title\":\"A\",\"team\":\"t\"},"
                + "{\"id\":\"lib\",\"title\":\"Some Library\",\"categories\":[\"library\"]}]");
        server.json("/teams", 200, "[[{\"team_id\":\"t\",\"role\":\"Owner\",\"user\":{\"username\":\"maker\"}}]]");

        openAlpha();

        var facts = open().facts().get(installed("C").file());
        assertEquals("Some Library", facts.missing().getFirst().title());
        assertEquals(List.of("maker"), open().about().get(onModrinth("a")).creators());
    }

    @Test
    void withTheSitesDownTheListStillWarnsFromTheRecords() throws IOException {
        mod("alpha", "c", "c-1.jar", "lib");
        server.json("/versions", 500, "{}");
        server.json("/projects", 500, "{}");

        openAlpha();

        var facts = open().facts().get(installed("C").file());
        assertEquals("lib", facts.missing().getFirst().title());
        assertTrue(open().about().isEmpty());
        assertNull(controller.state().messageKey());
    }

    @Test
    void a_required_resource_pack_is_not_reported_missing() throws IOException {
        mod("alpha", "c", "c-1.jar", "fluid");
        var packs = Files.createDirectories(dir.resolve("instances/alpha/minecraft/resourcepacks/.index")).getParent();
        Files.writeString(packs.resolve("fluid.zip"), "fluid");
        Files.writeString(packs.resolve(".index/fluid.pw.toml"), """
                filename = 'fluid.zip'
                name = 'FLUID'
                [update.modrinth]
                mod-id = 'fluid'
                version = 'fluid-1'
                """);

        openAlpha();

        assertEquals(List.of(), open().facts().get(installed("C").file()).missing());
        assertEquals(List.of("A", "C"), titles());
    }

    private void findsOneMod() {
        server.json("/search", 200, "{\"hits\":[{\"project_id\":\"b\",\"slug\":\"b\",\"title\":\"B\"}]}");
        server.json("/api/curseforge/search", 200, "{\"data\":[]}");
        server.json("/project/b/version", 200, "[" + version("b", "b-9", "2026-01-01T00:00:00Z") + "]");
    }

    // Only Fabric has a version of B for this Forge instance.
    private void findsAFabricMod() {
        findsOneMod();
        catalogue("b");
        server.json("/project/b/version?loaders=%5B%22forge%22%5D&game_versions=%5B%221.20.1%22%5D", 200, "[]");
        server.json("/project/b/version?loaders=%5B%22fabric%22%5D&game_versions=%5B%221.20.1%22%5D", 200,
                "[" + version("b", "b-2", "2026-01-01T00:00:00Z").replace("\"forge\"", "\"fabric\"") + "]");
    }

    @Test
    void aSearchForAnotherLoaderShowsAndInstallsItsVersion() {
        openAlpha();
        findsAFabricMod();
        controller.searching(true);
        drain();
        assertTrue(open().latest().isEmpty());

        controller.filters(open().search().filters().withLoaders(Set.of(Loader.FABRIC)));
        drain();
        assertEquals("b-2", open().latest().get(onModrinth("b")).number());

        controller.install(onModrinth("b"), null);
        drain();
        assertEquals("b-2", open().pending().items().getFirst().version().id());
    }

    @Test
    void theColumnForgetsTheOtherLoaderWithTheFilter() {
        openAlpha();
        findsAFabricMod();
        controller.searching(true);
        drain();
        controller.filters(open().search().filters().withLoaders(Set.of(Loader.FABRIC)));
        drain();

        controller.filters(null);
        drain();

        assertTrue(open().latest().isEmpty());
    }

    @Test
    void resultsShowBeforeTheirVersions() {
        openAlpha();
        findsOneMod();
        var later = new ArrayList<Runnable>();
        details = later::add;

        controller.searching(true);
        drain();

        assertEquals(1, open().results().size());
        assertTrue(open().latest().isEmpty());

        later.forEach(Runnable::run);
        drain();

        assertEquals("b-9", open().latest().get(onModrinth("b")).number());
    }

    @Test
    void versionsAskedForAListThatWasLeftAreDropped() {
        openAlpha();
        findsOneMod();
        var later = new ArrayList<Runnable>();
        details = later::add;
        controller.searching(true);
        drain();

        controller.close();
        drain();
        later.forEach(Runnable::run);
        drain();

        controller.open(controller.state().instances().getFirst().instance());
        drain();
        assertTrue(open().latest().isEmpty());
    }

    @Test
    void marksMadeWhileAModWasUnknownStayWhenItIsRecognised() throws IOException {
        Files.writeString(mods("alpha").resolve("zz.jar"), "zz");
        openAlpha();
        controller.createFolder("", "Perf");
        controller.saveTag(new Tag("", "Fast", 0, ""));
        var tag = controller.state().library().tags().getFirst().id();
        controller.moveToFolder(List.of(installed("zz.jar")), folder("Perf"));
        controller.tag(List.of(installed("zz.jar")), tag, true);
        controller.close();
        drain();
        var hash = Sums.of(mods("alpha").resolve("zz.jar"), "sha512");
        server.json("/version_files", 200,
                "{\"%s\":%s}".formatted(hash, version("z", "z-1", "2026-01-01T00:00:00Z")));
        catalogue("z");

        openAlpha();

        var next = List.of("modrinth:z");
        assertEquals(folder("Perf"), open().shelf().folderOf(next));
        assertEquals("Fast", controller.state().library().tagsOf(next).getFirst().name());
    }

    @Test
    void theOtherSiteOfAModIsRememberedWithoutAskingIt() throws IOException {
        Files.writeString(dir.resolve("library.json"), """
                {"tags":[{"id":"t","name":"Fast","color":0,"group":""}],
                 "tagged":{"modrinth:a":["t"],"curseforge:5":["t"]},"collections":[],
                 "links":{"modrinth:a":["curseforge:5"],"curseforge:5":["modrinth:a"]}}""");
        openAlpha();

        assertEquals(onCurseForge(5), open().twins().get(installed("A").file()));
        controller.tag(List.of(installed("A")), "t", false);

        assertEquals(List.of(), controller.state().library().tagsOf(List.of("curseforge:5")));
    }

    @Test
    void collectingIntoACollectionThatIsGoneSaysSo() {
        openAlpha();

        controller.collectProject("gone", "New", onModrinth("b"), "B");

        assertEquals("error.collection_gone", controller.state().messageKey());
    }

    @Test
    void whatIsChangedWhileACollectionIsPlannedStays() {
        openAlpha();
        controller.close();
        drain();
        offersB();
        controller.createCollection("Kit");
        controller.collectProject(collection(), "", onModrinth("b"), "B");
        controller.installCollection(collection(), ContentKind.MOD,
                controller.state().instances().getFirst().instance());

        controller.createCollection("Later");
        controller.createFolder("", "Later");
        drain();

        assertEquals(2, controller.state().library().collections().size());
        assertEquals(1, open().shelf().folders().size());
        assertEquals("B", open().pending().items().getFirst().project().title());
    }

    private void forgeDraft() {
        server.json("/net.minecraft/index.json", 200, """
                {"versions":[{"version":"1.20.1","type":"release","releaseTime":"2023-06-12T00:00:00+00:00"}]}""");
        server.json("/net.minecraftforge/index.json", 200, """
                {"versions":[{"version":"47.4.10","recommended":true,"releaseTime":"2025-01-01T00:00:00+00:00",
                              "requires":[{"uid":"net.minecraft","equals":"1.20.1"}]}]}""");
        controller.refresh();
        drain();
        controller.newInstance();
        drain();
        controller.choose("1.20.1", Loader.FORGE, null);
        drain();
    }

    private Path readyToCreate() {
        server.json("/net.minecraft/index.json", 200, """
                {"versions":[{"version":"1.20.1","type":"release","releaseTime":"2023-06-12T00:00:00+00:00"}]}""");
        controller.refresh();
        drain();
        controller.newInstance();
        drain();
        return dir.resolve("instances");
    }

    @Test
    void aNewInstanceTakesTheChosenIconAndGroup() throws IOException {
        Files.createDirectories(dir.resolve("icons"));
        Files.write(dir.resolve("icons/kept.png"), new byte[] {1});
        var instances = readyToCreate();

        assertEquals(java.util.Set.of("kept"), controller.state().draft().prismIcons().keySet());

        controller.create("My pack", "creeper", "Fresh", "");
        drain();

        var made = open().instance();
        assertEquals("creeper", made.iconKey());
        var groups = Files.readString(dir.resolve("instgroups.json"));
        assertTrue(groups.contains("Fresh") && groups.contains("My pack"), groups);
        var fresh = controller.state().groups().stream().filter(view -> view.name().equals("Fresh")).findFirst();
        assertEquals(List.of("My pack"), fresh.orElseThrow().instances());
        assertTrue(Files.isDirectory(instances.resolve("My pack")));
    }

    @Test
    void anUploadedIconIsCopiedIntoPrism() throws IOException {
        var picture = dir.resolve("Bird.png");
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(8, 8,
                java.awt.image.BufferedImage.TYPE_INT_ARGB), "png", picture.toFile());
        var key = userIcons.add(picture);
        readyToCreate();

        controller.create("My pack", key, "", "");
        drain();

        var uuid = key.substring("user.".length(), key.length() - ".png".length());
        assertEquals("crows-" + uuid, open().instance().iconKey());
        assertTrue(Files.isRegularFile(dir.resolve("icons/crows-" + uuid + ".png")));
    }

    private void offers(String id) {
        catalogue(id);
        server.json("/project/" + id + "/version", 200,
                "[" + version(id, id + "-2", "2026-01-01T00:00:00Z") + "]");
    }

    private Instance alpha() {
        return controller.state().instances().getFirst().instance();
    }

    private List<String> pendingTitles() {
        return open().pending().items().stream().map(item -> item.project().title()).toList();
    }

    private void curseForgeMod(String folder, String name) throws IOException {
        Files.writeString(mods(folder).resolve(name + ".jar"), name);
        var index = Files.createDirectories(mods(folder).resolve(".index"));
        Files.writeString(index.resolve(name + ".pw.toml"), """
                filename = '%s.jar'
                name = '%s'
                [update.curseforge]
                project-id = 77
                file-id = 1""".formatted(name, name));
    }

    @Test
    void copyingWhileNoSiteCanNameTheFilesSaysWhy() throws IOException {
        Files.delete(mods("alpha").resolve(".index/a.pw.toml"));
        server.json("/version_files", 500, "{}");
        forgeDraft();
        controller.startWith(new Start.Copy(alpha()));

        controller.create("Next", "default", "", "");
        drain();

        assertEquals("Next", open().instance().name());
        assertNull(open().pending());
        assertEquals("error.server_error", controller.state().messageKey());
    }

    @Test
    void aSiteThatCannotAnswerDoesNotHoldBackTheOther() throws IOException {
        curseForgeMod("alpha", "Forged");
        offers("a");
        forgeDraft();
        controller.startWith(new Start.Copy(alpha()));

        controller.create("Next", "default", "", "");
        drain();

        assertEquals(List.of("A"), pendingTitles());
        assertEquals(List.of("Forged"), open().pending().unchecked());
        assertTrue(controller.state().messageKey().startsWith("error."), controller.state().messageKey());
    }

    @Test
    void settingsThatCannotBeReadDoNotCostTheMods() throws IOException {
        assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("posix"));
        var source = dir.resolve("instances/alpha/minecraft");
        var options = Files.writeString(source.resolve("options.txt"), "fov:1");
        Files.writeString(source.resolve("servers.dat"), "servers");
        Files.setPosixFilePermissions(options, PosixFilePermissions.fromString("---------"));
        offers("a");
        forgeDraft();
        controller.startWith(new Start.Copy(alpha()));

        controller.create("Next", "default", "", "");
        drain();

        assertEquals(List.of("A"), pendingTitles());
        assertEquals("error.disk_error", controller.state().messageKey());
        var game = open().instance().gameDir();
        assertFalse(Files.exists(game.resolve("options.txt")));
        assertEquals("servers", Files.readString(game.resolve("servers.dat")));
    }

    @Test
    void theStartOptionsFollowTheChosenVersionAndLoader() throws IOException {
        instance("beta", "Beta");
        instance("gamma", "Gamma");
        Files.writeString(mods("gamma").resolve("off.jar.disabled"), "off");
        forgeDraft();

        assertEquals(List.of(new Start.None(), new Start.Recommended(13), new Start.Copy(alpha())),
                controller.state().draft().starts());

        controller.startWith(new Start.Recommended(13));
        assertEquals(new Start.Recommended(13), controller.state().draft().start());

        controller.choose("1.20.1", null, null);
        drain();

        assertEquals(List.of(new Start.None()), controller.state().draft().starts());
        assertEquals(new Start.None(), controller.state().draft().start());
    }

    @Test
    void choosingAStartWhileTheLoaderVersionsLoadKeepsBoth() {
        forgeDraft();
        controller.choose("1.20.1", null, null);
        controller.choose("1.20.1", Loader.FORGE, null);

        controller.startWith(new Start.Recommended(13));
        drain();

        assertEquals("47.4.10", controller.state().draft().loaderVersion());
        assertEquals(new Start.Recommended(13), controller.state().draft().start());
    }

    @Test
    void aNewInstanceCanStartWithTheRecommendedMods() {
        offers("sk9rgfiA");
        forgeDraft();
        controller.startWith(new Start.Recommended(13));

        controller.create("Next", "default", "", "");
        drain();

        assertEquals("Next", open().instance().name());
        assertEquals(List.of("SK9RGFIA"), pendingTitles());
        assertTrue(open().pending().unavailable().contains("Just Enough Items"));
        assertEquals(List.of(), titles());
    }

    @Test
    void aCopiedInstanceAsksWhatToInstall() throws IOException {
        Files.writeString(mods("alpha").resolve("x.jar"), "x");
        Files.writeString(mods("alpha").resolve("off.jar.disabled"), "off");
        var source = dir.resolve("instances/alpha/minecraft");
        Files.writeString(source.resolve("options.txt"), "fov:1");
        Files.writeString(source.resolve("servers.dat"), "servers");
        offers("a");
        forgeDraft();
        controller.startWith(new Start.Copy(alpha()));

        controller.create("Next", "default", "", "");
        drain();

        assertEquals("Next", open().instance().name());
        assertEquals(List.of("A"), pendingTitles());
        assertEquals(List.of("x.jar"), open().pending().unrecognised());
        assertEquals(List.of(), open().pending().unavailable());
        var game = open().instance().gameDir();
        assertEquals("fov:1", Files.readString(game.resolve("options.txt")));
        assertEquals("servers", Files.readString(game.resolve("servers.dat")));
        assertFalse(Files.exists(game.resolve("mods/a-2.jar")));
    }

    @Test
    void aPlanThatFailsLeavesTheNewInstanceOpenAndSaysWhy() {
        server.json("/projects", 500, "{}");
        forgeDraft();
        controller.startWith(new Start.Copy(alpha()));

        controller.create("Next", "default", "", "");
        drain();

        assertEquals("Next", open().instance().name());
        assertNull(open().pending());
        assertTrue(controller.state().messageKey().startsWith("error."), controller.state().messageKey());
        assertFalse(Files.exists(open().instance().gameDir().resolve("options.txt")));
    }

    @Test
    void theRecommendedModsAreOfferedForTheOpenInstance() {
        offers("sk9rgfiA");
        openAlpha();

        controller.addRecommended();
        drain();

        assertEquals(List.of("SK9RGFIA"), pendingTitles());
        assertEquals(List.of("A"), titles());
    }

    private ModpacksState.Past past() {
        return open().past();
    }

    private List<History.Kind> kinds() {
        return past().points().stream().map(History.Point::kind).toList();
    }

    private void removeAndShowHistory() {
        openAlpha();
        controller.remove(installed("A"));
        drain();
        controller.history();
        drain();
    }

    private void restoreTheStart() {
        catalogue("a");
        server.json("/versions", 200, "[" + version("a", "a-1", "2026-01-01T00:00:00Z") + "]");
        controller.restore(past().points().getLast().id());
        drain();
    }

    @Test
    void changesAreKeptInTheHistory() {
        removeAndShowHistory();

        assertEquals(List.of(History.Kind.CHANGE, History.Kind.START), kinds());
        assertEquals("A", past().points().getFirst().detail());
        assertEquals(past().points().getFirst().id(), past().selected());
        assertEquals(List.of("A"), past().changes().removed());

        controller.selectPoint(past().points().getLast().id());
        drain();

        assertNull(past().changes());

        controller.compareWithNow(true);
        drain();

        assertEquals(List.of("A"), past().changes().removed());

        controller.closeHistory();

        assertNull(past());
    }

    @Test
    void aSavedVersionIsNamedAndShowsWhatChangedOutside() throws IOException {
        openAlpha();
        controller.history();
        drain();
        mod("alpha", "c", "c-1.jar");

        controller.saveVersion("  Before the trip  ");
        drain();
        controller.saveVersion("   ");
        drain();

        assertEquals(List.of(History.Kind.NAMED, History.Kind.START), kinds());
        assertEquals("Before the trip", past().points().getFirst().detail());
        assertEquals(List.of("C"), past().changes().added());
    }

    @Test
    void goingBackWaitsForConfirmationAndCanBeUndone() {
        removeAndShowHistory();

        restoreTheStart();

        assertEquals(List.of("A"), past().plan().install());
        assertFalse(Files.exists(mods("alpha").resolve("a-1.jar")));

        controller.confirm();
        drain();

        assertEquals(List.of("A"), titles());
        assertTrue(Files.exists(mods("alpha").resolve("a-1.jar")));
        assertNull(past().plan());
        assertEquals(List.of(History.Kind.RESTORE, History.Kind.CHANGE, History.Kind.START), kinds());

        controller.undo();
        drain();

        assertFalse(Files.exists(mods("alpha").resolve("a-1.jar")));
        assertEquals(History.Kind.UNDO, kinds().getFirst());
    }

    @Test
    void cancellingKeepsEverythingAsItIs() {
        removeAndShowHistory();
        restoreTheStart();

        controller.cancel();
        controller.confirm();
        drain();

        assertNull(past().plan());
        assertFalse(Files.exists(mods("alpha").resolve("a-1.jar")));
    }

    @Test
    void aBrokenHistoryNeverBlocksAChange() throws IOException {
        Files.writeString(dir.resolve("instances/alpha/crows-history"), "not a folder");
        openAlpha();

        controller.remove(installed("A"));
        drain();

        assertEquals("modpacks.history_failed", controller.state().messageKey());
        assertEquals(List.of(), titles());

        controller.history();
        drain();

        assertEquals("error.history_error", controller.state().messageKey());
        assertNull(past());
    }

    @Test
    void closingTheHistoryDropsWhatWasStillOnItsWay() {
        openAlpha();
        var waiting = new ArrayDeque<Runnable>();
        worker = waiting::add;
        controller.history();

        controller.closeHistory();
        waiting.forEach(Runnable::run);
        drain();

        assertNull(past());
    }

    private Path setting(String content) throws IOException {
        var file = dir.resolve("instances/alpha/minecraft/config/a.json");
        Files.createDirectories(file.getParent());
        return Files.writeString(file, content);
    }

    private void openTheSetting() {
        controller.settings();
        drain();
        controller.openSetting("config/a.json");
        drain();
    }

    @Test
    void opensSavesAndUndoesASetting() throws IOException {
        var file = setting("{\"a\":1}\r\n");
        openAlpha();
        openTheSetting();
        assertEquals(List.of("config/a.json"), open().editor().files());
        assertEquals("{\"a\":1}\n", open().editor().text());

        controller.saveSetting("config/a.json", open().editor().text(), "{\"a\":2}\n");
        drain();

        assertEquals("{\"a\":2}\r\n", Files.readString(file));
        assertEquals("a.json", open().undoable());
        assertEquals("{\"a\":2}\n", open().editor().text());

        controller.undo();
        drain();

        assertEquals("{\"a\":1}\r\n", Files.readString(file));
        assertEquals("{\"a\":1}\n", open().editor().text());
    }

    @Test
    void aSettingChangedMeanwhileIsNotOverwritten() throws IOException {
        var file = setting("one");
        openAlpha();
        openTheSetting();
        Files.writeString(file, "outside");

        controller.saveSetting("config/a.json", "one", "mine");
        drain();

        assertEquals("outside", Files.readString(file));
        assertEquals("error.config_changed", controller.state().messageKey());
        assertEquals("outside", open().editor().text());
        assertNull(open().undoable());
    }

    @Test
    void theHistoryAndTheSettingsDoNotShowTogether() throws IOException {
        setting("one");
        openAlpha();
        controller.history();
        drain();

        controller.settings();
        drain();
        assertNull(open().past());
        assertNotNull(open().editor());

        controller.history();
        drain();
        assertNull(open().editor());
    }

    @Test
    void closingTheSettingsDropsWhatWasStillOnItsWay() throws IOException {
        setting("one");
        openAlpha();
        var waiting = new ArrayDeque<Runnable>();
        worker = waiting::add;
        controller.settings();

        controller.closeSettings();
        waiting.forEach(Runnable::run);
        drain();

        assertNull(open().editor());
    }

    @Test
    void aNoteIsKeptWithTheInstance() {
        openAlpha();

        controller.note(open().instance(), installed("A"), Optional.empty(), "needed by the map");
        controller.close();
        drain();
        controller.open(controller.state().instances().getFirst().instance());
        drain();

        assertEquals("needed by the map", open().shelf().noteOf(List.of("modrinth:a")));
    }

    @Test
    void aNoteSavedAfterTheInstanceWasClosedIsStillKept() throws Exception {
        openAlpha();
        var owner = open().instance();
        var target = installed("A");

        controller.close();
        controller.note(owner, target, Optional.empty(), "late");
        controller.open(controller.state().instances().getFirst().instance());
        drain();

        assertEquals("late", open().shelf().noteOf(List.of("modrinth:a")));
    }

    @Test
    void theSavedSettingIsReadBackBeforeAnythingIsLookedUp() throws IOException {
        setting("one");
        openAlpha();
        openTheSetting();
        var waiting = new ArrayDeque<Runnable>();
        worker = waiting::add;

        controller.saveSetting("config/a.json", "one", "two");
        waiting.poll().run();
        drain();
        waiting.poll().run();
        drain();

        assertEquals("two", open().editor().text());
        assertFalse(controller.state().busy());
    }

    @Test
    void aDeletedSettingIsCreatedAgainOnlyWhenAskedTwice() throws IOException {
        var file = setting("one");
        openAlpha();
        openTheSetting();
        Files.delete(file);

        controller.saveSetting("config/a.json", "one", "mine");
        drain();

        assertEquals("error.config_deleted", controller.state().messageKey());
        assertFalse(Files.exists(file));
        assertEquals("config/a.json", open().editor().selected());
        assertNull(open().editor().text());

        controller.saveSetting("config/a.json", null, "mine");
        drain();

        assertEquals("mine", Files.readString(file));
        assertEquals("mine", open().editor().text());
    }

    @Test
    void aSettingThatCameBackIsNotCreatedOver() throws IOException {
        var file = setting("back");
        openAlpha();
        openTheSetting();

        controller.saveSetting("config/a.json", null, "mine");
        drain();

        assertEquals("back", Files.readString(file));
        assertEquals("error.config_changed", controller.state().messageKey());
    }

    @Test
    void aNoteWrittenWhileAChangeIsReadStaysOnScreen() {
        openAlpha();
        var waiting = new ArrayDeque<Runnable>();
        worker = waiting::add;
        controller.lock(installed("A"), true);
        waiting.poll().run();

        controller.note(open().instance(), installed("A"), Optional.empty(), "kept");
        drain();

        assertEquals("kept", open().shelf().noteOf(List.of("modrinth:a")));
    }

    @Test
    void aNoteThatCannotBeWrittenIsReported() throws IOException {
        openAlpha();
        Files.createDirectories(dir.resolve("instances/alpha/crows-organize.json/in-the-way"));

        assertFalse(controller.note(open().instance(), installed("A"), Optional.empty(), "lost"));
        assertNotNull(controller.state().messageKey());
    }

    @Test
    void aFolderIsRenamedAndStyledTogether() {
        openAlpha();
        controller.createFolder("", "Perf");
        controller.createFolder("", "Other");
        var rule = new com.birblabs.crows.modpack.Shelf.Rule(List.of("Magic"), List.of(), false);

        controller.styleFolder(folder("Perf"), "Magic", "WAND", "#112233", rule);
        drain();

        var styled = open().shelf().folders().stream().filter(one -> one.name().equals("Magic")).findFirst()
                .orElseThrow();
        assertEquals("WAND", styled.icon());
        assertEquals("#112233", styled.color());
        assertEquals(rule, styled.rule());

        controller.styleFolder(styled.id(), "other", "", "", com.birblabs.crows.modpack.Shelf.Rule.NONE);
        drain();
        assertEquals("error.folder_name", controller.state().messageKey());
    }

    private List<String> checked() {
        return open().check().findings().stream().map(Checkup.Finding::key).toList();
    }

    @Test
    void theCheckReportsWhatIsWrongAndClosesAgain() {
        openAlpha();

        controller.check();
        assertTrue(open().check() != null);
        drain();
        assertEquals(List.of("broken"), checked());

        controller.closeCheck();
        assertNull(open().check());
    }

    @Test
    void theCheckTellsWhyTheLastRunFailed() throws IOException {
        openAlpha();
        controller.check();
        drain();
        assertNull(open().check().crash());
        var report = dir.resolve("instances/alpha/minecraft/crash-reports/crash-a.txt");
        Files.createDirectories(report.getParent());
        Files.writeString(report, "---- Minecraft Crash Report ----\nDescription: Init\n\n"
                + "java.lang.OutOfMemoryError: Java heap space\n");

        controller.check();
        drain();

        var crash = open().check().crash();
        assertEquals(report, crash.file());
        assertEquals(List.of("crash_memory"), crash.causes().stream().map(Checkup.Finding::key).toList());
        assertTrue(crash.excerpt().startsWith("Description: Init"));
    }

    @Test
    void anUnreadableFailureDoesNotTakeTheCheckDown() throws IOException {
        var mods = dir.resolve("instances/alpha/minecraft/mods");
        Files.createDirectories(mods);
        var packed = new java.io.ByteArrayOutputStream();
        try (var zip = new java.util.zip.ZipOutputStream(packed, java.nio.charset.StandardCharsets.ISO_8859_1)) {
            zip.putNextEntry(new java.util.zip.ZipEntry("\u00e9.class"));
        }
        try (var zip = new java.util.zip.ZipOutputStream(Files.newOutputStream(mods.resolve("odd.jar")))) {
            zip.putNextEntry(new java.util.zip.ZipEntry("META-INF/jars/lib.jar"));
            zip.write(packed.toByteArray());
        }
        var report = dir.resolve("instances/alpha/minecraft/crash-reports/crash-a.txt");
        Files.createDirectories(report.getParent());
        Files.writeString(report, "---- Minecraft Crash Report ----\nDescription: Init\n\n"
                + "java.lang.NullPointerException\n\tat me.gone.Thing.run(Thing.java:1)\n");
        openAlpha();

        controller.check();
        drain();

        assertNotNull(open().check().findings());
    }

    @Test
    void theCheckRunsAgainAfterAFix() {
        openAlpha();
        controller.check();
        drain();

        controller.enable(installed("A"), false);
        drain();

        assertEquals(List.of(), checked());
    }

    @Test
    void theCheckDoesNotShowWithTheHistoryOrTheSettings() throws IOException {
        setting("one");
        openAlpha();

        controller.history();
        drain();
        controller.check();
        drain();
        assertNull(open().past());
        assertNotNull(open().check());

        controller.history();
        drain();
        assertNull(open().check());

        controller.check();
        drain();
        controller.settings();
        drain();
        assertNull(open().check());

        controller.check();
        drain();
        assertNull(open().editor());
    }

    @Test
    void closingTheCheckDropsWhatWasStillOnItsWay() {
        openAlpha();
        var waiting = new ArrayDeque<Runnable>();
        worker = waiting::add;
        controller.check();
        assertNull(open().check().findings());

        controller.closeCheck();
        waiting.forEach(Runnable::run);
        drain();

        assertNull(open().check());
    }

    @Test
    void theCheckLooksAtTheModsWhateverWasListed() {
        openAlpha();
        controller.kind(ContentKind.RESOURCE_PACK);
        drain();

        controller.check();
        drain();

        assertEquals(ContentKind.MOD, open().kind());
        assertEquals(List.of("broken"), checked());
    }

    @Test
    void aSettingsFileCanBeOpenedFromTheCheck() throws IOException {
        setting("one");
        openAlpha();
        controller.check();
        drain();

        controller.openSetting("config/a.json");
        drain();

        assertNull(open().check());
        assertEquals("one", open().editor().text());
    }

    @Test
    void searchingForWhatIsMissingLeavesTheCheck() {
        openAlpha();
        controller.check();
        drain();

        controller.searchFor("fabric-api");
        drain();

        assertNull(open().check());
        assertTrue(open().searching());
        assertTrue(server.requests.stream().anyMatch(request -> request.path().contains("query=fabric-api")));
    }
}
