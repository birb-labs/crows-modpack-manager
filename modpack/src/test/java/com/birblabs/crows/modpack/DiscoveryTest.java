package com.birblabs.crows.modpack;

import static com.birblabs.crows.modpack.ModRecord.Source.CURSEFORGE;
import static com.birblabs.crows.modpack.ModRecord.Source.MODRINTH;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class DiscoveryTest {
    private static final SearchQuery QUERY =
            new SearchQuery("", ContentKind.MOD, SearchFilters.of("1.20.1", Optional.of(Loader.FORGE)), 0);

    private final Stub modrinth = new Stub(MODRINTH);
    private final Stub curseforge = new Stub(CURSEFORGE);
    private ModRecord.Source preferred = MODRINTH;
    private final Discovery discovery = new Discovery(modrinth, curseforge, () -> preferred);

    private static Project project(ModRecord.Source source, String slug, String title, String author) {
        return new Project(source, source + ":" + slug, slug, title, author, "", "", "", 0, 0, "", List.of(), List.of(),
                Map.of(), "", "");
    }

    private Project onModrinth(String name) {
        return project(MODRINTH, name, name, "someone");
    }

    private Project onCurseForge(String name) {
        return project(CURSEFORGE, name, name, "someone");
    }

    private static List<String> names(Discovery.Results results) {
        return results.entries().stream().map(entry -> entry.shown().slug()).toList();
    }

    private static Discovery.Listing listing(Discovery.Results results, String slug) {
        return results.entries().stream().filter(entry -> entry.shown().slug().equals(slug)).findFirst().orElseThrow();
    }

    private static SearchQuery query(SearchFilters filters) {
        return new SearchQuery("", ContentKind.MOD, filters, 0);
    }

    private static SearchQuery ordered(SearchSort sort) {
        return query(QUERY.filters().withSort(sort));
    }

    private static Project counted(ModRecord.Source source, String slug, long downloads, long followers, String side) {
        return new Project(source, source + ":" + slug, slug, slug, slug + " author", "", "", "", downloads, followers,
                "", List.of(), List.of(), Map.of(), "", side);
    }

    private static Project[] pageOf(ModRecord.Source source, String prefix, int first, int step) {
        return IntStream.range(0, 20)
                .mapToObj(i -> counted(source, prefix + i, first - (long) i * step, 0, "both"))
                .toArray(Project[]::new);
    }

    @Test
    void interleavesTheSitesWithoutPassingAheadOfWhatIsStillToCome() {
        modrinth.page(0, pageOf(MODRINTH, "m", 2000, 100));
        curseforge.page(0, pageOf(CURSEFORGE, "c", 5000, 10));
        curseforge.page(20, pageOf(CURSEFORGE, "d", 1500, 50));

        var first = discovery.search(ordered(SearchSort.DOWNLOADS));

        assertEquals(IntStream.range(0, 10).mapToObj(i -> "c" + i).toList(), names(first));
        assertTrue(first.further());

        var next = discovery.more(ordered(SearchSort.DOWNLOADS), first);

        assertEquals(names(first), names(next).subList(0, 10));
        assertEquals(52, next.entries().size());

        var last = discovery.more(ordered(SearchSort.DOWNLOADS), next);

        assertEquals(names(next), names(last).subList(0, 52));
        assertEquals(60, names(last).stream().distinct().count());
        var downloads = last.entries().stream().map(entry -> entry.shown().downloads()).toList();
        assertEquals(downloads.stream().sorted(Comparator.reverseOrder()).toList(), downloads);
        assertEquals(List.of(0, 20), modrinth.offsets);
        assertEquals(List.of(0, 20, 40), curseforge.offsets);
    }

    @Test
    void holdsWhatAModFoundOnNeitherSiteCouldStillPass() {
        var twice = counted(MODRINTH, "twice", 980, 0, "both");
        var alsoTwice = counted(CURSEFORGE, "twice", 980, 0, "");
        modrinth.page(0, pageOf(MODRINTH, "m", 1000, 1));
        modrinth.page(20, twice);
        curseforge.page(0, pageOf(CURSEFORGE, "c", 1000, 1));
        curseforge.page(20, alsoTwice);
        curseforge.address(alsoTwice);

        var results = discovery.search(ordered(SearchSort.DOWNLOADS));

        assertEquals("twice", names(results).getFirst());
    }

    @Test
    void looksUpOnlySoManyAddressesInOneSearch() {
        for (var page = 0; page < 10; page++) {
            modrinth.page(page * 20, pageOf(MODRINTH, "m" + page + "-", 10_000 - page * 20, 1));
        }
        curseforge.page(0, pageOf(CURSEFORGE, "c", 100, 1));

        discovery.search(ordered(SearchSort.DOWNLOADS));

        assertEquals(40, curseforge.slugCalls.size());
    }

    @Test
    void stopsLookingUpAddressesAfterAFailureAndSaysSo() {
        for (var page = 0; page < 10; page++) {
            modrinth.page(page * 20, pageOf(MODRINTH, "m" + page + "-", 10_000 - page * 20, 1));
        }
        curseforge.page(0, pageOf(CURSEFORGE, "c", 100, 1));
        curseforge.addressFailure = new ModrinthException("rate_limited");

        var results = discovery.search(ordered(SearchSort.DOWNLOADS));

        assertTrue(curseforge.slugCalls.size() <= 20, curseforge.slugCalls.size() + " lookups");
        assertEquals(Map.of("curseforge", "rate_limited"), results.failures());
    }

    private void unconfirmedOnCurseForge(int pages) {
        for (var page = 0; page < pages; page++) {
            curseforge.page(page * 20, pageOf(CURSEFORGE, "x" + page + "-", 100_000 - page * 1000, 10));
        }
    }

    private void confirmedOnModrinth() {
        modrinth.page(0, IntStream.range(0, 5)
                .mapToObj(i -> counted(MODRINTH, "here" + i, 50 - i, 0, "client"))
                .toArray(Project[]::new));
    }

    @Test
    void asksFurtherUntilSomethingCanBeAdded() {
        var client = query(QUERY.filters().withEnvironment(Environment.CLIENT));
        confirmedOnModrinth();
        unconfirmedOnCurseForge(6);
        var deep = counted(CURSEFORGE, "deep", 1, 0, "");
        curseforge.page(120, deep);
        modrinth.address(counted(MODRINTH, "deep", 1, 0, "client"));

        var first = discovery.search(client);
        var next = discovery.more(client, first);

        assertEquals(5, first.entries().size());
        assertEquals("deep", names(next).getLast());
        assertEquals(6, next.entries().size());
    }

    @Test
    void stopsOfferingMoreWhenNothingCanBeConfirmed() {
        var client = query(QUERY.filters().withEnvironment(Environment.CLIENT));
        confirmedOnModrinth();
        unconfirmedOnCurseForge(20);

        var next = discovery.more(client, discovery.search(client));

        assertEquals(5, next.entries().size());
        assertFalse(next.further());
    }

    @Test
    void curseForgeHoldsNothingBackWhenAnEnvironmentIsAsked() {
        var server = query(QUERY.filters().withEnvironment(Environment.SERVER).withSort(SearchSort.DOWNLOADS));
        for (var page = 0; page < 3; page++) {
            var from = page;
            modrinth.page(page * 20, IntStream.range(0, 20)
                    .mapToObj(i -> counted(MODRINTH, "s" + from + "-" + i, 1000 - from * 100 - i, 0, "server"))
                    .toArray(Project[]::new));
        }
        unconfirmedOnCurseForge(20);

        var first = discovery.search(server);
        var next = discovery.more(server, first);

        assertEquals(20, first.entries().size());
        assertEquals(40, next.entries().size());
        assertEquals(List.of(0, 20), modrinth.offsets);
    }

    @Test
    void showsWhatItHoldsRatherThanNothing() {
        var client = query(QUERY.filters().withEnvironment(Environment.CLIENT).withSort(SearchSort.DOWNLOADS));
        confirmedOnModrinth();
        unconfirmedOnCurseForge(20);

        var results = discovery.search(client);

        assertEquals(List.of("here0", "here1", "here2", "here3", "here4"), names(results));
    }

    @Test
    void releasesTheRestOnceNoSiteHasMore() {
        modrinth.page(0, counted(MODRINTH, "a", 1, 5, "both"), counted(MODRINTH, "b", 1, 2, "both"));
        curseforge.page(0, counted(CURSEFORGE, "c", 900, 0, ""));

        var results = discovery.search(ordered(SearchSort.FOLLOWS));

        assertEquals(List.of("a", "b", "c"), names(results));
        assertFalse(results.further());
    }

    @Test
    void addsTheDownloadsOfBothSites() {
        modrinth.page(0, counted(MODRINTH, "alone", 80, 0, "both"), counted(MODRINTH, "twice", 50, 0, "both"));
        curseforge.page(0, counted(CURSEFORGE, "twice", 60, 0, ""));

        assertEquals(List.of("twice", "alone"), names(discovery.search(ordered(SearchSort.DOWNLOADS))));
        assertEquals(List.of("alone", "twice"), names(discovery.search(ordered(SearchSort.MODRINTH_DOWNLOADS))));
    }

    @Test
    void asksCurseForgeForTheOtherCountWhenBothAreAddedUp() {
        modrinth.page(0, counted(MODRINTH, "api", 300, 0, "both"));
        curseforge.page(0, pageOf(CURSEFORGE, "c", 500, 10));
        curseforge.address(counted(CURSEFORGE, "api", 250, 0, ""));

        var results = discovery.search(ordered(SearchSort.DOWNLOADS));

        assertEquals("api", results.entries().getFirst().shown().slug());
        assertTrue(results.entries().getFirst().other().isPresent());
    }

    @Test
    void keepsOnlyWhatModrinthSaysRunsThereWhenAnEnvironmentIsAsked() {
        modrinth.page(0, counted(MODRINTH, "here", 1, 0, "client"));
        curseforge.page(0, counted(CURSEFORGE, "lost", 1, 0, ""), counted(CURSEFORGE, "paired", 1, 0, ""),
                counted(CURSEFORGE, "elsewhere", 1, 0, ""));
        modrinth.address(counted(MODRINTH, "paired", 1, 0, "client"));
        modrinth.address(counted(MODRINTH, "elsewhere", 1, 0, "server"));

        var results = discovery.search(query(QUERY.filters().withEnvironment(Environment.CLIENT)));

        assertEquals(List.of("here", "paired"), names(results).stream().sorted().toList());
    }

    @Test
    void leavesOutASiteThatLacksOneOfTheTags() {
        modrinth.page(0, onModrinth("a"));
        curseforge.page(0, onCurseForge("b"));
        var tags = Set.of(new SearchTag("Addons", null, 426));

        var results = discovery.search(query(QUERY.filters().withTags(tags)));

        assertEquals(List.of("b"), names(results));
        assertEquals(List.of(), modrinth.offsets);
        assertEquals(Map.of(), results.failures());
        assertFalse(results.further());

        curseforge.failure = new ModrinthException("offline");
        assertEquals("offline",
                assertThrows(ModrinthException.class, () -> discovery.search(query(QUERY.filters().withTags(tags)))).code());
    }

    @Test
    void namesTheTagsOfBothSitesOnce() {
        modrinth.tags = List.of(new SearchTag("Magic", "magic", null), new SearchTag("Worldgen", "worldgen", null));
        curseforge.tags = List.of(new SearchTag("Addons", null, 426), new SearchTag("Magic", null, 419));

        assertEquals(new Discovery.Tags(List.of(new SearchTag("Addons", null, 426),
                new SearchTag("Magic", "magic", 419), new SearchTag("Worldgen", "worldgen", null)), true),
                discovery.tags(ContentKind.MOD));

        curseforge.tags = null;
        assertEquals(new Discovery.Tags(modrinth.tags, false), discovery.tags(ContentKind.MOD));
    }

    @Test
    void sameNeedsTwoOfThree() {
        assertTrue(Discovery.same(project(MODRINTH, "jade", "Jade \uD83D\uDD0D", ""),
                project(CURSEFORGE, "jade", "Jade", "Snownee")));
        assertTrue(Discovery.same(project(MODRINTH, "iris", "Iris Shaders", "coderbot"),
                project(CURSEFORGE, "iris", "Iris", "Coderbot")));
        assertTrue(Discovery.same(project(MODRINTH, "jei", "Just Enough Items", "mezz"),
                project(CURSEFORGE, "just-enough-items", "Just-Enough Items", "mezz")));
        assertFalse(Discovery.same(project(MODRINTH, "sodium", "Sodium", "jellysquid3"),
                project(CURSEFORGE, "sodium-reforged", "Sodium", "somebody")));
        assertFalse(Discovery.same(project(MODRINTH, "iris", "Iris Shaders", "coderbot"),
                project(CURSEFORGE, "irisshaders", "Iris", "coderbot")));
        assertFalse(Discovery.same(project(MODRINTH, "a", "Lib", ""), project(CURSEFORGE, "b", "Lib", "")));
        assertFalse(Discovery.same(project(MODRINTH, "", "Lib", ""), project(CURSEFORGE, "", "Lib", "")));
    }

    @Test
    void mergesByRankAndPreferenceBreaksTies() {
        modrinth.page(0, onModrinth("alpha"), onModrinth("beta"), onModrinth("shared"));
        curseforge.page(0, onCurseForge("shared"), onCurseForge("delta"));

        var results = discovery.search(QUERY);

        assertEquals(List.of("alpha", "shared", "beta", "delta"), names(results));
        assertEquals(MODRINTH, listing(results, "shared").shown().source());
        assertEquals(Optional.of(onCurseForge("shared").ref()), listing(results, "shared").other());
        assertEquals(Optional.empty(), listing(results, "alpha").other());
        assertFalse(results.further());
        assertEquals(Map.of(), results.failures());

        preferred = CURSEFORGE;
        results = discovery.search(QUERY);

        assertEquals(List.of("shared", "alpha", "delta", "beta"), names(results));
        assertEquals(CURSEFORGE, listing(results, "shared").shown().source());
        assertEquals(Optional.of(onModrinth("shared").ref()), listing(results, "shared").other());
    }

    @Test
    void asksModrinthAboutCurseForgeOnlySlugsOnce() {
        modrinth.page(0, onModrinth("shared"));
        curseforge.page(0, onCurseForge("first"), onCurseForge("second"), onCurseForge("shared"));
        modrinth.address(project(MODRINTH, "first", "first", ""));

        var results = discovery.search(QUERY);

        assertEquals(List.of(List.of("first", "second")), modrinth.slugCalls);
        assertEquals(List.of(), curseforge.slugCalls);
        var first = listing(results, "first");
        assertEquals(MODRINTH, first.shown().source());
        assertEquals("someone", first.shown().author());
        assertEquals(Optional.of(onCurseForge("first").ref()), first.other());
        assertEquals(Optional.empty(), listing(results, "second").other());
    }

    @Test
    void appendsWithoutReordering() {
        modrinth.page(0, IntStream.range(0, 20).mapToObj(i -> onModrinth("m" + i)).toArray(Project[]::new));
        var forge = new ArrayList<>(IntStream.range(0, 19).mapToObj(i -> onCurseForge("c" + i)).toList());
        forge.addFirst(onCurseForge("late"));
        curseforge.page(0, forge.toArray(Project[]::new));
        modrinth.page(20, onModrinth("late"), onModrinth("m0"), onModrinth("new"));
        curseforge.page(20, IntStream.range(20, 40).mapToObj(i -> onCurseForge("c" + i)).toArray(Project[]::new));

        var first = discovery.search(QUERY);
        var second = discovery.more(QUERY, first);

        assertEquals(names(first), names(second).subList(0, 40));
        assertEquals(Optional.empty(), listing(first, "late").other());
        assertEquals(Optional.of(onModrinth("late").ref()), listing(second, "late").other());
        assertEquals(CURSEFORGE, listing(second, "late").shown().source());
        assertEquals(61, second.entries().size());
        assertFalse(second.modrinthMore());
        assertTrue(second.further());

        discovery.more(QUERY, second);

        assertEquals(List.of(0, 20), modrinth.offsets);
        assertEquals(List.of(0, 20, 40), curseforge.offsets);
    }

    @Test
    void keepsTheSiteThatAnswered() {
        modrinth.page(0, onModrinth("alpha"));
        curseforge.failure = new ModrinthException("unauthorized");

        var results = discovery.search(QUERY);

        assertEquals(List.of("alpha"), names(results));
        assertEquals(Map.of("curseforge", "unauthorized"), results.failures());
        assertFalse(results.further());
        assertEquals(List.of(), modrinth.slugCalls);

        modrinth.failure = new ModrinthException("offline");

        assertEquals("offline", assertThrows(ModrinthException.class, () -> discovery.search(QUERY)).code());
        preferred = CURSEFORGE;
        assertEquals("unauthorized", assertThrows(ModrinthException.class, () -> discovery.search(QUERY)).code());
    }

    @Test
    void aServerWithoutCurseForgeIsNotTheReasonForASearchThatFailed() {
        modrinth.failure = new ModrinthException("offline");
        curseforge.failure = new ModrinthException("curseforge_off");
        preferred = CURSEFORGE;

        assertEquals("offline", assertThrows(ModrinthException.class, () -> discovery.search(QUERY)).code());
    }

    @Test
    void asksAgainForAPageThatFailed() {
        modrinth.page(0, onModrinth("alpha"));
        curseforge.page(0, IntStream.range(0, 20).mapToObj(i -> onCurseForge("c" + i)).toArray(Project[]::new));
        var first = discovery.search(QUERY);
        curseforge.failure = new ModrinthException("rate_limited");

        var failed = discovery.more(QUERY, first);
        curseforge.failure = null;
        curseforge.page(20, onCurseForge("next"));
        var again = discovery.more(QUERY, failed);

        assertEquals(Map.of("curseforge", "rate_limited"), failed.failures());
        assertTrue(failed.further());
        assertEquals(names(first), names(failed));
        assertEquals(Map.of(), again.failures());
        assertEquals("next", names(again).getLast());
    }

    @Test
    void findsTheTwinByAddress() {
        modrinth.address(onModrinth("jade"));
        modrinth.address(project(MODRINTH, "lib", "Another Library", "else"));
        curseforge.address(onCurseForge("create"));

        assertEquals(Optional.of(onModrinth("jade").ref()), discovery.twin(onCurseForge("jade"), ContentKind.MOD));
        assertEquals(Optional.empty(), discovery.twin(onCurseForge("lib"), ContentKind.MOD));
        assertEquals(Optional.of(onCurseForge("create").ref()), discovery.twin(onModrinth("create"), ContentKind.MOD));
    }

    private static final class Stub implements Catalog {
        private final ModRecord.Source source;
        private final Map<Integer, List<Project>> pages = new HashMap<>();
        private final Map<String, Project> addresses = new HashMap<>();
        final List<Integer> offsets = new ArrayList<>();
        final List<List<String>> slugCalls = Collections.synchronizedList(new ArrayList<>());
        ModrinthException failure;
        ModrinthException addressFailure;
        List<SearchTag> tags = List.of();

        Stub(ModRecord.Source source) {
            this.source = source;
        }

        void page(int offset, Project... projects) {
            pages.put(offset, List.of(projects));
        }

        void address(Project project) {
            addresses.put(project.slug(), project);
        }

        @Override
        public ModRecord.Source source() {
            return source;
        }

        @Override
        public List<SearchTag> tags(ContentKind kind) {
            if (tags == null) {
                throw new ModrinthException("offline");
            }
            return tags;
        }

        @Override
        public List<Project> search(SearchQuery query) {
            if (failure != null) {
                throw failure;
            }
            offsets.add(query.offset());
            return pages.getOrDefault(query.offset(), List.of());
        }

        @Override
        public List<ProjectVersion> allVersions(String projectId, ContentKind kind, Optional<Loader> loader,
                String minecraft) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Map<String, About> about(List<String> ids) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<Project> bySlug(List<String> slugs, ContentKind kind) {
            slugCalls.add(slugs);
            if (addressFailure != null) {
                throw addressFailure;
            }
            return slugs.stream().filter(addresses::containsKey).map(addresses::get).toList();
        }

        @Override
        public Project project(String id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<Project> projects(List<String> ids) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<ProjectVersion> versions(String projectId, ContentKind kind, Optional<Loader> loader,
                String minecraft) {
            throw new UnsupportedOperationException();
        }

        @Override
        public ProjectVersion version(String projectId, String versionId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<ProjectVersion> versionsById(List<String> versionIds) {
            throw new UnsupportedOperationException();
        }

        @Override
        public String changelog(String projectId, String versionId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Map<Path, ProjectVersion> recognise(List<Path> files) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Map<Path, ProjectVersion> newer(List<Installed> installed, ContentKind kind, Optional<Loader> loader,
                String minecraft) {
            throw new UnsupportedOperationException();
        }
    }
}
