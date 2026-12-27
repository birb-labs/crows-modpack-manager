package com.birblabs.crows.modpack;

import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/** Both sites searched as one, each mod listed once. */
public final class Discovery {
    public record Listing(Project shown, Optional<ProjectRef> other) {
        private Stream<ProjectRef> refs() {
            return Stream.concat(Stream.of(shown.ref()), other.stream());
        }
    }

    /**
     * In an order other than relevance, what could still be passed by a result yet to come is held back.
     * A floor is the key of the last project a site gave, and seen is every project met.
     */
    public record Results(List<Listing> entries, int modrinthOffset, int curseforgeOffset,
            boolean modrinthMore, boolean curseforgeMore, Map<String, String> failures,
            List<Listing> held, Map<ProjectRef, Project> seen, long modrinthFloor, long curseforgeFloor) {
        public boolean further() {
            return modrinthMore || curseforgeMore;
        }
    }

    /** The categories offered; incomplete when a site did not answer. */
    public record Tags(List<SearchTag> offered, boolean complete) {}

    private static final int PAGE = 20;
    private static final int ROUNDS = 3;
    private static final int MOST_ROUNDS = 10;
    // The server relays a limited number of requests to CurseForge, and each address is one.
    private static final int MOST_LOOKUPS = 40;
    private static final long NONE = Long.MIN_VALUE;

    private record Page(List<Project> projects, Optional<ModrinthException> failure, boolean asked) {
        boolean answered() {
            return asked && failure.isEmpty();
        }
    }

    private record Ranked(Listing listing, int rank, int side) {}

    // What one search may still ask by address, and why it stopped asking.
    private static final class Lookups {
        private int left = MOST_LOOKUPS;
        private volatile String failure;
    }

    private final Catalog modrinth;
    private final Catalog curseforge;
    private final Supplier<ModRecord.Source> preferred;

    public Discovery(Catalog modrinth, Catalog curseforge, Supplier<ModRecord.Source> preferred) {
        this.modrinth = modrinth;
        this.curseforge = curseforge;
        this.preferred = preferred;
    }

    public Results search(SearchQuery query) {
        var modrinthAsked = has(query, SearchTag::modrinth);
        var curseforgeAsked = has(query, SearchTag::curseforge);
        var nothing = new Results(List.of(), query.offset(), query.offset(), modrinthAsked, curseforgeAsked, Map.of(),
                List.of(), Map.of(), Long.MAX_VALUE, Long.MAX_VALUE);
        var outcome = page(query, nothing);
        var asked = (modrinthAsked ? 1 : 0) + (curseforgeAsked ? 1 : 0);
        if (asked > 0 && outcome.results().failures().size() == asked) {
            throw outcome.failure();
        }
        return outcome.results();
    }

    public Results more(SearchQuery query, Results shown) {
        return page(query, shown).results();
    }

    // A site that does not have one of the tags cannot say which of its projects have them all.
    private static boolean has(SearchQuery query, Function<SearchTag, Object> id) {
        return query.filters().tags().stream().allMatch(tag -> id.apply(tag) != null);
    }

    /** The categories of both sites under one set of names. */
    public Tags tags(ContentKind kind) {
        var byName = new TreeMap<String, SearchTag>(String.CASE_INSENSITIVE_ORDER);
        var complete = true;
        for (var catalog : List.of(modrinth, curseforge)) {
            try {
                catalog.tags(kind).forEach(tag -> byName.merge(tag.name(), tag, (first, second) -> new SearchTag(
                        first.name(),
                        first.modrinth() != null ? first.modrinth() : second.modrinth(),
                        first.curseforge() != null ? first.curseforge() : second.curseforge())));
            } catch (ModrinthException e) {
                // The other site's tags are still worth offering.
                complete = false;
            }
        }
        return new Tags(List.copyOf(byName.values()), complete);
    }

    /** The same mod on the other site, looked up by its address there. */
    public Optional<ProjectRef> twin(Project project, ContentKind kind) {
        if (project.slug().isBlank()) {
            return Optional.empty();
        }
        var other = project.source() == ModRecord.Source.MODRINTH ? curseforge : modrinth;
        return other.bySlug(List.of(project.slug()), kind).stream()
                .filter(found -> same(project, found))
                .map(Project::ref)
                .findFirst();
    }

