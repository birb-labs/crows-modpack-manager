package com.birblabs.crows.modpack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.birblabs.crows.account.FakeServer;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Comparator;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PlannerTest {
    private final FakeServer server = new FakeServer();
    private final FakeServer forge = new FakeServer();
    private ModRecord.Source preferred = ModRecord.Source.MODRINTH;
    private final Planner planner = new Planner(new ModrinthClient(server.uri(), "tests"),
            new CurseForgeClient(forge::uri, () -> "session", "tests"), () -> preferred);

    @TempDir
    Path dir;

    @BeforeEach
    void noDetails() {
        server.json("/versions", 200, "[]");
    }

    @AfterEach
    void stop() {
        server.close();
        forge.close();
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

    private static ProjectRef onModrinth(String id) {
        return new ProjectRef(ModRecord.Source.MODRINTH, id);
    }

    private static ProjectRef onCurseForge(String id) {
        return new ProjectRef(ModRecord.Source.CURSEFORGE, id);
    }

    private InstallPlan install(String project) {
        return planner.install(instance(), ContentKind.MOD, onModrinth(project), Optional.empty(), library(), Optional.empty());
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
        server.json("/version_files", 200, "{\"" + Sums.of(mods.resolve("other.jar"), "sha512") + "\":"
                + version("o1", "o", "release", "2026-01-01T00:00:00Z", "incompatible:a") + "}");
        available("a", version("a1", "a", "release", "2026-01-01T00:00:00Z"));
        catalogue("a");

        assertEquals(List.of("other.jar"), install("a").conflicts());
    }

    @Test
    void refusesModsForAnInstanceWithoutALoader() {
        var vanilla = new Instance(dir, "A", "default", "1.20.1", Optional.empty(), "");

        var refused = assertThrows(ModrinthException.class,
                () -> planner.install(vanilla, ContentKind.MOD, onModrinth("a"), Optional.empty(), List.of(),
                        Optional.empty()));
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

        var plan = planner.install(instance(), ContentKind.MOD, onModrinth("a"), Optional.of("a1"), library(), Optional.empty());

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
                var hash = Sums.of(file, "sha512");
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

        assertEquals(List.of("REPLACE a a2"), summary(updates.items()));
        var asked = server.requests.stream().filter(request -> request.path().equals("/version_files/update")).toList();
        assertEquals(1, asked.size());
        assertTrue(asked.getFirst().text().contains("\"version_types\":[\"release\"]"), asked.getFirst().text());
    }

    @Test
    void aBetaInstallAlsoTakesBetasAndAlphas() throws IOException {
        installed("a", "a1", "beta", true, false);
        answers(version("%1", "%", "beta", "2026-01-01T00:00:00Z"),
                version("%2", "%", "alpha", "2026-02-01T00:00:00Z"));

        assertEquals(List.of("REPLACE a a2"), summary(planner.updates(instance(), ContentKind.MOD, library()).items()));
        assertTrue(server.requests.stream().anyMatch(
                request -> request.text().contains("\"version_types\":[\"release\",\"beta\",\"alpha\"]")));
    }

    @Test
    void neverOffersAnOlderVersion() throws IOException {
        installed("a", "a9", "release", true, false);
        answers(version("%9", "%", "release", "2026-05-01T00:00:00Z"),
                version("%2", "%", "release", "2026-02-01T00:00:00Z"));

        assertEquals(List.of(), planner.updates(instance(), ContentKind.MOD, library()).items());
    }

    @Test
    void identifiesUnrecordedFilesByHash() throws IOException {
        var file = Files.writeString(
                Files.createDirectories(dir.resolve("minecraft/mods")).resolve("renamed.jar"), "x");
        server.json("/version_files", 200, "{\"" + Sums.of(file, "sha512") + "\":"
                + version("a1", "a", "release", "2026-01-01T00:00:00Z") + "}");
        catalogue("a");

        var found = planner.identify(library()).records().get(file);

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

        var target = library().stream().filter(item -> item.filename().equals("lib.jar")).findFirst().orElseThrow();

        assertEquals(List.of("A"), Planner.dependents(library(), target, Optional.empty()));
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
        var hash = Sums.of(dir.resolve("minecraft/mods/" + file), "sha512");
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

        var plan = install("a");

        assertEquals(List.of("INSTALL a a1"), summary(plan.items()));
        assertEquals(List.of("lib"), plan.elsewhere());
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
    void aDependencyThereUnderTheSameNameFromCurseForgeIsNotInstalledAgain() throws IOException {
        fromCurseForge("Lib", true);
        server.json("/version_files", 200, "{}");
        needsLibrary();

        var plan = install("a");

        assertEquals(List.of("INSTALL a a1"), summary(plan.items()));
        assertEquals(List.of("Lib"), plan.elsewhere());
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

        assertEquals(List.of("REPLACE a a2"), summary(planner.updates(instance(), ContentKind.MOD, library()).items()));
    }

    private static String cfFile(int id, int mod, String date, int... requires) {
        var dependencies = java.util.stream.IntStream.of(requires)
                .mapToObj(needed -> "{\"modId\":" + needed + ",\"relationType\":3}")
                .collect(Collectors.joining(","));
        return """
                {"id":%d,"modId":%d,"displayName":"f%d","fileName":"f%d.jar","releaseType":1,"fileDate":"%s",
                 "fileLength":1,"downloadUrl":"https://edge.forgecdn.net/f%d.jar","hashes":[{"value":"ab","algo":1}],
                 "gameVersions":["1.20.1","Forge"],"dependencies":[%s]}"""
                .formatted(id, mod, id, id, date, id, dependencies);
    }

    private static String cfMod(int id, String slug, int... latest) {
        var index = java.util.stream.IntStream.of(latest)
                .mapToObj(file -> "{\"gameVersion\":\"1.20.1\",\"fileId\":" + file + ",\"modLoader\":1}")
                .collect(Collectors.joining(","));
        return "{\"id\":%d,\"slug\":\"%s\",\"name\":\"%s\",\"latestFilesIndexes\":[%s]}"
                .formatted(id, slug, slug.toUpperCase(), index);
    }

    private void forgeMods(String... mods) {
        forge.json("POST", "/api/curseforge/mods", 200, "{\"data\":[" + String.join(",", mods) + "]}");
    }

    private void forgeVersion(int mod, int id, int... requires) {
        forge.json("/api/curseforge/mods/" + mod + "/files/" + id, 200,
                "{\"data\":" + cfFile(id, mod, "2026-01-01T00:00:00Z", requires) + "}");
    }

    private void forgeFiles(int mod, int id, int... requires) {
        forge.json("/api/curseforge/mods/" + mod + "/files", 200,
                "{\"data\":[" + cfFile(id, mod, "2026-01-01T00:00:00Z", requires) + "]}");
    }

    private void forgeKnows(String... matches) {
        forge.json("POST", "/api/curseforge/fingerprints", 200,
                "{\"data\":{\"exactMatches\":[" + String.join(",", matches) + "]}}");
    }

    private String match(String file, int id, int mod) throws IOException {
        var print = Sums.fingerprint(dir.resolve("minecraft/mods/" + file));
        return "{\"file\":" + cfFile(id, mod, "2026-01-01T00:00:00Z").replaceFirst("\\{",
                "{\"fileFingerprint\":" + print + ",") + "}";
    }

    private InstallPlan installFromCurseForge(int mod, int file) {
        return planner.install(instance(), ContentKind.MOD, onCurseForge(Integer.toString(mod)),
                Optional.of(Integer.toString(file)), library(), Optional.empty());
    }

    private void blockedOnCurseForge() {
        forge.json("/api/curseforge/mods/100/files/1", 200, "{\"data\":" + cfFile(1, 100, "2026-01-01T00:00:00Z")
                .replace("\"https://edge.forgecdn.net/f1.jar\"", "null") + "}");
        forgeMods(cfMod(100, "a", 1));
    }

    @Test
    void takesABlockedFileFromModrinthWhenItIsTheSameOne() {
        blockedOnCurseForge();
        server.json("POST", "/version_files", 200, """
                {"ab":{"id":"x1","project_id":"x","version_type":"release","date_published":"2026-01-01T00:00:00Z",
                 "files":[{"url":"https://cdn.modrinth.com/other.jar","filename":"other.jar","primary":true,"size":1,
                           "hashes":{"sha1":"cd","sha512":"ef"}},
                          {"url":"https://cdn.modrinth.com/same.jar","filename":"same.jar","primary":false,"size":1,
                           "hashes":{"sha1":"AB","sha512":"ab"}}]}}""");

        var item = installFromCurseForge(100, 1).items().getFirst();

        assertEquals("https://cdn.modrinth.com/same.jar", item.version().file().url());
        assertEquals("f1.jar", item.version().file().filename());
        assertEquals(ModRecord.Source.CURSEFORGE, item.project().source());
        assertTrue(server.last().text().contains("\"algorithm\":\"sha1\""));
    }

    @Test
    void leavesItBlockedOtherwise() {
        blockedOnCurseForge();
        server.json("POST", "/version_files", 200, "{}");

        assertEquals("", installFromCurseForge(100, 1).items().getFirst().version().file().url());

        server.json("POST", "/version_files", 503, "{}");

        assertEquals("", installFromCurseForge(100, 1).items().getFirst().version().file().url());
    }

    @Test
    void takesCurseForgeDependenciesFromCurseForge() {
        forgeVersion(100, 1, 200);
        forgeFiles(200, 2);
        forgeMods(cfMod(100, "a"), cfMod(200, "lib"));
        forgeKnows();

        var plan = installFromCurseForge(100, 1);

        assertEquals(List.of("INSTALL 100 1", "INSTALL 200 2"), summary(plan.items()));
        assertTrue(server.requests.isEmpty(), server.requests.toString());
    }

    @Test
    void aCurseForgeDependencyRecognisedByContentIsNotInstalledAgain() throws IOException {
        installed("renamed", "r1", "release", true, false);
        forgeVersion(100, 1, 200);
        forgeKnows(match("renamed.jar", 2, 200));
        forgeMods(cfMod(100, "a"), cfMod(200, "lib"));

        var plan = installFromCurseForge(100, 1);

        assertEquals(List.of("INSTALL 100 1"), summary(plan.items()));
        assertEquals(List.of("RENAMED"), plan.elsewhere());
    }

    @Test
    void choosingFromTheOtherSiteReplacesTheSameMod() throws IOException {
        installed("lib", "l1", "release", true, false);
        forgeVersion(200, 2);
        forgeKnows();
        forgeMods(cfMod(200, "lib"));

        var plan = installFromCurseForge(200, 2);

        assertEquals(List.of("REPLACE 200 2"), summary(plan.items()));
        assertEquals("lib.jar", plan.items().getFirst().current().orElseThrow().filename());
    }

    @Test
    void replacesTheTwinThePageKnowsThoughNamesAndFilesDiffer() throws IOException {
        fromCurseForge("just-enough-items-jei", true);
        server.json("/version_files", 200, "{}");
        available("a", version("a1", "a", "release", "2026-01-01T00:00:00Z"));
        catalogue("a");

        var plan = planner.install(instance(), ContentKind.MOD, onModrinth("a"), Optional.empty(), library(),
                Optional.of(onCurseForge("1")));

        assertEquals(List.of("REPLACE a a1"), summary(plan.items()));
        assertEquals("just-enough-items-jei-curse.jar",
                plan.items().getFirst().current().orElseThrow().filename());
        assertEquals(List.of(), plan.duplicates());
    }

    @Test
    void keepsDifferentModsThatShareOnlyAName() throws IOException {
        fromCurseForge("a", true);
        var record = dir.resolve("minecraft/mods/.index/a.pw.toml");
        Files.move(record, record.resolveSibling("another-address.pw.toml"));
        server.json("/version_files", 200, "{}");
        available("a", version("a1", "a", "release", "2026-01-01T00:00:00Z"));
        catalogue("a");

        var plan = install("a");

        assertEquals(List.of("INSTALL a a1"), summary(plan.items()));
        assertEquals(List.of("a"), plan.duplicates());
    }

    @Test
    void installsALibraryNeededFromBothSitesOnlyOnce() {
        available("a", version("a1", "a", "release", "2026-01-01T00:00:00Z", "required:lib"));
        available("lib", version("lib9", "lib", "release", "2026-01-01T00:00:00Z"));
        catalogue("a", "lib");
        forgeVersion(100, 1, 200);
        forgeFiles(200, 2);
        forgeMods(cfMod(100, "b"), cfMod(200, "lib"));
        forgeKnows();
        var chosen = new ArrayList<InstallPlan.Item>(install("a").items().stream()
                .filter(item -> item.project().id().equals("a")).toList());
        chosen.addAll(installFromCurseForge(100, 1).items().stream()
                .filter(item -> item.project().id().equals("100")).toList());

        var plan = planner.complete(instance(), ContentKind.MOD, chosen, library());

        assertEquals(1, plan.items().stream().filter(item -> item.project().slug().equals("lib")).count(),
                summary(plan.items()).toString());
    }

    @Test
    void updatesEachModOnItsOwnSite() throws IOException {
        installed("a", "a1", "release", true, false);
        fromCurseForge("cf", true);
        answers(version("%1", "%", "release", "2026-01-01T00:00:00Z"),
                version("%2", "%", "release", "2026-02-01T00:00:00Z"));
        forgeMods(cfMod(1, "cf", 3));
        forge.json("POST", "/api/curseforge/files", 200, "{\"data\":[" + cfFile(2, 1, "2026-01-01T00:00:00Z") + ","
                + cfFile(3, 1, "2026-02-01T00:00:00Z") + "]}");

        var updates = planner.updates(instance(), ContentKind.MOD, library());

        assertEquals(List.of("REPLACE 1 3", "REPLACE a a2"), summary(updates.items()));
        assertEquals(Optional.empty(), updates.failure());
    }

    @Test
    void keepsModrinthUpdatesWhenCurseForgeFails() throws IOException {
        installed("a", "a1", "release", true, false);
        fromCurseForge("cf", true);
        answers(version("%1", "%", "release", "2026-01-01T00:00:00Z"),
                version("%2", "%", "release", "2026-02-01T00:00:00Z"));
        forge.json("POST", "/api/curseforge/mods", 503, "{}");

        var updates = planner.updates(instance(), ContentKind.MOD, library());

        assertEquals(List.of("REPLACE a a2"), summary(updates.items()));
        assertEquals(Optional.of(new Planner.Failure(ModRecord.Source.CURSEFORGE, "curseforge_unavailable")),
                updates.failure());
    }

    @Test
    void failsWhenNoSiteCanSayWhatIsNewer() throws IOException {
        fromCurseForge("cf", true);
        forge.json("POST", "/api/curseforge/mods", 503, "{}");

        var error = assertThrows(ModrinthException.class,
                () -> planner.updates(instance(), ContentKind.MOD, library()));

        assertEquals("curseforge_unavailable", error.code());
    }

    @Test
    void aFileBothSitesKnowFollowsThePreferenceAndKeepsTheTwin() throws IOException {
        var file = Files.writeString(
                Files.createDirectories(dir.resolve("minecraft/mods")).resolve("renamed.jar"), "x");
        server.json("/version_files", 200, "{\"" + Sums.of(file, "sha512") + "\":"
                + version("a1", "a", "release", "2026-01-01T00:00:00Z") + "}");
        catalogue("a");
        forgeKnows(match("renamed.jar", 2, 200));
        forgeMods(cfMod(200, "lib"));

        var modrinthFirst = planner.identify(library());
        preferred = ModRecord.Source.CURSEFORGE;
        var forgeFirst = planner.identify(library());

        assertEquals(onModrinth("a"), modrinthFirst.records().get(file).ref());
        assertEquals(onCurseForge("200"), modrinthFirst.twins().get(file));
        assertEquals(onCurseForge("200"), forgeFirst.records().get(file).ref());
        assertEquals(onModrinth("a"), forgeFirst.twins().get(file));
    }

    @Test
    void findsTheTwinOfARecordedFile() throws IOException {
        installed("a", "a1", "release", true, false);
        forgeKnows(match("a.jar", 2, 200));

        var found = planner.identify(library());

        assertEquals(java.util.Map.of(), found.records());
        assertEquals(onCurseForge("200"), found.twins().get(dir.resolve("minecraft/mods/a.jar")));
    }

    @Test
    void warnsAboutDependentsRecordedOnTheOtherSite() throws IOException {
        installed("lib", "l1", "release", true, false);
        fromCurseForge("needs", true);
        Files.writeString(dir.resolve("minecraft/mods/.index/needs.pw.toml"),
                "[[x-prismlauncher-dependencies]]\naddonId = '200'\ntype = 'REQUIRED'\n",
                java.nio.file.StandardOpenOption.APPEND);
        var target = library().stream().filter(item -> item.filename().equals("lib.jar")).findFirst().orElseThrow();

        assertEquals(List.of(), Planner.dependents(library(), target, Optional.empty()));
        assertEquals(List.of("needs"), Planner.dependents(library(), target, Optional.of(onCurseForge("200"))));
    }

    @Test
    void installingSkipsWhatIsThereAndAddsRequirements() throws IOException {
        installed("b", "b1", "release", true, false);
        available("a", version("a1", "a", "release", "2026-01-01T00:00:00Z", "required:c"));
        available("c", version("c1", "c", "release", "2026-01-01T00:00:00Z"));
        catalogue("a", "b", "c", "d");
        var wanted = new LinkedHashMap<ProjectRef, String>();
        wanted.put(onModrinth("a"), "A");
        wanted.put(onModrinth("b"), "B");
        wanted.put(onModrinth("d"), "D");

        var plan = planner.collection(instance(), ContentKind.MOD, wanted, library(), List.of(onModrinth("d")));

        assertEquals(List.of("INSTALL a a1", "INSTALL c c1"), summary(plan.items()));
        assertTrue(plan.unavailable().isEmpty());
    }

    @Test
    void aRemovedProjectIsListedByName() {
        available("a", version("a1", "a", "release", "2026-01-01T00:00:00Z"));
        catalogue("a");
        var wanted = new LinkedHashMap<ProjectRef, String>();
        wanted.put(onModrinth("gone"), "Gone Mod");
        wanted.put(onModrinth("a"), "A");

        var plan = planner.collection(instance(), ContentKind.MOD, wanted, List.of(), List.of());

        assertEquals(List.of("INSTALL a a1"), summary(plan.items()));
        assertEquals(List.of("Gone Mod"), plan.unavailable());
    }

    private static Catalog slow(ModRecord.Source source, CountDownLatch asked, AtomicInteger together) {
        return (Catalog) Proxy.newProxyInstance(Catalog.class.getClassLoader(), new Class<?>[] {Catalog.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "source" -> source;
                    case "recognise" -> {
                        asked.countDown();
                        if (asked.await(5, TimeUnit.SECONDS)) {
                            together.incrementAndGet();
                        }
                        yield Map.of();
                    }
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

    @Test
    void bothSitesAreAskedAtOnce() throws IOException {
        Files.writeString(Files.createDirectories(dir.resolve("minecraft/mods")).resolve("a.jar"), "a");
        var asked = new CountDownLatch(2);
        var together = new AtomicInteger();

        new Planner(slow(ModRecord.Source.MODRINTH, asked, together),
                slow(ModRecord.Source.CURSEFORGE, asked, together), () -> preferred).identify(library());

        assertEquals(2, together.get());
    }

    private void availableFor(String project, String loader, String... versions) {
        server.json("/project/" + project + "/version?loaders=%5B%22" + loader
                + "%22%5D&game_versions=%5B%221.20.1%22%5D", 200, "[" + String.join(",", versions) + "]");
    }

    private static String fabric(String version) {
        return version.replace("\"forge\"", "\"fabric\"");
    }

    private InstallPlan install(String project, Loader... wanted) {
        return planner.install(instance(), ContentKind.MOD, onModrinth(project), Optional.empty(), library(),
                Optional.empty(), List.of(wanted));
    }

    @Test
    void aWantedLoaderStandsInWhenTheInstanceOneHasNoVersion() {
        availableFor("a", "forge");
        availableFor("a", "fabric", fabric(version("a1", "a", "release", "2026-01-01T00:00:00Z")));
        catalogue("a");

        assertEquals(List.of("INSTALL a a1"), summary(install("a", Loader.FORGE, Loader.FABRIC).items()));
        assertEquals(List.of("A"), install("a").unavailable());
    }

    @Test
    void theFirstWantedLoaderWithAVersionWins() {
        availableFor("a", "forge", version("a1", "a", "release", "2026-01-01T00:00:00Z"));
        availableFor("a", "fabric", fabric(version("a2", "a", "release", "2026-01-01T00:00:00Z")));
        catalogue("a");

        assertEquals(List.of("INSTALL a a2"), summary(install("a", Loader.FABRIC, Loader.FORGE).items()));
    }

    @Test
    void dependenciesFollowTheLoaderOfWhoNeedsThem() {
        availableFor("a", "forge");
        availableFor("a", "fabric",
                fabric(version("a1", "a", "release", "2026-01-01T00:00:00Z", "required:b", "required:c")));
        availableFor("b", "forge", version("b1", "b", "release", "2026-01-01T00:00:00Z"));
        availableFor("b", "fabric", fabric(version("b2", "b", "release", "2026-01-01T00:00:00Z")));
        availableFor("c", "forge");
        availableFor("c", "fabric", fabric(version("c1", "c", "release", "2026-01-01T00:00:00Z")));
        catalogue("a", "b", "c");

        assertEquals(List.of("INSTALL a a1", "INSTALL b b1", "INSTALL c c1"),
                summary(install("a", Loader.FABRIC).items()));
    }

    @Test
    void aModForAnotherLoaderIsUpdatedWithinThatLoader() throws IOException {
        installed("a", "a1", "release", true, false);
        answers(fabric(version("%1", "%", "release", "2026-01-01T00:00:00Z")),
                fabric(version("%2", "%", "release", "2026-02-01T00:00:00Z")));

        var updates = planner.updates(instance(), ContentKind.MOD, library());

        assertEquals(List.of("REPLACE a a2"), summary(updates.items()));
        assertTrue(server.requests.stream().filter(request -> request.path().equals("/version_files/update"))
                .allMatch(request -> request.text().contains("\"loaders\":[\"fabric\"]")));
    }

    @Test
    void aCurseForgeModForAnotherLoaderIsUpdatedWithinThatLoader() throws IOException {
        fromCurseForge("cf", true);
        forgeMods(cfMod(1, "cf", 3).replace("\"modLoader\":1", "\"modLoader\":4"));
        forge.json("POST", "/api/curseforge/files", 200, "{\"data\":[" + cfFile(2, 1, "2026-01-01T00:00:00Z")
                .replace("\"Forge\"", "\"Fabric\"") + "," + cfFile(3, 1, "2026-02-01T00:00:00Z")
                .replace("\"Forge\"", "\"Fabric\"") + "]}");

        assertEquals(List.of("REPLACE 1 3"),
                summary(planner.updates(instance(), ContentKind.MOD, library()).items()));
    }

    private static String pack(String project, String... required) {
        var listed = Stream.of(required)
                .map(id -> "{\"project_id\":\"" + id + "\",\"dependency_type\":\"required\"}")
                .collect(Collectors.joining(","));
        return """
                {"id":"%s-1","project_id":"%s","name":"1","version_number":"1","version_type":"release",
                 "date_published":"2026-01-01T00:00:00Z","loaders":["minecraft"],"game_versions":["1.20.1"],
                 "dependencies":[%s],"files":[{"url":"https://cdn.modrinth.com/%s.zip","filename":"%s.zip",
                 "primary":true,"size":1,"hashes":{"sha512":"ab"}}]}""".formatted(project, project, listed, project, project);
    }

    private static List<ContentKind> folders(ContentKind asked, InstallPlan plan) {
        return plan.items().stream().map(item -> new Changes.Step(asked, new Change.Put(item)).kind()).toList();
    }

    @Test
    void a_picked_pack_the_site_calls_a_mod_goes_with_the_packs() {
        server.json("/projects", 200, "[" + typed("fluid", "mod") + "]");
        available("fluid", pack("fluid"));

        var picked = planner.install(instance(), ContentKind.RESOURCE_PACK, onModrinth("fluid"), Optional.empty(),
                Library.listAll(instance()), Optional.empty());
        var several = planner.collection(instance(), ContentKind.RESOURCE_PACK,
                Map.of(onModrinth("fluid"), "Fluid"), Library.listAll(instance()), List.of());
        var completed = planner.complete(instance(), ContentKind.RESOURCE_PACK, picked.items(),
                Library.listAll(instance()));

        for (var plan : List.of(picked, several, completed)) {
            assertEquals(List.of(ContentKind.RESOURCE_PACK), folders(ContentKind.RESOURCE_PACK, plan));
        }
    }

    @Test
    void a_required_pack_the_site_calls_a_mod_goes_with_the_packs() {
        server.json("/projects", 200, "[" + typed("sodium", "mod") + "," + typed("fluid", "mod") + "]");
        available("sodium", version("s1", "sodium", "release", "2026-01-01T00:00:00Z", "required:fluid"));
        available("fluid", pack("fluid"));
        server.json("/project/fluid/version?loaders=%5B%22forge%22%5D&game_versions=%5B%221.20.1%22%5D", 200, "[]");

        var plan = planner.install(instance(), ContentKind.MOD, onModrinth("sodium"), Optional.empty(),
                Library.listAll(instance()), Optional.empty());

        assertEquals(List.of(), plan.unavailable());
        assertEquals(List.of(ContentKind.MOD, ContentKind.RESOURCE_PACK), plan.items().stream()
                .sorted(Comparator.comparing(item -> item.version().id().equals("fluid-1")))
                .map(item -> new Changes.Step(ContentKind.MOD, new Change.Put(item)).kind())
                .toList());
    }

    private static String typed(String id, String type) {
        return "{\"id\":\"%s\",\"slug\":\"%s\",\"title\":\"%s\",\"project_type\":\"%s\"}"
                .formatted(id, id, id.toUpperCase(), type);
    }

    private void packFile(String project, String source) throws IOException {
        var packs = Files.createDirectories(dir.resolve("minecraft/resourcepacks/.index")).getParent();
        Files.writeString(packs.resolve(project + ".zip"), project);
        var update = source.equals("modrinth")
                ? "[update.modrinth]\nmod-id = '" + project + "'\nversion = '" + project + "-1'\n"
                : "[update.curseforge]\nproject-id = 1\nfile-id = 2\n";
        Files.writeString(packs.resolve(".index/" + project + ".pw.toml"),
                "name = '" + project.toUpperCase() + "'\nfilename = '" + project + ".zip'\n" + update);
    }

    private InstallPlan sodium() {
        available("sodium", version("s1", "sodium", "release", "2026-01-01T00:00:00Z", "required:fluid"));
        available("fluid", pack("fluid"));
        return planner.install(instance(), ContentKind.MOD, onModrinth("sodium"), Optional.empty(),
                Library.listAll(instance()), Optional.empty());
    }

    @Test
    void a_mod_that_requires_a_resource_pack_gets_it() {
        server.json("/projects", 200, "[" + typed("sodium", "mod") + "," + typed("fluid", "resourcepack") + "]");

        var plan = sodium();

        assertEquals(List.of("INSTALL fluid fluid-1", "INSTALL sodium s1"), summary(plan.items()));
        assertEquals(List.of(), plan.unavailable());
        assertEquals(ContentKind.RESOURCE_PACK, plan.items().stream()
                .filter(item -> item.project().id().equals("fluid"))
                .findFirst().orElseThrow().project().kind());
        assertTrue(server.requests.stream().anyMatch(request -> request.path().startsWith("/project/fluid/version")
                && request.path().contains("minecraft") && !request.path().contains("forge")));
    }

    @Test
    void a_resource_pack_already_there_is_not_asked_for() throws IOException {
        server.json("/projects", 200, "[" + typed("sodium", "mod") + "," + typed("fluid", "resourcepack") + "]");
        packFile("fluid", "modrinth");

        assertEquals(List.of("INSTALL sodium s1"), summary(sodium().items()));
    }

    @Test
    void a_same_named_resource_pack_does_not_count_as_a_mod() throws IOException {
        server.json("/projects", 200, "[" + typed("sodium", "mod") + "," + typed("fluid", "mod") + "]");
        packFile("fluid", "curseforge");
        server.json("/version_files", 200, "{}");

        var plan = sodium();

        assertEquals(List.of("INSTALL fluid fluid-1", "INSTALL sodium s1"), summary(plan.items()));
        assertEquals(List.of(), plan.duplicates());
    }
}
