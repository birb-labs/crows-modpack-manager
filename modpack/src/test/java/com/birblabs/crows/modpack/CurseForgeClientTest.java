package com.birblabs.crows.modpack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.birblabs.crows.account.FakeServer;
import java.util.concurrent.atomic.AtomicReference;
import java.time.Instant;
import java.time.Duration;
import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CurseForgeClientTest {
    private static final String API = "/api/curseforge";

    private final FakeServer server = new FakeServer();
    private final CurseForgeClient client = new CurseForgeClient(server::uri, () -> "session", "tests");

    @TempDir
    Path dir;

    @AfterEach
    void stop() {
        server.close();
    }

    private static String mod(int id, String slug, String extra) {
        return """
                {"id":%d,"name":"%s name","slug":"%s","summary":"short","downloadCount":661461788,
                 "links":{"websiteUrl":"https://www.curseforge.com/minecraft/mc-mods/%s","wikiUrl":"",
                          "issuesUrl":"https://issues","sourceUrl":null},
                 "authors":[{"name":"mezz","avatarUrl":"https://media/mezz.png"},
                   {"name":"other","avatarUrl":"https://static-cdn.jtvnw.net/user-default-pictures-uv/404_user_70x70.png"}],"categories":[{"name":"API and Library"}],
                 "logo":{"thumbnailUrl":"https://media/logo.png"},"screenshots":[{"url":"https://media/shot.png"}],
                 "dateModified":"2026-01-02T03:04:05Z","dateCreated":"2025-05-05T00:00:00Z"%s}
                """.formatted(id, slug, slug, slug, extra);
    }

    private static String file(int id, int modId, int type, String date, String url) {
        return """
                {"id":%d,"modId":%d,"displayName":"File %d","fileName":"f%d.jar","releaseType":%d,"fileDate":"%s",
                 "fileLength":3,"downloadUrl":%s,"hashes":[{"value":"md5sum","algo":2},{"value":"sha1sum","algo":1}],
                 "gameVersions":["1.20.1","Forge","Client"],
                 "dependencies":[{"modId":7,"relationType":3},{"modId":8,"relationType":2},{"modId":9,"relationType":5},
                                 {"modId":10,"relationType":1},{"modId":11,"relationType":6}]}
                """.formatted(id, modId, id, id, type, date, url == null ? "null" : "\"" + url + "\"");
    }

    private static String list(String... items) {
        return "{\"data\":[" + String.join(",", items) + "]}";
    }

    private static SearchQuery query(ContentKind kind, Loader loader, int offset) {
        return new SearchQuery("just enough", kind, SearchFilters.of("1.20.1", Optional.ofNullable(loader)), offset);
    }

    private String lastPath() {
        return URLDecoder.decode(server.last().path(), StandardCharsets.UTF_8);
    }

    @Test
    void searchesWithTheInstanceFilters() {
        server.json(API + "/search", 200, list(mod(238222, "jei", "")));

        var found = client.slice(query(ContentKind.MOD, Loader.QUILT, 20), 20).projects();

        var path = lastPath();
        for (var part : new String[] {"classId=6", "searchFilter=just enough", "gameVersion=1.20.1",
                "modLoaderTypes=[\"Fabric\",\"Quilt\"]", "index=20", "pageSize=20", "sortField=2", "sortOrder=desc"}) {
            assertTrue(path.contains(part), part + " in " + path);
        }
        assertEquals("Bearer session", server.last().authorization());
        assertEquals("238222", found.getFirst().id());
        assertEquals(ModRecord.Source.CURSEFORGE, found.getFirst().source());
        assertEquals("2025-05-05T00:00:00Z", found.getFirst().created());

        client.slice(query(ContentKind.SHADER, Loader.FORGE, 0), 20).projects();
        assertTrue(lastPath().contains("classId=6552"), lastPath());
        assertTrue(!lastPath().contains("modLoader"), lastPath());
    }

    @Test
    void searchesWithSeveralVersionsTagsAndAnOrder() {
        server.json(API + "/search", 200, list());
        var filters = new SearchFilters(List.of("1.20.1", "1.21.1"), Set.of(),
                Set.of(new SearchTag("Technology", "technology", 412), new SearchTag("Magic", "magic", 419)),
                Environment.ANY, SearchSort.CREATED);

        client.slice(new SearchQuery("", ContentKind.MOD, filters, 0), 20).projects();

        var path = lastPath();
        for (var part : new String[] {"gameVersions=[\"1.20.1\",\"1.21.1\"]", "categoryIds=[419,412]", "sortField=11"}) {
            assertTrue(path.contains(part), part + " in " + path);
        }
        assertTrue(!path.contains("gameVersion=") && !path.contains("modLoader"), path);

        var orders = Map.of(SearchSort.RELEVANCE, 2, SearchSort.MODRINTH_DOWNLOADS, 6, SearchSort.CURSEFORGE_DOWNLOADS, 6,
                SearchSort.DOWNLOADS, 6, SearchSort.FOLLOWS, 2, SearchSort.UPDATED, 3);
        orders.forEach((sort, field) -> {
            client.slice(new SearchQuery("", ContentKind.MOD, filters.withSort(sort), 0), 20).projects();
            assertTrue(lastPath().contains("sortField=" + field + "&"), sort + " " + lastPath());
        });
    }

    @Test
    void listsItsTags() {
        server.json(API + "/categories", 200, """
                {"data":[{"id":419,"name":"Magic"},{"id":421,"name":"API and Library"}]}""");

        assertEquals(List.of(new SearchTag("Magic", null, 419), new SearchTag("Library", null, 421)),
                client.tags(ContentKind.SHADER));
        assertTrue(lastPath().contains("classId=6552"), lastPath());
    }

    @Test
    void readsAProject() {
        server.json(API + "/mods/238222", 200, "{\"data\":" + mod(238222, "jei", "") + "}");
        server.json(API + "/mods/238222/description", 200, "{\"data\":\"<p>Body</p>\"}");

        var project = client.project("238222");

        assertEquals("jei name", project.title());
        assertEquals("mezz", project.author());
        assertEquals("<p>Body</p>", project.body());
        assertEquals(661461788, project.downloads());
        assertEquals(0, project.followers());
        assertEquals("", project.license());
        assertEquals(List.of("API and Library"), project.categories());
        assertEquals(List.of("https://media/shot.png"), project.gallery());
        assertEquals("https://media/logo.png", project.iconUrl());
        assertEquals(Map.of("website", "https://www.curseforge.com/minecraft/mc-mods/jei", "issues", "https://issues"),
                project.links());
    }

    @Test
    void readsVersions() {
        server.json(API + "/mods/5/files", 200, list(file(1, 5, 2, "2026-01-01T00:00:00Z", null)));

        var version = client.versions("5", ContentKind.MOD, Optional.of(Loader.FORGE), "1.20.1").getFirst();

        assertTrue(lastPath().contains("gameVersion=1.20.1"), lastPath());
        assertTrue(lastPath().contains("modLoaderType=1"), lastPath());
        assertEquals("1", version.id());
        assertEquals("5", version.projectId());
        assertEquals("File 1", version.number());
        assertEquals("beta", version.type());
        assertEquals(List.of("forge"), version.loaders());
        assertEquals(List.of("1.20.1"), version.gameVersions());
        assertEquals(List.of("7 required", "8 optional", "9 incompatible", "10 embedded"), version.dependencies()
                .stream().map(dependency -> dependency.projectId() + " " + dependency.type()).toList());
        assertEquals(new FileRef("", "f1.jar", "sha1", "sha1sum", 3), version.file());
    }

    @Test
    void readsAChangelog() {
        server.json(API + "/mods/5/files/1/changelog", 200, "{\"data\":\"<p>New</p>\"}");

        assertEquals("<p>New</p>", client.changelog("5", "1"));
    }

    @Test
    void escapesStrangeFileNames() throws IOException {
        var url = server.uri() + "/files/Create [fix] é.jar";
        server.json(API + "/mods/5/files/1", 200, "{\"data\":" + file(1, 5, 1, "2026-01-01T00:00:00Z", url)
                .replace("sha1sum", "a9993e364706816aba3e25717850c26c9cd0d89d") + "}");
        server.reply("/files/Create%20%5Bfix%5D%20%C3%A9.jar", 200, "application/java-archive",
                "abc".getBytes(StandardCharsets.UTF_8));
        var target = dir.resolve("out.jar");

        new ModrinthClient(server.uri(), "tests").download(client.version("5", "1").file(), target);

        assertEquals("abc", Files.readString(target));
    }

    @Test
    void recognisesByFingerprint() throws IOException {
        var known = Files.writeString(dir.resolve("known.jar"), "abc");
        var unknown = Files.writeString(dir.resolve("unknown.jar"), "zzz");
        server.json(API + "/fingerprints", 200, "{\"data\":{\"exactMatches\":[{\"id\":5,\"file\":"
                + file(1, 5, 1, "2026-01-01T00:00:00Z", null).replace("\"id\":1,", "\"id\":1,\"fileFingerprint\":1621425345,")
                + "}]}}");

        var found = client.recognise(List.of(known, unknown));

        assertEquals(List.of(known), List.copyOf(found.keySet()));
        assertEquals("5", found.get(known).projectId());
        assertTrue(server.last().text().contains("1621425345"), server.last().text());
    }

    private Installed installed(int project, int file) throws IOException {
        var record = Files.writeString(dir.resolve(project + ".pw.toml"), "filename = 'm" + project + ".jar'\n"
                + "[update.curseforge]\nproject-id = " + project + "\nfile-id = " + file + "\n");
        return new Installed(dir.resolve("m" + project + ".jar"), true, false, ModRecord.read(record),
                Optional.of(record));
    }

    private static String index(int file, int type, int loader) {
        return "{\"gameVersion\":\"1.20.1\",\"fileId\":" + file + ",\"releaseType\":" + type + ",\"modLoader\":" + loader + "}";
    }

    @Test
    void offersNewerFilesOfTheSameChannel() throws IOException {
        var stable = installed(1, 10);
        var beta = installed(2, 20);
        var current = installed(3, 30);
        server.json("POST", API + "/mods", 200, list(
                mod(1, "a", ",\"latestFilesIndexes\":[" + index(11, 2, 1) + "," + index(12, 1, 4) + "]"),
                mod(2, "b", ",\"latestFilesIndexes\":[" + index(21, 2, 1) + "]"),
                mod(3, "c", ",\"latestFilesIndexes\":[" + index(30, 1, 1) + "]")));
        server.json("POST", API + "/files", 200, list(
                file(10, 1, 1, "2026-01-01T00:00:00Z", null), file(11, 1, 2, "2026-02-01T00:00:00Z", null),
                file(20, 2, 2, "2026-01-01T00:00:00Z", null), file(21, 2, 2, "2026-02-01T00:00:00Z", null),
                file(30, 3, 1, "2026-01-01T00:00:00Z", null)));

        var newer = client.newer(List.of(stable, beta, current), ContentKind.MOD, Optional.of(Loader.FORGE), "1.20.1");

        assertEquals(List.of(beta.file()), List.copyOf(newer.keySet()));
        assertEquals("21", newer.get(beta.file()).id());
    }

    @Test
    void asksAboutHundredsOfModsInBatches() throws IOException {
        var many = new ArrayList<Installed>();
        for (var number = 1; number <= 600; number++) {
            many.add(installed(number, 10_000 + number));
        }
        server.json("POST", API + "/mods", 200, list(IntStream.rangeClosed(1, 600)
                .mapToObj(number -> mod(number, "m" + number,
                        ",\"latestFilesIndexes\":[" + index(20_000 + number, 1, 1) + "]"))
                .collect(Collectors.joining(","))));
        server.json("POST", API + "/files", 200, list());

        client.newer(many, ContentKind.MOD, Optional.of(Loader.FORGE), "1.20.1");

        assertEquals(List.of("POST " + API + "/mods", "POST " + API + "/mods", "POST " + API + "/files",
                        "POST " + API + "/files", "POST " + API + "/files"),
                server.requests.stream()
                        .filter(request -> request.path().startsWith(API))
                        .map(request -> request.method() + " " + request.path())
                        .toList());
    }

    @Test
    void namesWhatIsWrong() {
        for (var expected : new String[][] {{"503", "curseforge_unavailable"}, {"502", "curseforge_unavailable"},
                {"401", "unauthorized"}, {"403", "mfa_required"}, {"429", "rate_limited"}, {"404", "curseforge_unavailable"}, {"500", "server_error"}}) {
            server.json(API + "/search", Integer.parseInt(expected[0]), "{}");

            var error = assertThrows(ModrinthException.class, () -> client.slice(query(ContentKind.MOD, null, 0), 20).projects());

            assertEquals(expected[1], error.code(), expected[0]);
        }
        server.json(API + "/mods/1", 404, "{}");
        assertEquals("not_found", assertThrows(ModrinthException.class, () -> client.project("1")).code());
        var signedOut = new CurseForgeClient(server::uri, () -> null, "tests");
        assertEquals("unauthorized", assertThrows(ModrinthException.class, () -> signedOut.project("1")).code());
    }


    @Test
    void asksNothingOfAServerWithoutAKey() {
        server.json("/api/info", 200, "{\"name\":\"Home\",\"api\":1,\"curseforge\":false}");

        var first = assertThrows(ModrinthException.class, () -> client.slice(query(ContentKind.MOD, null, 0), 20).projects());
        var second = assertThrows(ModrinthException.class, () -> client.project("5"));

        assertEquals("curseforge_off", first.code());
        assertEquals("curseforge_off", second.code());
        assertEquals(List.of("/api/info"), server.requests.stream().map(FakeServer.Request::path).toList());
    }

    @Test
    void asksOnceWhetherTheServerOffersCurseForge() {
        server.json("/api/info", 200, "{\"curseforge\":true}");
        server.json(API + "/search", 200, list());

        client.slice(query(ContentKind.MOD, null, 0), 20).projects();
        client.slice(query(ContentKind.MOD, null, 0), 20).projects();

        assertEquals(1, server.requests.stream().filter(request -> request.path().equals("/api/info")).count());
    }

    @Test
    void readsEveryPageOfFiles() {
        var full = IntStream.rangeClosed(1, 50)
                .mapToObj(id -> file(id, 5, 1, "2026-01-01T00:00:00Z", null))
                .toArray(String[]::new);
        var path = API + "/mods/5/files?gameVersion=1.20.1&pageSize=50";
        server.json(path + "&modLoaderType=1", 200, list(full));
        server.json(path + "&modLoaderType=1&index=50", 200, list(file(51, 5, 1, "2025-01-01T00:00:00Z", null)));

        var versions = client.versions("5", ContentKind.MOD, Optional.of(Loader.FORGE), "1.20.1");

        assertEquals(51, versions.size());
        assertEquals("51", versions.getLast().id());
    }

    @Test
    void stopsAskingForFilesAfterTenPages() {
        var full = IntStream.rangeClosed(1, 50)
                .mapToObj(id -> file(id, 5, 1, "2026-01-01T00:00:00Z", null))
                .toArray(String[]::new);
        server.json(API + "/mods/5/files", 200, list(full));

        client.versions("5", ContentKind.MOD, Optional.of(Loader.FORGE), "1.20.1");

        assertEquals(10, server.requests.stream().filter(request -> request.path().contains("/files")).count());
    }

    @Test
    void escapesAPercentThatIsNotAnEscape() {
        var url = "https://files/100% done%2b%.jar";
        server.json(API + "/mods/5/files/1", 200, "{\"data\":" + file(1, 5, 1, "2026-01-01T00:00:00Z", url) + "}");

        assertEquals("https://files/100%25%20done%2b%25.jar", client.version("5", "1").file().url());
    }

    @Test
    void tellsWhoMadeEachProjectAndWhichAreLibraries() {
        var both = "{\"name\":\"Map and Information\"},{\"name\":\"API and Library\"}";
        server.json(API + "/mods", 200, list(mod(1, "cloth", ""), mod(2, "map", "").replace("API and Library", "Map"),
                mod(3, "jei", ",\"primaryCategoryId\":423").replace("{\"name\":\"API and Library\"}", both),
                mod(4, "geckolib", ",\"primaryCategoryId\":421").replace("{\"name\":\"API and Library\"}", both),
                mod(5, "jei", ",\"primaryCategoryId\":421").replace("{\"name\":\"API and Library\"}", both)));

        var about = client.about(List.of("1", "2", "3", "4", "5"));

        assertEquals(new Catalog.About("cloth name", "https://media/logo.png", List.of("mezz", "other"), true,
                List.of("API and Library"), Map.of("mezz", "https://media/mezz.png")), about.get("1"));
        assertFalse(about.get("2").library());
        assertFalse(about.get("3").library());
        assertEquals(List.of("Map and Information"), about.get("3").categories());
        assertTrue(about.get("4").library());
        assertFalse(about.get("5").library());

        var shown = client.projects(List.of("1", "3", "4")).stream()
                .collect(java.util.stream.Collectors.toMap(Project::id, Project::categories));
        assertEquals(List.of("API and Library"), shown.get("1"));
        assertEquals(List.of("Map and Information"), shown.get("3"));
        assertEquals(List.of("Map and Information", "API and Library"), shown.get("4"));
    }

    @Test
    void readsTheNewestCompatibleFileOfManyModsInTwoRequests() {
        server.json("POST", API + "/mods", 200, list(
                mod(1, "a", ",\"latestFilesIndexes\":[" + index(11, 2, 1) + "," + index(10, 1, 1) + ","
                        + index(12, 1, 4) + "]"),
                mod(2, "b", ",\"latestFilesIndexes\":[" + index(20, 1, 4) + "]")));
        server.json("POST", API + "/files", 200, list(
                file(10, 1, 1, "2026-01-01T00:00:00Z", null), file(11, 1, 2, "2026-02-01T00:00:00Z", null)));

        var latest = client.latestCompatible(List.of("1", "2"), ContentKind.MOD, Optional.of(Loader.FORGE), "1.20.1");

        assertEquals(List.of("1"), List.copyOf(latest.keySet()));
        assertEquals("11", latest.get("1").id());
        assertEquals(2, server.requests.stream().filter(request -> request.path().startsWith(API)).count());
    }

    @Test
    void tellsWhatTypeOfContentAProjectIs() {
        server.json(API + "/mods", 200, list(mod(1, "a", ",\"classId\":12"), mod(2, "b", ",\"classId\":6552"),
                mod(3, "c", ",\"classId\":6")));

        var kinds = client.projects(List.of("1", "2", "3")).stream().map(Project::kind).toList();

        assertEquals(List.of(ContentKind.RESOURCE_PACK, ContentKind.SHADER, ContentKind.MOD), kinds);
    }

    private static Project other(String slug) {
        return new Project(ModRecord.Source.MODRINTH, slug, slug, slug, "mezz", "", "", "", 0, 0, "", List.of(),
                List.of(), Map.of(), "", "");
    }

    @Test
    void sliceReportsTheTotalAndStopsAtTenThousand() {
        server.json(API + "/search", 200,
                "{\"data\":[" + mod(1, "a", "") + "],\"pagination\":{\"totalCount\":25000}}");

        var slice = client.slice(query(ContentKind.MOD, null, 9980), 50);

        assertEquals(10_000, slice.total());
        assertTrue(lastPath().contains("index=9980") && lastPath().contains("pageSize=20"), lastPath());
        var asked = server.requests.size();
        assertEquals(List.of(), client.slice(query(ContentKind.MOD, null, 10_000), 50).projects());
        assertEquals(asked, server.requests.size());
    }

    @Test
    void matchingAsksOnceForEachAddressWithTheQueryFilters() {
        server.json(API + "/search", 200, list(mod(238222, "m0", "")));
        var others = IntStream.range(0, 130).mapToObj(i -> other("m" + i)).toList();

        var found = client.matching(query(ContentKind.MOD, Loader.FORGE, 40), others);

        var searches = server.requests.stream()
                .map(request -> URLDecoder.decode(request.path(), StandardCharsets.UTF_8))
                .filter(path -> path.contains("/search?"))
                .toList();
        assertEquals(100, searches.size());
        for (var part : new String[] {"slug=m", "searchFilter=just enough", "gameVersion=1.20.1",
                "modLoaderTypes=[\"Forge\"]", "index=0"}) {
            assertTrue(searches.stream().allMatch(path -> path.contains(part)), part + " in " + searches.getFirst());
        }
        assertEquals(List.of("m0"), found.stream().map(Project::slug).distinct().toList());
    }

    @Test
    void theAllowanceDropsWithEveryRequestAndComesBack() {
        var now = new AtomicReference<>(Instant.parse("2026-12-27T12:00:00Z"));
        var counted = new CurseForgeClient(server::uri, () -> "session", "tests", new Sums(), now::get);
        server.json(API + "/search", 200, list());
        assertEquals(300, counted.allowance());

        counted.slice(query(ContentKind.MOD, null, 0), 20);
        counted.slice(query(ContentKind.MOD, null, 0), 20);

        assertEquals(298, counted.allowance());
        now.set(now.get().plus(Duration.ofMinutes(15)).plusSeconds(1));
        assertEquals(300, counted.allowance());
    }
}