    static boolean same(Project a, Project b) {
        return Stream.of(matches(a.title(), b.title()), matches(a.slug(), b.slug()), matches(a.author(), b.author()))
                .filter(Boolean::booleanValue)
                .count() >= 2;
    }

    private static boolean matches(String a, String b) {
        var plain = Planner.plain(a);
        return !plain.isEmpty() && plain.equals(Planner.plain(b));
    }

    private record Outcome(Results results, ModrinthException failure) {}

    // More is asked until something can be added, since filters and the order may hold a whole page back.
    private Outcome page(SearchQuery query, Results shown) {
        var ordered = query.filters().sort() != SearchSort.RELEVANCE;
        var before = shown.entries().size();
        var outcome = new Outcome(release(query, shown), null);
        var lookups = new Lookups();
        for (var round = 0; round < MOST_ROUNDS && outcome.failure() == null; round++) {
            var state = outcome.results();
            var added = state.entries().size() - before;
            if (!state.further() || added >= (ordered ? PAGE / 2 : 1) || added > 0 && round >= ROUNDS) {
                break;
            }
            var both = !ordered || state.seen().isEmpty() || query.filters().environment() != Environment.ANY;
            var blocked = state.modrinthMore()
                    && (!state.curseforgeMore() || state.modrinthFloor() >= state.curseforgeFloor());
            outcome = fetch(query, state, both || blocked, both || !blocked, lookups);
        }
        var state = outcome.results();
        if (state.entries().size() > before) {
            return outcome;
        }
        if (!state.held().isEmpty()) {
            return new Outcome(release(query, state, NONE), outcome.failure());
        }
        // Page after page brought nothing to show, so no more is offered.
        return outcome.failure() == null && state.further() ? new Outcome(ended(state), null) : outcome;
    }

    private static Results ended(Results results) {
        return new Results(results.entries(), results.modrinthOffset(), results.curseforgeOffset(), false, false,
                results.failures(), results.held(), results.seen(), results.modrinthFloor(), results.curseforgeFloor());
    }

