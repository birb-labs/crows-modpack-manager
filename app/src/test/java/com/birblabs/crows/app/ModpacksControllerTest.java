package com.birblabs.crows.app;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.birblabs.crows.account.FakeServer;
import com.birblabs.crows.app.view.ModpacksState;
import com.birblabs.crows.modpack.Changes;
import com.birblabs.crows.modpack.CurseForgeClient;
import com.birblabs.crows.modpack.Installed;
import com.birblabs.crows.modpack.Instances;
import com.birblabs.crows.modpack.Loader;
import com.birblabs.crows.modpack.MetaClient;
import com.birblabs.crows.modpack.ModRecord;
import com.birblabs.crows.modpack.ModrinthClient;
import com.birblabs.crows.modpack.Sums;
import com.birblabs.crows.modpack.Planner;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Optional;
import java.util.Set;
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

    @TempDir
    Path dir;

    @BeforeEach
    void start() throws IOException {
        instance("alpha", "Alpha");
        mod("alpha", "a", "a-1.jar");
        var client = new ModrinthClient(server.uri(), "tests");
        controller = new ModpacksController(new Instances(dir.resolve("instances"), dir.resolve("own")),
                new Planner(client, new CurseForgeClient(server::uri, () -> "session", "tests"),
                        () -> ModRecord.Source.MODRINTH), new Changes(dir.resolve("undo"), client, target -> running), client,
                new MetaClient(server.uri(), "tests"), Runnable::run, ui::add, () -> {});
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

        controller.install("b", null);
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

        controller.create(" ");
        drain();
        assertEquals("error.invalid_name", controller.state().messageKey());

        controller.create("My pack");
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
        controller.install("b", null);
        drain();
        server.json("/files/b-1", 500, "no");
        controller.confirm();
        drain();
        assertEquals("error.server_error", controller.state().messageKey());

        server.reply("/search", 200, "text/html", "<html>".getBytes(StandardCharsets.UTF_8));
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
        controller.install("b", null);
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
}
