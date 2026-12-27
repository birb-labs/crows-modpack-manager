package com.birblabs.crows.modpack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.birblabs.crows.account.FakeServer;
import java.io.IOException;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ModrinthClientTest {
    static final String VERSION = """
            {"id":"v2","project_id":"p1","name":"Two","version_number":"2.0","version_type":"beta",
             "date_published":"2026-02-01T00:00:00Z","changelog":"new","loaders":["forge"],"game_versions":["1.20.1"],
             "dependencies":[{"project_id":"dep","version_id":null,"dependency_type":"required"}],
             "files":[{"url":"https://cdn.modrinth.com/a-sources.jar","filename":"a-sources.jar","primary":false,"size":1,
                       "hashes":{"sha512":"00"}},
                      {"url":"https://cdn.modrinth.com/a.jar","filename":"a.jar","primary":true,"size":2,
                       "hashes":{"sha512":"ab"}}]}""";

    private final FakeServer server = new FakeServer();
    private final ModrinthClient client = new ModrinthClient(server.uri(), "tests/1.0");

    @TempDir
    Path dir;

    @AfterEach
    void stop() {
        server.close();
    }

    private String decoded() {
        return URLDecoder.decode(server.last().path(), StandardCharsets.UTF_8);
    }

    @Test
    void searchesForTheInstanceVersionAndLoader() {
        server.json("/search", 200, """
                {"hits":[{"project_id":"p1","slug":"iris","title":"Iris","author":"coder","description":"shaders",
                          "icon_url":"https://cdn.modrinth.com/i.webp","downloads":7,"follows":3}]}""");

        var found = client.slice(new SearchQuery("iris shaders", ContentKind.MOD, only(Loader.FORGE), 20), 20).projects();

        assertEquals("p1", found.getFirst().id());
        assertEquals("coder", found.getFirst().author());
        assertEquals(7, found.getFirst().downloads());
        var path = decoded();
        assertTrue(path.contains("facets=[[\"project_type:mod\"],[\"versions:1.20.1\"],[\"categories:forge\"]]"), path);
        assertTrue(path.contains("query=iris shaders") && path.contains("offset=20") && path.contains("limit=20"), path);
    }

    @Test
    void searchesPacksWithoutALoaderAndQuiltAlsoAcceptsFabric() {
        server.json("/search", 200, "{\"hits\":[]}");

        client.slice(new SearchQuery("", ContentKind.RESOURCE_PACK, only(Loader.FORGE), 0), 20).projects();
        assertTrue(decoded().contains("facets=[[\"project_type:resourcepack\"],[\"versions:1.20.1\"]]"), decoded());

        client.slice(new SearchQuery("", ContentKind.MOD, only(Loader.QUILT), 0), 20).projects();
        assertTrue(decoded().contains("[\"categories:fabric\",\"categories:quilt\"]"), decoded());

        assertEquals(List.of("quilt", "fabric"), ModrinthClient.loaderIds(ContentKind.MOD, Optional.of(Loader.QUILT)));
        assertEquals(List.of("minecraft"), ModrinthClient.loaderIds(ContentKind.RESOURCE_PACK, Optional.empty()));
        assertEquals(List.of("iris", "optifine", "canvas", "vanilla"),
                ModrinthClient.loaderIds(ContentKind.SHADER, Optional.of(Loader.FORGE)));
    }

    private static SearchFilters only(Loader loader) {
        return SearchFilters.of("1.20.1", Optional.ofNullable(loader));
    }

    @Test
    void searchesWithEveryFilterAndTheChosenOrder() {
        server.json("/search", 200, "{\"hits\":[]}");
        var filters = new SearchFilters(List.of("1.20.1", "1.21.1"), Set.of(Loader.NEOFORGE, Loader.FORGE),
                Set.of(new SearchTag("Technology", "technology", 412), new SearchTag("Magic", "magic", 419)),
                Environment.CLIENT, SearchSort.FOLLOWS);

        client.slice(new SearchQuery("", ContentKind.MOD, filters, 0), 20).projects();

        var path = decoded();
        assertTrue(path.contains("facets=[[\"project_type:mod\"],[\"versions:1.20.1\",\"versions:1.21.1\"],"
                + "[\"categories:forge\",\"categories:neoforge\"],[\"categories:magic\"],[\"categories:technology\"],"
                + "[\"client_side:required\",\"client_side:optional\"],[\"server_side:unsupported\"]]"), path);
        assertTrue(path.contains("index=follows"), path);
    }

    @Test
    void asksEachEnvironmentAndOrderInTheSitesOwnWords() {
        server.json("/search", 200, "{\"hits\":[]}");
        var sides = Map.of(
                Environment.SERVER, "[\"server_side:required\",\"server_side:optional\"],[\"client_side:unsupported\"]",
                Environment.BOTH, "[\"client_side:required\",\"client_side:optional\"],"
                        + "[\"server_side:required\",\"server_side:optional\"]");
        sides.forEach((side, facets) -> {
            client.slice(new SearchQuery("", ContentKind.MOD, only(null).withEnvironment(side), 0), 20).projects();
            assertTrue(decoded().contains(facets), decoded());
        });
        var orders = Map.of(SearchSort.RELEVANCE, "relevance", SearchSort.MODRINTH_DOWNLOADS, "downloads",
                SearchSort.CURSEFORGE_DOWNLOADS, "downloads", SearchSort.DOWNLOADS, "downloads",
                SearchSort.UPDATED, "updated", SearchSort.CREATED, "newest");
        orders.forEach((sort, index) -> {
            client.slice(new SearchQuery("", ContentKind.MOD, only(null).withSort(sort), 0), 20).projects();
            assertTrue(decoded().contains("index=" + index), decoded());
        });
    }

    @Test
    void keepsWhenEachHitWasMadeAndChanged() {
        server.json("/search", 200, """
                {"hits":[{"project_id":"p1","slug":"iris","title":"Iris","date_created":"2025-01-01T00:00:00Z",
                          "date_modified":"2026-01-01T00:00:00Z"}]}""");

        var found = client.slice(new SearchQuery("", ContentKind.MOD, only(null), 0), 20).projects().getFirst();

        assertEquals("2025-01-01T00:00:00Z", found.created());
        assertEquals("2026-01-01T00:00:00Z", found.updated());
    }

    @Test
    void listsItsTags() {
        server.json("/tag/category", 200, """
                [{"name":"game-mechanics","project_type":"mod"},{"name":"technology","project_type":"mod"},
                 {"name":"16x","project_type":"resourcepack"}]""");

        assertEquals(List.of(new SearchTag("Game mechanics", "game-mechanics", null),
                new SearchTag("Technology", "technology", null)), client.tags(ContentKind.MOD));
    }

    @Test
    void readsAProjectWithItsAuthorAndAVersionList() {
        server.json("/project/p1", 200, """
                {"id":"p1","slug":"iris","title":"Iris","description":"short","body":"# long","icon_url":null,
                 "downloads":9,"followers":4,"license":{"id":"LGPL-3.0"},"categories":["optimization"],
                 "gallery":[{"url":"https://cdn.modrinth.com/g.png","ordering":0}],"source_url":"https://example.org/src",
                 "discord_url":null,"updated":"2026-01-01T00:00:00Z"}""");
        server.json("/project/p1/members", 200, "[{\"role\":\"Member\",\"user\":{\"username\":\"b\"}},{\"role\":\"Owner\",\"user\":{\"username\":\"a\"}}]");
        server.json("/project/p1/version", 200, "[" + VERSION + "]");

        var project = client.project("p1");

        assertEquals("a", project.author());
        assertEquals("LGPL-3.0", project.license());
        assertEquals(List.of("https://cdn.modrinth.com/g.png"), project.gallery());
        assertEquals("https://example.org/src", project.links().get("source"));
        assertEquals(1, project.links().size());
        assertEquals("", project.iconUrl());

        var version = client.versions("p1", List.of("forge"), Optional.of("1.20.1")).getFirst();

        assertTrue(decoded().contains("loaders=[\"forge\"]") && decoded().contains("game_versions=[\"1.20.1\"]"), decoded());
        assertEquals("a.jar", version.file().filename());
        assertEquals("ab", version.file().hash());
        assertEquals("dep", version.dependencies().getFirst().projectId());
        assertEquals("beta", version.type());
    }

    @Test
    void identifiesItselfAndAsksForTheLatestCompatibleVersions() {
        server.json("/version_files/update", 200, "{\"abc\":" + VERSION + "}");

        var latest = client.latest(List.of("abc"), List.of("forge"), "1.20.1", List.of("release"));

        assertEquals("v2", latest.get("abc").id());
        assertEquals("tests/1.0", server.last().userAgent());
        assertEquals("{\"hashes\":[\"abc\"],\"algorithm\":\"sha512\",\"loaders\":[\"forge\"],"
                + "\"game_versions\":[\"1.20.1\"],\"version_types\":[\"release\"]}", server.last().text());
    }

    @Test
    void asksNothingAboutNothing() {
        assertTrue(client.byHashes(List.of()).isEmpty());
        assertTrue(client.projects(List.of()).isEmpty());
        assertTrue(client.latest(List.of(), List.of("forge"), "1.20.1", List.of("release")).isEmpty());
        assertTrue(server.requests.isEmpty());
    }

    private static String sha512(byte[] content) throws NoSuchAlgorithmException {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-512").digest(content));
    }

    @Test
    void savesADownloadThatMatchesItsSum() throws Exception {
        var content = "jar".getBytes();
        server.reply("/files/a.jar", 200, "application/java-archive", content);
        var target = dir.resolve("a.jar");

        client.download(new FileRef(server.uri() + "/files/a.jar", "a.jar", "sha512", sha512(content), 3), target);

        assertEquals("jar", Files.readString(target));
    }

    @Test
    void saysWhyADownloadWasRefused() throws IOException {
        var file = new FileRef(server.uri() + "/busy.jar", "busy.jar", "sha512", "ab", 1);
        for (var reply : Map.of(429, "rate_limited", 503, "server_error", 404, "not_found").entrySet()) {
            server.json("/busy.jar", reply.getKey(), "no");

            var error = assertThrows(ModrinthException.class, () -> client.download(file, dir.resolve("busy.jar")));

            assertEquals(reply.getValue(), error.code());
        }
    }

    @Test
    void waitsOutTheRateLimitAndAsksAgain() {
        server.json("/version/a", 200, """
                {"id":"a","project_id":"p","name":"A","version_number":"1","version_type":"release",
                 "date_published":"2026-01-01T00:00:00Z",
                 "files":[{"url":"https://example.com/a.jar","filename":"a.jar","primary":true,"size":1,
                           "hashes":{"sha512":"ab"}}]}""");
        server.limit("/version/a", 0);

        assertEquals("a", client.version("a").id());
        assertEquals(2, server.requests.size());
    }

    @Test
    void doesNotSitThroughALongRateLimit() {
        server.limit("/version/a", 3600);

        assertEquals("rate_limited", assertThrows(ModrinthException.class, () -> client.version("a")).code());
        assertEquals(1, server.requests.size());
    }

    @Test
    void reportsTooManyRequests() {
        server.json("/version/a", 429, "no");

        assertEquals("rate_limited", assertThrows(ModrinthException.class, () -> client.version("a")).code());
    }

    @Test
    void refusesAWrongSum() throws IOException {
        server.reply("/files/a.jar", 200, "application/java-archive", "other".getBytes());

        var error = assertThrows(ModrinthException.class,
                () -> client.download(new FileRef(server.uri() + "/files/a.jar", "a.jar", "sha512", "ab", 3), dir.resolve("a.jar")));

        assertEquals("bad_download", error.code());
        try (var left = Files.list(dir)) {
            assertEquals(0, left.count());
        }
    }

    @Test
    void refusesPlainHttpOutsideThisMachine() {
        for (var url : new String[] {"http://example.com/a.jar", "file:///etc/passwd", "not a url"}) {
            var error = assertThrows(ModrinthException.class,
                    () -> client.download(new FileRef(url, "a.jar", "sha512", "ab", 1), dir.resolve("a.jar")), url);

            assertEquals("bad_download", error.code());
        }
    }

    @Test
    void turnsOddRepliesIntoServerErrors() {
        server.reply("/project/p1/version", 200, "text/html", "<html></html>".getBytes());
        assertEquals("server_error", assertThrows(ModrinthException.class,
                () -> client.versions("p1", List.of(), Optional.empty())).code());

        server.json("/search", 500, "{}");
        assertEquals("server_error", assertThrows(ModrinthException.class,
                () -> client.slice(new SearchQuery("", ContentKind.MOD, only(null), 0), 20).projects()).code());

        server.json("/version/v1", 200, "{\"id\":\"v1\"}");
        assertEquals("server_error", assertThrows(ModrinthException.class, () -> client.version("v1")).code());
    }

    @Test
    void reportsNoNetworkAsOffline() {
        var closed = new ModrinthClient(URI.create("http://127.0.0.1:9"), "tests/1.0");

        assertEquals("offline", assertThrows(ModrinthException.class, () -> closed.version("v1")).code());
        assertFalse(server.requests.size() > 0);
    }

    @Test
    void tellsWhoMadeEachProjectAndWhichAreLibraries() {
        server.json("/projects", 200, """
                [{"id":"p1","slug":"api","title":"Api","icon_url":"https://cdn.modrinth.com/i.png","team":"t1",
                  "categories":["library"]},
                 {"id":"p2","slug":"map","title":"Map","icon_url":null,"team":"t2","categories":["utility"],
                  "additional_categories":["library"]},
                 {"id":"p3","slug":"ore","title":"Ore","team":"t3","categories":["worldgen"]},
                 {"id":"p4","slug":"jei","title":"Just Enough Items","description":"View Items and Recipes",
                  "team":"t3","categories":["library","utility"]},
                 {"id":"p5","slug":"geckolib","title":"GeckoLib","description":"Animations","team":"t3",
                  "categories":["game-mechanics","library"]}]""");
        server.json("/teams", 200, """
                [[{"team_id":"t1","role":"Member","user":{"username":"helper"}},
                  {"team_id":"t1","role":"Owner","user":{"username":"maker","avatar_url":"https://cdn.modrinth.com/maker.png"}}],
                 [{"team_id":"t2","role":"Owner","user":{"username":"carto"}}],[]]""");

        var about = client.about(List.of("p1", "p2", "p3", "p4", "p5"));

        assertEquals(new Catalog.About("Api", "https://cdn.modrinth.com/i.png", List.of("maker", "helper"), true,
                List.of("library"), Map.of("maker", "https://cdn.modrinth.com/maker.png")), about.get("p1"));
        assertEquals(List.of("utility"), about.get("p2").categories());
        assertFalse(about.get("p2").library());
        assertEquals(List.of("utility"), about.get("p4").categories());
        assertFalse(about.get("p4").library());
        assertEquals(List.of("game-mechanics", "library"), about.get("p5").categories());
        assertTrue(about.get("p5").library());

        var projects = client.projects(List.of("p1", "p2", "p3", "p4", "p5"));
        var shown = projects.stream().collect(java.util.stream.Collectors.toMap(Project::id, Project::categories));
        assertEquals(List.of("library"), shown.get("p1"));
        assertEquals(List.of("utility"), shown.get("p4"));
        assertEquals(List.of("game-mechanics", "library"), shown.get("p5"));
        assertEquals(new Catalog.About("Ore", "", List.of(), false, List.of("worldgen")), about.get("p3"));
    }

    @Test
    void keepsTheNamesWhenTheTeamsCannotBeRead() {
        server.json("/projects", 200, "[{\"id\":\"p1\",\"slug\":\"api\",\"title\":\"Api\",\"team\":\"t1\"}]");
        server.json("/teams", 500, "{}");

        assertEquals(new Catalog.About("Api", "", List.of(), false, List.of()), client.about(List.of("p1")).get("p1"));
    }

    @Test
    void readsTheNewestCompatibleVersion() {
        server.json("/project/p1/version", 200, "[" + VERSION.replace("\"id\":\"v2\"", "\"id\":\"old\"")
                .replace("2026-02-01", "2026-01-01") + "," + VERSION + "]");

        var latest = client.latestCompatible(List.of("p1"), ContentKind.MOD, Optional.of(Loader.FORGE), "1.20.1");

        assertEquals("v2", latest.get("p1").id());
    }

    @Test
    void tellsWhatTypeOfContentAProjectIs() {
        server.json("/projects", 200, """
                [{"id":"a","slug":"a","title":"A","project_type":"resourcepack"},
                 {"id":"b","slug":"b","title":"B","project_type":"shader"},
                 {"id":"c","slug":"c","title":"C","project_type":"mod"},
                 {"id":"d","slug":"d","title":"D","project_type":"modpack"}]""");

        var kinds = client.projects(List.of("a", "b", "c", "d")).stream().map(Project::kind).toList();

        assertEquals(java.util.Arrays.asList(ContentKind.RESOURCE_PACK, ContentKind.SHADER, ContentKind.MOD, null),
                kinds);
    }

    @Test
    void sliceReportsTheTotalAndAsksForTheLimit() {
        server.json("/search", 200, "{\"hits\":[],\"total_hits\":321}");

        var slice = client.slice(new SearchQuery("", ContentKind.MOD, only(null), 100), 50);

        assertEquals(321, slice.total());
        assertTrue(decoded().contains("offset=100&limit=50"), decoded());
    }

    @Test
    void matchingSearchesAmongTheAddressesOfTheOtherSite() {
        server.json("/projects", 200, "[{\"id\":\"p1\",\"slug\":\"jei\",\"title\":\"JEI\"}]");
        server.json("/search", 200, "{\"hits\":[{\"project_id\":\"p1\",\"slug\":\"jei\",\"title\":\"JEI\"}]}");
        var other = new Project(ModRecord.Source.CURSEFORGE, "7", "jei", "JEI", "mezz", "", "", "", 0, 0, "",
                List.of(), List.of(), Map.of(), "", "");

        var found = client.matching(new SearchQuery("items", ContentKind.MOD, only(Loader.FORGE), 40), List.of(other));

        assertEquals(List.of("p1"), found.stream().map(Project::id).toList());
        assertEquals(2, server.requests.size());
        var path = decoded();
        assertTrue(path.contains("query=items") && path.contains("[\"project_id:p1\"]")
                && path.contains("[\"categories:forge\"]") && path.contains("offset=0"), path);
    }

    @Test
    void matchingNothingAsksNothing() {
        assertEquals(List.of(), client.matching(new SearchQuery("", ContentKind.MOD, only(null), 0), List.of()));
        assertEquals(0, server.requests.size());
    }
}
