package com.birblabs.crows.modpack;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.Supplier;
import java.util.stream.Stream;

/** Both sites searched as one, each mod listed once. */
public final class Discovery {
    public record Listing(Project shown, Optional<ProjectRef> other) {}

    /** The categories offered; incomplete when a site did not answer. */
    public record Tags(List<SearchTag> offered, boolean complete) {}

    private final Catalog modrinth;
    private final Catalog curseforge;
    private final Supplier<ModRecord.Source> preferred;

    public Discovery(Catalog modrinth, Catalog curseforge, Supplier<ModRecord.Source> preferred) {
        this.modrinth = modrinth;
        this.curseforge = curseforge;
        this.preferred = preferred;
    }

    /** A search of both sites, read a page at a time. */
    public SearchPager pager(SearchQuery query, int size) {
        return new SearchPager(modrinth, curseforge, preferred.get(), query, size);
    }

    /** The categories of each site, by name; what one site calls a category says nothing of the other. */
    public Tags tags(ContentKind kind) {
        var offered = new ArrayList<SearchTag>();
        var complete = true;
        for (var catalog : List.of(modrinth, curseforge)) {
            try {
                var byName = new TreeMap<String, SearchTag>(String.CASE_INSENSITIVE_ORDER);
                catalog.tags(kind).forEach(tag -> byName.putIfAbsent(tag.name(), tag));
                offered.addAll(byName.values());
            } catch (ModrinthException e) {
                // The other site's categories are still worth offering.
                complete = false;
            }
        }
        return new Tags(List.copyOf(offered), complete);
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
}
