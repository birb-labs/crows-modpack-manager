package com.birblabs.crows.modpack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.birblabs.crows.account.FakeServer;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PlannerTest {
    private final FakeServer server = new FakeServer();
    private final Planner planner = new Planner(new ModrinthClient(server.uri(), "tests"));

    @TempDir
    Path dir;

    @BeforeEach
    void noDetails() {
        server.json("/versions", 200, "[]");
    }

    @AfterEach
    void stop() {
        server.close();
    }

    private Instance instance() {
        return new Instance(dir, "A", "default", "1.20.1", Optional.of(Loader.FORGE), "47");
    }

    static String version(String id, String project, String type, String published, String... dependencies) {
        var listed = Stream.of(dependencies).map(entry -> {
            var parts = entry.split(":");
            return "{\"project_id\":\"" + parts[1] + "\",\"dependency_type\":\"" + parts[0] + "\"}";
        }).collect(Collectors.joining(","));
        return """
                {"id":"%s","project_id":"%s","name":"%s","version_number":"%s","version_type":"%s","date_published":"%s",
                 "loaders":["forge"],"game_versions":["1.20.1"],"dependencies":[%s],
                 "files":[{"url":"https://cdn.modrinth.com/%s.jar","filename":"%s.jar","primary":true,"size":1,
                           "hashes":{"sha512":"ab"}}]}""".formatted(id, project, id, id, type, published, listed, id, id);
    }

    static String project(String id) {
        return "{\"id\":\"%s\",\"slug\":\"%s\",\"title\":\"%s\"}".formatted(id, id, id.toUpperCase());
    }

    private void catalogue(String... projects) {
        server.json("/projects", 200,
                "[" + Stream.of(projects).map(PlannerTest::project).collect(Collectors.joining(",")) + "]");
    }

    private void available(String project, String... versions) {
        server.json("/project/" + project + "/version", 200, "[" + String.join(",", versions) + "]");
    }

    /** Writes a mod file and its record, as Prism would. */
    private void installed(String project, String version, String type, boolean enabled, boolean locked,
            String... required) throws IOException {
        var mods = Files.createDirectories(dir.resolve("minecraft/mods/.index")).getParent();
        Files.writeString(mods.resolve(project + ".jar" + (enabled ? "" : ".disabled")), project);
        var toml = """
                name = '%s'
                filename = '%s.jar'
                x-prismlauncher-release-type = '%s'
                x-prismlauncher-lock-update = %s
                [update.modrinth]
                mod-id = '%s'
                version = '%s'
                """.formatted(project.toUpperCase(), project, type, locked, project, version);
        for (var dependency : required) {
            toml += "[[x-prismlauncher-dependencies]]\naddonId = '" + dependency + "'\ntype = 'REQUIRED'\n";
        }
        Files.writeString(mods.resolve(".index/" + project + ".pw.toml"), toml);
    }

    private List<Installed> library() {
        return Library.list(instance(), ContentKind.MOD);
    }

    private static List<String> summary(List<InstallPlan.Item> items) {
        return items.stream().map(item -> item.action() + " " + item.project().id() + " " + item.version().id())
                .sorted().toList();
    }

    private InstallPlan install(String project) {
        return planner.install(instance(), ContentKind.MOD, project, Optional.empty(), library());
    }

    @Test
    void installsRequiredDependenciesOnceEvenInACycle() {
        available("a", version("a1", "a", "release", "2026-01-01T00:00:00Z", "required:b", "required:c"));
        available("b", version("b1", "b", "release", "2026-01-01T00:00:00Z", "required:c"));
        available("c", version("c1", "c", "release", "2026-01-01T00:00:00Z", "required:a"));
        catalogue("a", "b", "c");

        var plan = install("a");

        assertEquals(List.of("INSTALL a a1", "INSTALL b b1", "INSTALL c c1"), summary(plan.items()));
        assertEquals("a", plan.items().getFirst().project().id());
    }

    @Test
    void warnsWhenAnInstalledModRejectsWhatIsBeingInstalled() throws IOException {
        installed("b", "b1", "release", true, false);
        installed("c", "c1", "release", false, false);
        available("a", version("a1", "a", "release", "2026-01-01T00:00:00Z"));
        server.json("/versions", 200, "["
                + version("b1", "b", "release", "2026-01-01T00:00:00Z", "incompatible:a") + ","
                + version("c1", "c", "release", "2026-01-01T00:00:00Z", "incompatible:a") + "]");
        catalogue("a");

        assertEquals(List.of("B"), install("a").conflicts());
    }

    @Test
    void warnsWhenAModFromElsewhereRejectsWhatIsBeingInstalled() throws IOException {
        var mods = Files.createDirectories(dir.resolve("minecraft/mods"));
        Files.writeString(mods.resolve("other.jar"), "other");
        server.json("/version_files", 200, "{\"" + ModrinthClient.sha512(mods.resolve("other.jar")) + "\":"
                + version("o1", "o", "release", "2026-01-01T00:00:00Z", "incompatible:a") + "}");
        available("a", version("a1", "a", "release", "2026-01-01T00:00:00Z"));
        catalogue("a");

        assertEquals(List.of("other.jar"), install("a").conflicts());
    }

    @Test
    void refusesModsForAnInstanceWithoutALoader() {
        var vanilla = new Instance(dir, "A", "default", "1.20.1", Optional.empty(), "");

        var refused = assertThrows(ModrinthException.class,
                () -> planner.install(vanilla, ContentKind.MOD, "a", Optional.empty(), List.of()));
        var updates = assertThrows(ModrinthException.class,
                () -> planner.updates(vanilla, ContentKind.MOD, List.of()));

        assertEquals("no_loader", refused.code());
        assertEquals("no_loader", updates.code());
        assertTrue(server.requests.isEmpty());
    }

    @Test
    void prefersAReleaseOverANewerBeta() {
        available("a", version("beta", "a", "beta", "2026-03-01T00:00:00Z"),
                version("stable", "a", "release", "2026-01-01T00:00:00Z"));
        catalogue("a");

        assertEquals(List.of("INSTALL a stable"), summary(install("a").items()));
    }

    @Test
    void skipsADependencyAlreadyThereAndEnablesADisabledOne() throws IOException {
        installed("b", "b0", "release", true, false);
        installed("c", "c0", "release", false, false);
        available("a", version("a1", "a", "release", "2026-01-01T00:00:00Z", "required:b", "required:c"));
        server.json("/version/c0", 200, version("c0", "c", "release", "2025-01-01T00:00:00Z"));
        catalogue("a", "c");

        assertEquals(List.of("ENABLE c c0", "INSTALL a a1"), summary(install("a").items()));
    }

    @Test
    void namesOptionalAndIncompatibleOnesAndWhatHasNoCompatibleVersion() throws IOException {
        installed("old", "o1", "release", true, false);
        available("a", version("a1", "a", "release", "2026-01-01T00:00:00Z",
                "optional:extra", "incompatible:old", "incompatible:absent", "required:gone"));
        available("gone");
        catalogue("a", "extra", "gone");

        var plan = install("a");

        assertEquals(List.of("EXTRA"), plan.optional());
        assertEquals(List.of("OLD"), plan.conflicts());
        assertEquals(List.of("GONE"), plan.unavailable());
        assertEquals(List.of("INSTALL a a1"), summary(plan.items()));
    }

    @Test
    void choosingAnotherVersionReplaces() throws IOException {
        installed("a", "a2", "release", true, false);
        server.json("/version/a1", 200, version("a1", "a", "release", "2025-01-01T00:00:00Z"));
        catalogue("a");

        var plan = planner.install(instance(), ContentKind.MOD, "a", Optional.of("a1"), library());

        assertEquals(List.of("REPLACE a a1"), summary(plan.items()));
        assertEquals("a.jar", plan.items().getFirst().current().orElseThrow().filename());
    }

    private void answers(String current, String latest) throws IOException {
        var mods = dir.resolve("minecraft/mods");
        var currentByHash = new ArrayList<String>();
        var latestByHash = new ArrayList<String>();
        for (var name : new String[] {"a", "b", "c"}) {
            var file = mods.resolve(name + ".jar");
            if (Files.exists(file)) {
                var hash = ModrinthClient.sha512(file);
                currentByHash.add("\"" + hash + "\":" + current.replace("%", name));
                latestByHash.add("\"" + hash + "\":" + latest.replace("%", name));
            }
        }
        server.json("/version_files", 200, "{" + String.join(",", currentByHash) + "}");
        server.json("/version_files/update", 200, "{" + String.join(",", latestByHash) + "}");
        catalogue("a", "b", "c");
    }

    @Test
    void updatesOnlyUnlockedModrinthContentAskingOnlyForStableVersions() throws IOException {
        installed("a", "a1", "release", true, false);
        installed("b", "b1", "release", true, true);
        Files.writeString(dir.resolve("minecraft/mods/c.jar"), "c");
        answers(version("%1", "%", "release", "2026-01-01T00:00:00Z"),
                version("%2", "%", "release", "2026-02-01T00:00:00Z"));

        var updates = planner.updates(instance(), ContentKind.MOD, library());

        assertEquals(List.of("REPLACE a a2"), summary(updates));
        var asked = server.requests.stream().filter(request -> request.path().equals("/version_files/update")).toList();
        assertEquals(1, asked.size());
        assertTrue(asked.getFirst().text().contains("\"version_types\":[\"release\"]"), asked.getFirst().text());
    }

    @Test
    void aBetaInstallAlsoTakesBetasAndAlphas() throws IOException {
        installed("a", "a1", "beta", true, false);
        answers(version("%1", "%", "beta", "2026-01-01T00:00:00Z"),
                version("%2", "%", "alpha", "2026-02-01T00:00:00Z"));

        assertEquals(List.of("REPLACE a a2"), summary(planner.updates(instance(), ContentKind.MOD, library())));
        assertTrue(server.requests.stream().anyMatch(
                request -> request.text().contains("\"version_types\":[\"release\",\"beta\",\"alpha\"]")));
    }

    @Test
    void neverOffersAnOlderVersion() throws IOException {
        installed("a", "a9", "release", true, false);
        answers(version("%9", "%", "release", "2026-05-01T00:00:00Z"),
                version("%2", "%", "release", "2026-02-01T00:00:00Z"));

        assertEquals(List.of(), planner.updates(instance(), ContentKind.MOD, library()));
    }

    @Test
    void identifiesUnrecordedFilesByHash() throws IOException {
        var file = Files.writeString(
                Files.createDirectories(dir.resolve("minecraft/mods")).resolve("renamed.jar"), "x");
        server.json("/version_files", 200, "{\"" + ModrinthClient.sha512(file) + "\":"
                + version("a1", "a", "release", "2026-01-01T00:00:00Z") + "}");
        catalogue("a");

        var found = planner.identify(library()).get(file);

        assertEquals("A", found.name());
        assertEquals("renamed.jar", found.filename());
        assertEquals("a", found.projectId());
        assertEquals("a", found.slug());
    }

    @Test
    void namesWhoNeedsAMod() throws IOException {
        installed("a", "a1", "release", true, false, "lib");
        installed("b", "b1", "release", false, false, "lib");
        installed("lib", "l1", "release", true, false);

        assertEquals(List.of("A"), Planner.dependents(library(), "lib"));
    }

    @Test
    void theInstalledVersionDecidesTheChannelNotTheRecord() throws IOException {
        installed("a", "a1", "", true, false);
        answers(version("%1", "%", "release", "2026-01-01T00:00:00Z"),
                version("%2", "%", "release", "2026-02-01T00:00:00Z"));

        planner.updates(instance(), ContentKind.MOD, library());

        var asked = server.requests.stream().filter(request -> request.path().equals("/version_files/update")).toList();
        assertTrue(asked.getFirst().text().contains("\"version_types\":[\"release\"]"), asked.getFirst().text());
    }

    private void fromCurseForge(String name, boolean enabled) throws IOException {
        var mods = Files.createDirectories(dir.resolve("minecraft/mods/.index")).getParent();
        Files.writeString(mods.resolve(name + "-curse.jar" + (enabled ? "" : ".disabled")), name);
        Files.writeString(mods.resolve(".index/" + name + ".pw.toml"), "name='" + name + "'\nfilename='" + name
                + "-curse.jar'\n[update.curseforge]\nproject-id=1\nfile-id=2\n");
    }

    private void modrinthKnows(String file, String project) throws IOException {
        var hash = ModrinthClient.sha512(dir.resolve("minecraft/mods/" + file));
        server.json("/version_files", 200,
                "{\"" + hash + "\":" + version(project + "7", project, "release", "2026-01-01T00:00:00Z") + "}");
    }

    private void needsLibrary() {
        available("a", version("a1", "a", "release", "2026-01-01T00:00:00Z", "required:lib"));
        available("lib", version("lib9", "lib", "release", "2026-01-01T00:00:00Z"));
        catalogue("a", "lib");
    }

    @Test
    void aLibraryFromCurseForgeIsNotInstalledAgain() throws IOException {
        fromCurseForge("lib", true);
        modrinthKnows("lib-curse.jar", "lib");
        needsLibrary();

        assertEquals(List.of("INSTALL a a1"), summary(install("a").items()));
    }

    @Test
    void aDisabledLibraryFromCurseForgeIsEnabled() throws IOException {
        fromCurseForge("lib", false);
        modrinthKnows("lib-curse.jar.disabled", "lib");
        needsLibrary();

        assertEquals(List.of("ENABLE lib lib7", "INSTALL a a1"), summary(install("a").items()));
    }

    @Test
    void installingWhatCameFromCurseForgeReplacesIt() throws IOException {
        fromCurseForge("lib", true);
        modrinthKnows("lib-curse.jar", "lib");
        needsLibrary();

        var plan = install("lib");

        assertEquals(List.of("REPLACE lib lib9"), summary(plan.items()));
        assertEquals("lib-curse.jar", plan.items().getFirst().current().orElseThrow().filename());
    }

    @Test
    void warnsAboutAModOfTheSameNameThatModrinthDoesNotKnow() throws IOException {
        fromCurseForge("Lib", true);
        server.json("/version_files", 200, "{}");
        needsLibrary();

        var plan = install("a");

        assertEquals(List.of("INSTALL a a1", "INSTALL lib lib9"), summary(plan.items()));
        assertEquals(List.of("Lib"), plan.duplicates());
    }

    @Test
    void aMissingOptionalProjectDoesNotBlockTheInstall() {
        available("a", version("a1", "a", "release", "2026-01-01T00:00:00Z", "optional:gone"));
        catalogue("a");

        var plan = install("a");

        assertEquals(List.of("INSTALL a a1"), summary(plan.items()));
        assertEquals(List.of(), plan.optional());
    }

    @Test
    void aMissingRequiredProjectIsListedAsUnavailable() {
        available("a", version("a1", "a", "release", "2026-01-01T00:00:00Z", "required:gone"));
        server.json("/project/gone/version", 404, "{}");
        catalogue("a");

        var plan = install("a");

        assertEquals(List.of("INSTALL a a1"), summary(plan.items()));
        assertEquals(List.of("gone"), plan.unavailable());
    }

    @Test
    void aDeletedPinnedVersionFallsBackToTheNewest() {
        available("a", version("a1", "a", "release", "2026-01-01T00:00:00Z", "required:b")
                .replace("\"dependency_type\"", "\"version_id\":\"b0\",\"dependency_type\""));
        server.json("/version/b0", 404, "{}");
        available("b", version("b1", "b", "release", "2026-01-01T00:00:00Z"));
        catalogue("a", "b");

        assertEquals(List.of("INSTALL a a1", "INSTALL b b1"), summary(install("a").items()));
    }

    @Test
    void anUpdateWhoseProjectIsGoneDoesNotBlockTheOthers() throws IOException {
        installed("a", "a1", "release", true, false);
        installed("b", "b1", "release", true, false);
        answers(version("%1", "%", "release", "2026-01-01T00:00:00Z"),
                version("%2", "%", "release", "2026-02-01T00:00:00Z"));
        catalogue("a");

        assertEquals(List.of("REPLACE a a2"), summary(planner.updates(instance(), ContentKind.MOD, library())));
    }
}
