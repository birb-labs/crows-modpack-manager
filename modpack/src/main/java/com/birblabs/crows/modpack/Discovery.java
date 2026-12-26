package com.birblabs.crows.modpack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/** Both sites searched as one, each mod listed once. */
public final class Discovery {
    public record Listing(Project shown, Optional<ProjectRef> other) {
        private Stream<ProjectRef> refs() {
            return Stream.concat(Stream.of(shown.ref()), other.stream());
        }
    }

    public record Results(List<Listing> entries, int modrinthOffset, int curseforgeOffset,
            boolean modrinthMore, boolean curseforgeMore, Map<String, String> failures) {
        public boolean further() {
            return modrinthMore || curseforgeMore;
        }
    }

    private static final int PAGE = 20;

    private record Page(List<Project> projects, Optional<ModrinthException> failure, boolean asked) {
        boolean answered() {
            return asked && failure.isEmpty();
        }
    }

    private record Ranked(Listing listing, int rank, int side) {}

    private final Catalog modrinth;
    private final Catalog curseforge;
    private final Supplier<ModRecord.Source> preferred;

    public Discovery(Catalog modrinth, Catalog curseforge, Supplier<ModRecord.Source> preferred) {
        this.modrinth = modrinth;
        this.curseforge = curseforge;
        this.preferred = preferred;
    }

    public Results search(SearchQuery query) {
        var nothing = new Results(List.of(), query.offset(), query.offset(), true, true, Map.of());
        var outcome = page(query, nothing);
        if (outcome.results().failures().size() == 2) {
            throw outcome.failure();
        }
        return outcome.results();
    }

    public Results more(SearchQuery query, Results shown) {
        return page(query, shown).results();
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

    private Outcome page(SearchQuery query, Results shown) {
        Page fromModrinth;
        Page fromCurseForge;
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = CompletableFuture.supplyAsync(
                    () -> ask(modrinth, query, shown.modrinthOffset(), shown.modrinthMore()), executor);
            var second = CompletableFuture.supplyAsync(
                    () -> ask(curseforge, query, shown.curseforgeOffset(), shown.curseforgeMore()), executor);
            fromModrinth = first.join();
            fromCurseForge = second.join();
        }
        var modrinthFirst = preferred.get() == ModRecord.Source.MODRINTH;
        var fresh = merge(modrinthFirst ? fromModrinth.projects() : fromCurseForge.projects(),
                modrinthFirst ? fromCurseForge.projects() : fromModrinth.projects());
        if (fromModrinth.answered()) {
            fresh = paired(fresh, shown.entries(), query.kind(), modrinthFirst);
        }
        var failures = new LinkedHashMap<String, String>();
        note(failures, "modrinth", fromModrinth, shown);
        note(failures, "curseforge", fromCurseForge, shown);
        var results = new Results(append(shown.entries(), fresh),
                offset(shown.modrinthOffset(), fromModrinth), offset(shown.curseforgeOffset(), fromCurseForge),
                further(shown.modrinthMore(), shown.entries(), fromModrinth),
                further(shown.curseforgeMore(), shown.entries(), fromCurseForge),
                Collections.unmodifiableMap(failures));
        var failure = (modrinthFirst ? fromModrinth : fromCurseForge).failure()
                .filter(found -> !found.code().equals("curseforge_off"))
                .or(fromModrinth::failure)
                .or(fromCurseForge::failure)
                .orElse(null);
        return new Outcome(results, failure);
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
    private List<Listing> paired(List<Listing> fresh, List<Listing> shown, ContentKind kind, boolean modrinthFirst) {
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
                project.gallery(), project.links(), project.updated(), project.side(), project.created());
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
