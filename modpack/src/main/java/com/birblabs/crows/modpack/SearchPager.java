package com.birblabs.crows.modpack;

import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * Both sites read as one list, a page at a time, without reading what comes before it. A mod on both is listed
 * where the first of the two has it, so a page may come with a few entries less.
 */
public final class SearchPager {
    public record Page(List<Discovery.Listing> entries, Map<ProjectRef, Project> seen, int number, int pages,
            Map<String, String> failures) {}

    private static final int BLOCK = 50;
    private static final int WINDOW = 5;

    private enum Merge {
        ALTERNATE, ONE_AFTER_THE_OTHER, BY_KEY
    }

    private static final class Lost extends RuntimeException {
        private final transient Site site;
        private final transient ModrinthException reason;

        Lost(Site site, ModrinthException reason) {
            super(null, null, false, false);
            this.site = site;
            this.reason = reason;
        }
    }

    private final class Site {
        private final Catalog catalog;
        private final boolean asked;
        private final Map<Integer, List<Project>> blocks = new HashMap<>();
        private int counted = -1;

        Site(Catalog catalog, boolean asked) {
            this.catalog = catalog;
            this.asked = asked;
        }

        String name() {
            return catalog.source().name().toLowerCase(Locale.ROOT);
        }

        List<Project> block(int number) {
            var known = blocks.get(number);
            if (known != null) {
                return known;
            }
            Catalog.Slice slice;
            try {
                slice = catalog.slice(
                        new SearchQuery(query.text(), query.kind(), query.filters(), number * BLOCK), BLOCK);
            } catch (ModrinthException e) {
                throw new Lost(this, e);
            }
            counted = slice.total();
            blocks.put(number, slice.projects());
            return slice.projects();
        }

        // Only an empty block proves the list is over: a short one may just have a gap.
        int total() {
            var empty = blocks.entrySet().stream()
                    .filter(block -> block.getValue().isEmpty())
                    .mapToInt(Map.Entry::getKey)
                    .min();
            if (empty.isEmpty()) {
                return counted;
            }
            var before = blocks.get(empty.getAsInt() - 1);
            var end = before == null
                    ? empty.getAsInt() * BLOCK
                    : (empty.getAsInt() - 1) * BLOCK + before.size();
            return Math.min(counted, end);
        }

        Project get(int position) {
            var block = block(position / BLOCK);
            return position % BLOCK < block.size() ? block.get(position % BLOCK) : null;
        }

        Stream<Project> read() {
            return blocks.values().stream().flatMap(List::stream);
        }
    }

    private final SearchQuery query;
    private final int size;
    private final Merge merge;
    private final Site first;
    private final Site second;
    private final Map<Integer, Page> pages = new ConcurrentHashMap<>();
    private final Map<ProjectRef, Project> twins = new HashMap<>();

    public SearchPager(Catalog modrinth, Catalog curseforge, ModRecord.Source preferred, SearchQuery query, int size) {
        this.query = query;
        this.size = size;
        var filters = query.filters();
        var sort = filters.sort();
        this.merge = switch (sort) {
            case RELEVANCE -> Merge.ALTERNATE;
            case MODRINTH_DOWNLOADS, CURSEFORGE_DOWNLOADS, FOLLOWS -> Merge.ONE_AFTER_THE_OTHER;
            case DOWNLOADS, UPDATED, CREATED -> Merge.BY_KEY;
        };
        var modrinthSite = new Site(modrinth, filters.sites().contains(ModRecord.Source.MODRINTH));
        // CurseForge does not say where a mod runs.
        var curseforgeSite = new Site(curseforge, filters.sites().contains(ModRecord.Source.CURSEFORGE)
                && (query.kind() != ContentKind.MOD || filters.environment() == Environment.ANY));
        var curseforgeFirst = switch (sort) {
            case CURSEFORGE_DOWNLOADS -> true;
            case MODRINTH_DOWNLOADS, FOLLOWS -> false;
            default -> preferred == ModRecord.Source.CURSEFORGE;
        };
        this.first = curseforgeFirst ? curseforgeSite : modrinthSite;
        this.second = curseforgeFirst ? modrinthSite : curseforgeSite;
    }

    /** The page numbers to offer around one of them. */
    public static List<Integer> window(int page, int pages) {
        var from = Math.max(0, Math.min(page - WINDOW / 2, pages - WINDOW));
        return IntStream.range(from, Math.min(pages, from + WINDOW)).boxed().toList();
    }

    public boolean cached(int number) {
        return pages.containsKey(number);
    }

    /** A page already read comes at once, also while another is being read. */
    public Page page(int number) {
        var kept = pages.get(number);
        return kept != null ? kept : fetched(number);
    }

    private synchronized Page fetched(int number) {
        var kept = pages.get(number);
        if (kept != null) {
            return kept;
        }
        var out = new HashSet<Site>();
        var failures = new LinkedHashMap<String, String>();
        var reasons = new HashMap<Site, ModrinthException>();
        for (var lost : sizes()) {
            fail(lost, out, failures, reasons);
        }
        while (true) {
            var asked = Stream.of(first, second).filter(site -> site.asked).toList();
            if (!asked.isEmpty() && out.containsAll(asked)) {
                throw worst(reasons);
            }
            try {
                var counts = first.total() + second.total();
                var page = read(number, out, failures);
                if (first.total() + second.total() < counts) {
                    continue;
                }
                if (failures.isEmpty()) {
                    pages.put(page.number(), page);
                }
                return page;
            } catch (Lost lost) {
                fail(lost, out, failures, reasons);
            }
        }
    }

