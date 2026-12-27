package com.birblabs.crows.modpack;

import static com.birblabs.crows.modpack.ModRecord.Source.CURSEFORGE;
import static com.birblabs.crows.modpack.ModRecord.Source.MODRINTH;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class SearchPagerTest {
    private static final SearchFilters FILTERS = SearchFilters.of("1.20.1", Optional.of(Loader.FORGE));

    private final Memory modrinth = new Memory(MODRINTH);
    private final Memory curseforge = new Memory(CURSEFORGE);

    private static Project project(ModRecord.Source source, String slug, long downloads) {
        return new Project(source, source + ":" + slug, slug, slug, slug + " author", "", "", "", downloads, 0, "",
                List.of(), List.of(), Map.of(), Instant.ofEpochSecond(downloads).toString(), "both");
    }

    private static SearchQuery query(SearchSort sort) {
        return new SearchQuery("", ContentKind.MOD, FILTERS.withSort(sort), 0);
    }

    private SearchPager pager(SearchSort sort, ModRecord.Source preferred, int size) {
        return new SearchPager(modrinth, curseforge, preferred, query(sort), size);
    }

    private static List<String> slugs(SearchPager.Page page) {
        return page.entries().stream().map(entry -> entry.shown().slug()).toList();
    }

    private void fill(Memory site, String prefix, int count, long seed) {
        var random = new Random(seed);
        var downloads = 1_000_000L;
        for (var i = 0; i < count; i++) {
            downloads -= 1 + random.nextInt(50);
            site.add(project(site.source, prefix + i, downloads));
        }
    }

    // Both lists read whole and merged, the slow way the pager has to agree with.
    private List<Project> merged(SearchSort sort, ModRecord.Source preferred) {
        var first = sort == SearchSort.CURSEFORGE_DOWNLOADS
                || sort != SearchSort.MODRINTH_DOWNLOADS && preferred == CURSEFORGE ? curseforge : modrinth;
        var second = first == modrinth ? curseforge : modrinth;
        var all = new ArrayList<Project>();
        if (sort == SearchSort.RELEVANCE) {
            for (var i = 0; i < Math.max(first.all.size(), second.all.size()); i++) {
                if (i < first.all.size()) {
                    all.add(first.all.get(i));
                }
                if (i < second.all.size()) {
                    all.add(second.all.get(i));
                }
            }
        } else {
            all.addAll(first.all);
            all.addAll(second.all);
            if (sort == SearchSort.DOWNLOADS || sort == SearchSort.UPDATED) {
                all.sort(Comparator.comparingLong(Project::downloads).reversed());
            }
        }
        return all;
    }

    private List<String> expected(List<Project> merged, ModRecord.Source preferred, int page, int size) {
        var first = preferred == MODRINTH ? modrinth : curseforge;
        return merged.subList(page * size, Math.min(merged.size(), (page + 1) * size)).stream()
                .filter(project -> project.source() == preferred
                        || first.all.stream().noneMatch(found -> found.slug().equals(project.slug())))
                .map(Project::slug)
                .toList();
    }

    @Test
    void everyPageEqualsTheFullMerge() {
        fill(modrinth, "m", 137, 1);
        fill(curseforge, "c", 90, 2);
        for (var i = 0; i < 15; i++) {
            var twin = modrinth.all.get(i * 7);
            curseforge.all.set(i * 5, project(CURSEFORGE, twin.slug(), curseforge.all.get(i * 5).downloads()));
        }

        for (var sort : List.of(SearchSort.RELEVANCE, SearchSort.DOWNLOADS, SearchSort.UPDATED)) {
            var pager = pager(sort, MODRINTH, 20);
            var merged = merged(sort, MODRINTH);
            var pages = (merged.size() + 19) / 20;
            for (var number = pages - 1; number >= 0; number--) {
                var page = pager.page(number);
                assertEquals(pages, page.pages(), sort.name());
                assertEquals(expected(merged, MODRINTH, number, 20), slugs(page), sort + " " + number);
            }
        }
    }

    @Test
    void jumpingToTheLastPageAsksLittle() {
        fill(modrinth, "m", 10_000, 1);
        fill(curseforge, "c", 10_000, 2);
        var pager = pager(SearchSort.DOWNLOADS, MODRINTH, 20);

        var last = pager.page(999);

        assertEquals(999, last.number());
        assertEquals(expected(merged(SearchSort.DOWNLOADS, MODRINTH), MODRINTH, 999, 20), slugs(last));
        assertTrue(modrinth.calls <= 16, "modrinth " + modrinth.calls);
        assertTrue(curseforge.calls <= 16, "curseforge " + curseforge.calls);
    }

    @Test
    void aModOnBothSitesCountsByThePreferredSite() {
        modrinth.add(project(MODRINTH, "both", 10), project(MODRINTH, "low", 1));
        curseforge.add(project(CURSEFORGE, "big", 500), project(CURSEFORGE, "both", 400));

        assertEquals(List.of("big", "both", "low"), slugs(pager(SearchSort.DOWNLOADS, MODRINTH, 20).page(0)));
        var listed = pager(SearchSort.DOWNLOADS, MODRINTH, 20).page(0).entries().get(1);
        assertEquals(new ProjectRef(MODRINTH, "MODRINTH:both"), listed.shown().ref());
        assertEquals(Optional.of(new ProjectRef(CURSEFORGE, "CURSEFORGE:both")), listed.other());

        assertEquals(List.of("big", "both", "low"), slugs(pager(SearchSort.DOWNLOADS, CURSEFORGE, 20).page(0)));
        listed = pager(SearchSort.DOWNLOADS, CURSEFORGE, 20).page(0).entries().get(1);
        assertEquals(new ProjectRef(CURSEFORGE, "CURSEFORGE:both"), listed.shown().ref());
        assertEquals(Optional.of(new ProjectRef(MODRINTH, "MODRINTH:both")), listed.other());
    }

    @Test
    void relevanceAlternates() {
        modrinth.add(project(MODRINTH, "a", 0), project(MODRINTH, "b", 0), project(MODRINTH, "c", 0));
        curseforge.add(project(CURSEFORGE, "x", 0));

        assertEquals(List.of("a", "x", "b", "c"), slugs(pager(SearchSort.RELEVANCE, MODRINTH, 20).page(0)));
        assertEquals(List.of("x", "a", "b", "c"), slugs(pager(SearchSort.RELEVANCE, CURSEFORGE, 20).page(0)));
    }

    @Test
    void followersPutCurseForgeAfterModrinth() {
        modrinth.add(project(MODRINTH, "a", 1), project(MODRINTH, "b", 1));
        curseforge.add(project(CURSEFORGE, "x", 999));

        assertEquals(List.of("a", "b", "x"), slugs(pager(SearchSort.FOLLOWS, CURSEFORGE, 20).page(0)));
        assertEquals(List.of("x", "a", "b"), slugs(pager(SearchSort.CURSEFORGE_DOWNLOADS, MODRINTH, 20).page(0)));
    }

    @Test
    void anEnvironmentAsksOnlyModrinth() {
        modrinth.add(project(MODRINTH, "a", 1));
        curseforge.add(project(CURSEFORGE, "x", 1));
        var client = new SearchQuery("", ContentKind.MOD, FILTERS.withEnvironment(Environment.CLIENT), 0);

        var page = new SearchPager(modrinth, curseforge, MODRINTH, client, 20).page(0);

        assertEquals(List.of("a"), slugs(page));
        assertEquals(0, curseforge.calls);
    }

    @Test
    void aSiteSwitchedOffIsNotAsked() {
        modrinth.add(project(MODRINTH, "a", 1));
        curseforge.add(project(CURSEFORGE, "x", 1));
        var only = new SearchQuery("", ContentKind.MOD, FILTERS.withSites(Set.of(CURSEFORGE)), 0);

        assertEquals(List.of("x"), slugs(new SearchPager(modrinth, curseforge, MODRINTH, only, 20).page(0)));
        assertEquals(0, modrinth.calls);
    }

    @Test
    void oneFailingSiteLeavesTheOther() {
        modrinth.add(project(MODRINTH, "a", 1));
        curseforge.failure = new ModrinthException("curseforge_unavailable");

        var page = pager(SearchSort.RELEVANCE, MODRINTH, 20).page(0);

        assertEquals(List.of("a"), slugs(page));
        assertEquals(Map.of("curseforge", "curseforge_unavailable"), page.failures());

        modrinth.failure = new ModrinthException("offline");
        assertEquals("offline", assertThrows(ModrinthException.class,
                () -> pager(SearchSort.RELEVANCE, MODRINTH, 20).page(0)).code());
    }

    @Test
    void aPageThatFailedIsAskedAgain() {
        fill(modrinth, "m", 60, 1);
        curseforge.failure = new ModrinthException("offline");
        var pager = pager(SearchSort.RELEVANCE, MODRINTH, 20);
        assertEquals(1, pager.page(0).failures().size());

        curseforge.failure = null;
        curseforge.add(project(CURSEFORGE, "x", 1));

        assertTrue(!pager.cached(0));
        assertTrue(pager.page(0).failures().isEmpty());
        assertTrue(pager.cached(0));
    }

    @Test
    void keysOutOfOrderStillGiveEveryPage() {
        var random = new Random(7);
        for (var i = 0; i < 400; i++) {
            modrinth.add(project(MODRINTH, "m" + i, random.nextInt(1000)));
            curseforge.add(project(CURSEFORGE, "c" + i, random.nextInt(1000)));
        }
        var pager = pager(SearchSort.DOWNLOADS, MODRINTH, 20);

        for (var number = 0; number < 40; number++) {
            assertEquals(20, pager.page(number).entries().size(), "page " + number);
        }
    }

    @Test
    void aPageBeyondTheEndGivesTheLast() {
        fill(modrinth, "m", 25, 1);
        var pager = pager(SearchSort.RELEVANCE, MODRINTH, 20);

        var page = pager.page(9);

        assertEquals(1, page.number());
        assertEquals(2, page.pages());
        assertEquals(5, page.entries().size());
    }

    @Test
    void aShortBlockDoesNotHideThePagesAfterIt() {
        fill(modrinth, "m", 120, 1);
        modrinth.gap = 10;
        var pager = pager(SearchSort.RELEVANCE, MODRINTH, 20);

        assertEquals(6, pager.page(0).pages());
        assertEquals("m119", slugs(pager.page(5)).getLast());
    }

    @Test
    void aSiteThatCountedMoreThanItHasEndsWhereItRunsOut() {
        fill(modrinth, "m", 80, 1);
        modrinth.claimed = 200;
        var pager = pager(SearchSort.RELEVANCE, MODRINTH, 20);

        var page = pager.page(9);

        assertEquals(3, page.number());
        assertEquals(4, page.pages());
        assertEquals("m79", slugs(page).getLast());
    }

    @Test
    void noResultsGiveOneEmptyPage() {
        var page = pager(SearchSort.RELEVANCE, MODRINTH, 20).page(0);

        assertEquals(1, page.pages());
        assertEquals(List.of(), page.entries());
    }

    @Test
    void theWindowHoldsFivePagesAroundTheCurrentOne() {
        var first = IntStream.range(0, 5).boxed().toList();
        assertEquals(first, SearchPager.window(0, 20));
        assertEquals(first, SearchPager.window(1, 20));
        assertEquals(IntStream.range(5, 10).boxed().toList(), SearchPager.window(7, 20));
        assertEquals(IntStream.range(15, 20).boxed().toList(), SearchPager.window(19, 20));
        assertEquals(List.of(0, 1), SearchPager.window(0, 2));
    }

    private static final class Memory implements Catalog {
        private final ModRecord.Source source;
        final List<Project> all = new ArrayList<>();
        ModrinthException failure;
        int calls;
        int gap = -1;
        int claimed = -1;

        Memory(ModRecord.Source source) {
            this.source = source;
        }

        void add(Project... projects) {
            all.addAll(List.of(projects));
        }

        @Override
        public ModRecord.Source source() {
            return source;
        }

        @Override
        public Slice slice(SearchQuery query, int limit) {
            calls++;
            if (failure != null) {
                throw failure;
            }
            var from = Math.min(query.offset(), all.size());
            var found = new ArrayList<>(all.subList(from, Math.min(all.size(), from + limit)));
            if (gap >= from && gap < from + found.size()) {
                found.remove(gap - from);
            }
            return new Slice(List.copyOf(found), claimed < 0 ? all.size() : claimed);
        }

        @Override
        public List<Project> matching(SearchQuery query, List<Project> others) {
            return all.stream()
                    .filter(project -> others.stream().anyMatch(other -> other.slug().equals(project.slug())))
                    .toList();
        }

        @Override
        public List<SearchTag> tags(ContentKind kind) {
            return List.of();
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
        public Map<String, About> about(List<String> ids) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<Project> bySlug(List<String> slugs, ContentKind kind) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<ProjectVersion> versions(String projectId, ContentKind kind, Optional<Loader> loader,
                String minecraft) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<ProjectVersion> allVersions(String projectId, ContentKind kind, Optional<Loader> loader,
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
