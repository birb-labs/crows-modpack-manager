package com.birblabs.crows.modpack;

import static com.birblabs.crows.modpack.ModRecord.Source.CURSEFORGE;
import static com.birblabs.crows.modpack.ModRecord.Source.MODRINTH;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
        final List<List<String>> slugCalls = new ArrayList<>();
        ModrinthException failure;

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
            return List.of();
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
