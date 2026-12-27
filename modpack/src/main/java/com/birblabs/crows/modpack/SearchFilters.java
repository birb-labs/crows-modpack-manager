package com.birblabs.crows.modpack;

import java.util.Collections;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

/** Any of the versions and loaders will do, but a project needs all the tags. */
public record SearchFilters(List<String> minecraft, Set<Loader> loaders, Set<SearchTag> tags, Environment environment,
        SearchSort sort, Set<ModRecord.Source> sites) {
    public SearchFilters(List<String> minecraft, Set<Loader> loaders, Set<SearchTag> tags, Environment environment,
            SearchSort sort) {
        this(minecraft, loaders, tags, environment, sort,
                Set.of(ModRecord.Source.MODRINTH, ModRecord.Source.CURSEFORGE));
    }

    public SearchFilters {
        minecraft = List.copyOf(minecraft);
        var chosen = EnumSet.noneOf(Loader.class);
        chosen.addAll(loaders);
        loaders = Collections.unmodifiableSet(chosen);
        var sorted = new LinkedHashSet<SearchTag>();
        tags.stream().sorted(Comparator.comparing(SearchTag::name).thenComparing(tag -> tag.modrinth() == null))
                .forEach(sorted::add);
        tags = Collections.unmodifiableSet(sorted);
        var where = EnumSet.noneOf(ModRecord.Source.class);
        where.addAll(sites);
        sites = Collections.unmodifiableSet(where);
    }

    /** What runs on an instance; Quilt also runs what is made for Fabric. */
    public static SearchFilters of(String minecraft, Optional<Loader> loader) {
        var loaders = loader.map(chosen -> chosen == Loader.QUILT
                ? Set.of(Loader.QUILT, Loader.FABRIC)
                : Set.of(chosen)).orElse(Set.of());
        return new SearchFilters(List.of(minecraft), loaders, Set.of(), Environment.ANY, SearchSort.RELEVANCE);
    }

    /** The loaders to take a version from, best first: the instance's own, unless these filters leave it out. */
    public List<Loader> preference(Loader own) {
        var chosen = loaders.isEmpty() ? EnumSet.allOf(Loader.class) : loaders;
        var preferred = chosen.contains(own)
                ? Stream.concat(Stream.of(own), chosen.stream())
                : Stream.concat(chosen.stream(), Stream.of(own));
        return preferred.distinct().toList();
    }

    public SearchFilters withMinecraft(List<String> versions) {
        return new SearchFilters(versions, loaders, tags, environment, sort, sites);
    }

    public SearchFilters withLoaders(Set<Loader> chosen) {
        return new SearchFilters(minecraft, chosen, tags, environment, sort, sites);
    }

    public SearchFilters withTags(Set<SearchTag> chosen) {
        return new SearchFilters(minecraft, loaders, chosen, environment, sort, sites);
    }

    public SearchFilters withEnvironment(Environment chosen) {
        return new SearchFilters(minecraft, loaders, tags, chosen, sort, sites);
    }

    public SearchFilters withSort(SearchSort chosen) {
        return new SearchFilters(minecraft, loaders, tags, environment, chosen, sites);
    }

    public SearchFilters withSites(Set<ModRecord.Source> chosen) {
        return new SearchFilters(minecraft, loaders, tags, environment, sort, chosen);
    }
}
