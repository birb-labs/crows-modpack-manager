package com.birblabs.crows.modpack;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PlannerTest {
    private final FakeServer server = new FakeServer();
    private final Planner planner = new Planner(new ModrinthClient(server.uri(), "tests"));

    @TempDir
    Path dir;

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
}