    // The preferred site says best what went wrong, unless all it says is that it is switched off.
    private ModrinthException worst(Map<Site, ModrinthException> reasons) {
        return Stream.of(first, second)
                .map(reasons::get)
                .filter(reason -> reason != null && !reason.code().equals("curseforge_off"))
                .findFirst()
                .orElseGet(() -> reasons.values().iterator().next());
    }

    private static void fail(Lost lost, Set<Site> out, Map<String, String> failures,
            Map<Site, ModrinthException> reasons) {
        out.add(lost.site);
        failures.put(lost.site.name(), lost.reason.code());
        reasons.put(lost.site, lost.reason);
    }

    // Both sites are asked at once how much they have.
    private List<Lost> sizes() {
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var waiting = Stream.of(first, second)
                    .filter(site -> site.asked && site.counted < 0)
                    .map(site -> CompletableFuture.supplyAsync(() -> {
                        try {
                            site.block(0);
                            return null;
                        } catch (Lost lost) {
                            return lost;
                        }
                    }, executor))
                    .toList();
            return waiting.stream().map(CompletableFuture::join).filter(Objects::nonNull).toList();
        }
    }

    private Page read(int number, Set<Site> out, Map<String, String> failures) {
        var a = first.asked && !out.contains(first) ? first.total() : 0;
        var b = second.asked && !out.contains(second) ? second.total() : 0;
        var count = Math.max(1, (a + b + size - 1) / size);
        var shown = Math.max(0, Math.min(number, count - 1));
        var from = shown * size;
        var to = Math.min(a + b, from + size);
        var i = cut(from, a, b);
        var j = from - i;
        var picked = new ArrayList<Project>();
        var fromFirst = new HashSet<ProjectRef>();
        while (i + j < to) {
            if (takesFirst(i, j, a, b)) {
                var project = first.get(i++);
                if (project != null) {
                    picked.add(project);
                    fromFirst.add(project.ref());
                }
            } else {
                var project = second.get(j++);
                if (project != null) {
                    picked.add(project);
                }
            }
        }
        return listed(picked, fromFirst, shown, count, out, failures);
    }

    // How many of the first k entries of the merged list come from the first site.
    private int cut(int k, int a, int b) {
        var low = Math.max(0, k - b);
        var high = Math.min(k, a);
        if (merge == Merge.ONE_AFTER_THE_OTHER) {
            return high;
        }
        if (merge == Merge.ALTERNATE) {
            return Math.min(a, Math.max((k + 1) / 2, k - b));
        }
        while (low < high) {
            var i = (low + high) / 2;
            if (takesFirst(i, k - i - 1, a, b)) {
                low = i + 1;
            } else {
                high = i;
            }
        }
        return low;
    }

    private boolean takesFirst(int i, int j, int a, int b) {
        if (i >= a || j >= b) {
            return i < a;
        }
        return switch (merge) {
            case ONE_AFTER_THE_OTHER -> true;
            case ALTERNATE -> i <= j;
            case BY_KEY -> {
                var mine = first.get(i);
                var theirs = second.get(j);
                yield mine != null && (theirs == null || key(mine) >= key(theirs));
            }
        };
    }

    private long key(Project project) {
        return switch (query.filters().sort()) {
            case UPDATED -> time(project.updated());
            case CREATED -> time(project.created());
            default -> project.downloads();
        };
    }

    private static long time(String written) {
        try {
            return OffsetDateTime.parse(written).toInstant().toEpochMilli();
        } catch (DateTimeParseException e) {
            return Long.MIN_VALUE;
        }
    }

    private Page listed(List<Project> picked, Set<ProjectRef> fromFirst, int number, int count, Set<Site> out,
            Map<String, String> failures) {
        var mine = picked.stream().filter(project -> fromFirst.contains(project.ref())).toList();
        var theirs = picked.stream().filter(project -> !fromFirst.contains(project.ref())).toList();
        if (!out.contains(first) && !out.contains(second) && first.asked && second.asked) {
            pair(theirs, first);
            // CurseForge is asked one address at a time, too dear only for a badge.
            if (second.catalog.source() == ModRecord.Source.MODRINTH) {
                pair(mine, second);
            } else {
                known(mine, second);
            }
        }
        var entries = new ArrayList<Discovery.Listing>();
        var seen = new HashMap<ProjectRef, Project>();
        for (var project : picked) {
            var twin = twins.get(project.ref());
            if (twin != null && !fromFirst.contains(project.ref()) && !out.contains(first)) {
                continue;
            }
            seen.put(project.ref(), project);
            if (twin != null) {
                seen.put(twin.ref(), twin);
            }
            entries.add(new Discovery.Listing(project, Optional.ofNullable(twin).map(Project::ref)));
        }
        return new Page(List.copyOf(entries), Map.copyOf(seen), number, count, Map.copyOf(failures));
    }

    private void known(List<Project> projects, Site other) {
        projects.stream()
                .filter(project -> !twins.containsKey(project.ref()))
                .forEach(project -> other.read()
                        .filter(found -> !twins.containsKey(found.ref()) && Discovery.same(project, found))
                        .findFirst()
                        .ifPresent(found -> paired(project, found)));
    }

    // What has not been read yet of the other site may still list these, so it is asked.
    private void pair(List<Project> projects, Site other) {
        known(projects, other);
        var unknown = projects.stream().filter(project -> !twins.containsKey(project.ref())).toList();
        if (unknown.isEmpty()) {
            return;
        }
        try {
            var found = other.catalog.matching(query, unknown);
            unknown.forEach(project -> found.stream()
                    .filter(match -> !twins.containsKey(match.ref()) && Discovery.same(project, match))
                    .findFirst()
                    .ifPresent(match -> paired(project, match)));
        } catch (ModrinthException e) {
            // Listed twice at worst.
        }
    }

    private void paired(Project one, Project other) {
        twins.put(one.ref(), other);
        twins.put(other.ref(), one);
    }
}