    private Outcome fetch(SearchQuery query, Results shown, boolean askModrinth, boolean askCurseForge,
            Lookups lookups) {
        Page fromModrinth;
        Page fromCurseForge;
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = CompletableFuture.supplyAsync(() -> ask(modrinth, query, shown.modrinthOffset(),
                    askModrinth && shown.modrinthMore()), executor);
            var second = CompletableFuture.supplyAsync(() -> ask(curseforge, query, shown.curseforgeOffset(),
                    askCurseForge && shown.curseforgeMore()), executor);
            fromModrinth = first.join();
            fromCurseForge = second.join();
        }
        var seen = new HashMap<>(shown.seen());
        Stream.concat(fromModrinth.projects().stream(), fromCurseForge.projects().stream())
                .forEach(project -> seen.put(project.ref(), project));
        var known = Stream.concat(shown.entries().stream(), shown.held().stream()).toList();
        var modrinthFirst = preferred.get() == ModRecord.Source.MODRINTH;
        var fresh = merge(modrinthFirst ? fromModrinth.projects() : fromCurseForge.projects(),
                modrinthFirst ? fromCurseForge.projects() : fromModrinth.projects());
        // Asked even when its own pages are over, to pair what only CurseForge still brings.
        if (fromModrinth.failure().isEmpty() && !shown.failures().containsKey("modrinth")) {
            fresh = paired(fresh, known, query.kind(), modrinthFirst, seen);
        }
        if (query.filters().sort() == SearchSort.DOWNLOADS && fromCurseForge.failure().isEmpty()
                && !shown.failures().containsKey("curseforge") && has(query, SearchTag::curseforge)) {
            fresh = weighed(fresh, known, query.kind(), modrinthFirst, seen, lookups);
        }
        fresh = running(fresh, seen, query.filters().environment());
        var all = append(known, fresh);
        var failures = new LinkedHashMap<String, String>();
        note(failures, "modrinth", fromModrinth, shown);
        note(failures, "curseforge", fromCurseForge, shown);
        if (lookups.failure != null) {
            failures.putIfAbsent("curseforge", lookups.failure);
        }
        var relevance = query.filters().sort() == SearchSort.RELEVANCE;
        var listed = relevance ? all.size() : shown.entries().size();
        var results = new Results(List.copyOf(all.subList(0, listed)),
                offset(shown.modrinthOffset(), fromModrinth), offset(shown.curseforgeOffset(), fromCurseForge),
                further(shown.modrinthMore(), known, fromModrinth),
                further(shown.curseforgeMore(), known, fromCurseForge),
                Collections.unmodifiableMap(failures), List.copyOf(all.subList(listed, all.size())),
                Collections.unmodifiableMap(seen),
                floor(shown.modrinthFloor(), fromModrinth, query), floor(shown.curseforgeFloor(), fromCurseForge, query));
        var failure = (modrinthFirst ? fromModrinth : fromCurseForge).failure()
                .filter(found -> !found.code().equals("curseforge_off"))
                .or(fromModrinth::failure)
                .or(fromCurseForge::failure)
                .orElse(null);
        return new Outcome(relevance ? results : release(query, results), failure);
    }

    private static Results release(SearchQuery query, Results results) {
        var modrinth = results.modrinthMore() ? results.modrinthFloor() : NONE;
        // With an environment asked, CurseForge only adds what Modrinth confirms, so it holds nothing back.
        var waits = results.curseforgeMore() && query.filters().environment() == Environment.ANY;
        var curseforge = waits ? results.curseforgeFloor() : NONE;
        if (query.filters().sort() != SearchSort.DOWNLOADS || !results.modrinthMore() || !waits) {
            return release(query, results, Math.max(modrinth, curseforge));
        }
        // A mod not met yet may have as much as each site still holds, added up.
        return release(query, results,
                modrinth > Long.MAX_VALUE - curseforge ? Long.MAX_VALUE : modrinth + curseforge);
    }

    private static Results release(SearchQuery query, Results results, long threshold) {
        var sort = query.filters().sort();
        var ready = results.held().stream()
                .filter(listing -> key(listing, results.seen(), sort) >= threshold)
                .sorted(Comparator.comparingLong((Listing listing) -> key(listing, results.seen(), sort)).reversed())
                .toList();
        if (ready.isEmpty()) {
            return results;
        }
        var held = results.held().stream().filter(listing -> !ready.contains(listing)).toList();
        return new Results(Stream.concat(results.entries().stream(), ready.stream()).toList(),
                results.modrinthOffset(), results.curseforgeOffset(), results.modrinthMore(), results.curseforgeMore(),
                results.failures(), held, results.seen(), results.modrinthFloor(), results.curseforgeFloor());
    }

    private static long floor(long before, Page page, SearchQuery query) {
        if (page.projects().isEmpty()) {
            return before;
        }
        var last = page.projects().getLast();
        return key(new Listing(last, Optional.empty()), Map.of(last.ref(), last), query.filters().sort());
    }

    // The figure an order goes by, higher first; what a listing lacks puts it at the end.
    private static long key(Listing listing, Map<ProjectRef, Project> seen, SearchSort sort) {
        var projects = listing.refs().map(seen::get).filter(Objects::nonNull).toList();
        var modrinth = projects.stream().filter(project -> project.source() == ModRecord.Source.MODRINTH).findFirst();
        var curseforge = projects.stream().filter(project -> project.source() == ModRecord.Source.CURSEFORGE).findFirst();
        return switch (sort) {
            case RELEVANCE -> 0;
            case MODRINTH_DOWNLOADS -> modrinth.map(Project::downloads).orElse(NONE);
            case CURSEFORGE_DOWNLOADS -> curseforge.map(Project::downloads).orElse(NONE);
            case DOWNLOADS -> projects.isEmpty() ? NONE : projects.stream().mapToLong(Project::downloads).sum();
            case FOLLOWS -> modrinth.map(Project::followers).orElse(NONE);
            case UPDATED -> projects.stream().mapToLong(project -> time(project.updated())).max().orElse(NONE);
            case CREATED -> projects.stream().mapToLong(project -> time(project.created())).max().orElse(NONE);
        };
    }

    private static long time(String written) {
        try {
            return OffsetDateTime.parse(written).toInstant().toEpochMilli();
        } catch (DateTimeParseException e) {
            return NONE;
        }
    }

    // CurseForge does not say where a mod runs, so only what Modrinth vouches for stays.
    private static List<Listing> running(List<Listing> fresh, Map<ProjectRef, Project> seen, Environment wanted) {
        if (wanted == Environment.ANY) {
            return fresh;
        }
        var side = wanted.name().toLowerCase(Locale.ROOT);
        return fresh.stream()
                .filter(listing -> listing.refs()
                        .filter(ref -> ref.source() == ModRecord.Source.MODRINTH)
                        .map(seen::get)
                        .anyMatch(project -> project != null && project.side().equals(side)))
                .toList();
    }

    private static Page ask(Catalog catalog, SearchQuery query, int offset, boolean wanted) {
        if (!wanted) {
            return new Page(List.of(), Optional.empty(), false);
        }
        try {
            var from = new SearchQuery(query.text(), query.kind(), query.filters(), offset);
            return new Page(catalog.search(from), Optional.empty(), true);
        } catch (ModrinthException e) {
            return new Page(List.of(), Optional.of(e), true);
        }
    }

    private static int offset(int before, Page page) {
        return page.answered() ? before + PAGE : before;
    }

    // A page that failed later on can be asked for again; a site that never answered is left out.
    private static boolean further(boolean before, List<Listing> shown, Page page) {
        if (!page.asked()) {
            return before;
        }
        return page.failure().isEmpty() ? page.projects().size() >= PAGE : !shown.isEmpty();
    }

    private static void note(Map<String, String> failures, String site, Page page, Results shown) {
        var code = page.asked() ? page.failure().map(ModrinthException::code).orElse(null) : shown.failures().get(site);
        if (code != null) {
            failures.put(site, code);
        }
    }

    // Each mod keeps the best position either site gave it.
    private static List<Listing> merge(List<Project> first, List<Project> second) {
        var ranked = new ArrayList<Ranked>();
        var used = new HashSet<Integer>();
        for (var i = 0; i < first.size(); i++) {
            var project = first.get(i);
            var twin = IntStream.range(0, second.size())
                    .filter(j -> !used.contains(j) && same(project, second.get(j)))
                    .findFirst();
            if (twin.isPresent()) {
                var j = twin.getAsInt();
                used.add(j);
                ranked.add(new Ranked(new Listing(project, Optional.of(second.get(j).ref())), Math.min(i, j),
                        i <= j ? 0 : 1));
            } else {
                ranked.add(new Ranked(new Listing(project, Optional.empty()), i, 0));
            }
        }
        for (var j = 0; j < second.size(); j++) {
            if (!used.contains(j)) {
                ranked.add(new Ranked(new Listing(second.get(j), Optional.empty()), j, 1));
            }
        }
        return ranked.stream()
                .sorted(Comparator.comparingInt(Ranked::rank).thenComparingInt(Ranked::side))
                .map(Ranked::listing)
                .toList();
    }

    // Modrinth takes many addresses in one request, so it is asked about what only CurseForge brought.
    private List<Listing> paired(List<Listing> fresh, List<Listing> shown, ContentKind kind, boolean modrinthFirst,
            Map<ProjectRef, Project> seen) {
        var alone = fresh.stream()
                .filter(listing -> listing.shown().source() == ModRecord.Source.CURSEFORGE && listing.other().isEmpty()
                        && !listing.shown().slug().isBlank())
                .toList();
        if (alone.isEmpty()) {
            return fresh;
        }
        List<Project> found;
        try {
            found = modrinth.bySlug(alone.stream().map(listing -> listing.shown().slug()).toList(), kind);
        } catch (ModrinthException e) {
            return fresh;
        }
        var taken = new HashSet<>(Stream.concat(shown.stream(), fresh.stream()).flatMap(Listing::refs).toList());
        return fresh.stream()
                .map(listing -> !alone.contains(listing) ? listing : found.stream()
                        .filter(project -> !taken.contains(project.ref()) && same(listing.shown(), project))
                        .findFirst()
                        .map(project -> {
                            taken.add(project.ref());
                            seen.put(project.ref(), project);
                            return modrinthFirst
                                    ? new Listing(signed(project, listing.shown().author()),
                                            Optional.of(listing.shown().ref()))
                                    : new Listing(listing.shown(), Optional.of(project.ref()));
                        })
                        .orElse(listing))
                .toList();
    }

    // Modrinth leaves the author out of this kind of answer.
    private static Project signed(Project project, String author) {
        return !project.author().isBlank() ? project : new Project(project.source(), project.id(), project.slug(),
                project.title(), Objects.requireNonNullElse(author, ""), project.description(), project.body(),
                project.iconUrl(), project.downloads(), project.followers(), project.license(), project.categories(),
                project.gallery(), project.links(), project.updated(), project.side(), project.created(), project.kind());
    }

    // A sum needs both counts, so CurseForge is asked, one address at a time, about what only Modrinth brought.
    private List<Listing> weighed(List<Listing> fresh, List<Listing> shown, ContentKind kind, boolean modrinthFirst,
            Map<ProjectRef, Project> seen, Lookups lookups) {
        var listed = shown.stream().flatMap(Listing::refs).collect(Collectors.toSet());
        var asked = new LinkedHashMap<Listing, CompletableFuture<List<Project>>>();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (var listing : fresh) {
                var project = listing.shown();
                if (project.source() == ModRecord.Source.MODRINTH && listing.other().isEmpty()
                        && !project.slug().isBlank() && !listed.contains(project.ref())
                        && lookups.failure == null && lookups.left > 0) {
                    lookups.left--;
                    asked.put(listing, CompletableFuture.supplyAsync(
                            () -> found(curseforge, project.slug(), kind, lookups), executor));
                }
            }
        }
        var taken = new HashSet<>(Stream.concat(shown.stream(), fresh.stream()).flatMap(Listing::refs).toList());
        return fresh.stream()
                .map(listing -> !asked.containsKey(listing) ? listing : asked.get(listing).join().stream()
                        .filter(project -> !taken.contains(project.ref()) && same(listing.shown(), project))
                        .findFirst()
                        .map(project -> {
                            taken.add(project.ref());
                            seen.put(project.ref(), project);
                            return modrinthFirst
                                    ? new Listing(listing.shown(), Optional.of(project.ref()))
                                    : new Listing(project, Optional.of(listing.shown().ref()));
                        })
                        .orElse(listing))
                .toList();
    }

    private static List<Project> found(Catalog catalog, String slug, ContentKind kind, Lookups lookups) {
        try {
            return catalog.bySlug(List.of(slug), kind);
        } catch (ModrinthException e) {
            lookups.failure = e.code();
            return List.of();
        }
    }

    // What is already listed stays where it is; a twin that arrives later only adds its badge.
    private static List<Listing> append(List<Listing> shown, List<Listing> fresh) {
        var entries = new ArrayList<>(shown);
        for (var listing : fresh) {
            var ref = listing.shown().ref();
            if (entries.stream().anyMatch(entry -> entry.refs().anyMatch(ref::equals))) {
                continue;
            }
            var match = IntStream.range(0, entries.size())
                    .filter(i -> {
                        var entry = entries.get(i);
                        return entry.other().isEmpty()
                                && (listing.other().filter(entry.shown().ref()::equals).isPresent()
                                        || entry.shown().source() != ref.source()
                                                && same(entry.shown(), listing.shown()));
                    })
                    .findFirst();
            if (match.isPresent()) {
                var entry = entries.get(match.getAsInt());
                entries.set(match.getAsInt(), new Listing(entry.shown(), Optional.of(ref)));
            } else {
                entries.add(listing);
            }
        }
        return List.copyOf(entries);
    }
}
