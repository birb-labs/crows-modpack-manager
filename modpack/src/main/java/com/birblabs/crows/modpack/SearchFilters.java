package com.birblabs.crows.modpack;

import java.util.Collections;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Any of the versions and loaders will do, but a project needs all the tags. */
public record SearchFilters(List<String> minecraft, Set<Loader> loaders, Set<SearchTag> tags, Environment environment,
        SearchSort sort) {
    public SearchFilters {
        minecraft = List.copyOf(minecraft);
        var chosen = EnumSet.noneOf(Loader.class);
        chosen.addAll(loaders);
        loaders = Collections.unmodifiableSet(chosen);
        var sorted = new LinkedHashSet<SearchTag>();
        tags.stream().sorted(Comparator.comparing(SearchTag::name)).forEach(sorted::add);
        tags = Collections.unmodifiableSet(sorted);
    }

    /** What runs on an instance; Quilt also runs what is made for Fabric. */
    public static SearchFilters of(String minecraft, Optional<Loader> loader) {
        var loaders = loader.map(chosen -> chosen == Loader.QUILT
                ? Set.of(Loader.QUILT, Loader.FABRIC)
                : Set.of(chosen)).orElse(Set.of());
        return new SearchFilters(List.of(minecraft), loaders, Set.of(), Environment.ANY, SearchSort.RELEVANCE);
    }

    public SearchFilters withMinecraft(List<String> versions) {
        return new SearchFilters(versions, loaders, tags, environment, sort);
    }

    public SearchFilters withLoaders(Set<Loader> chosen) {
        return new SearchFilters(minecraft, chosen, tags, environment, sort);
    }

    public SearchFilters withTags(Set<SearchTag> chosen) {
        return new SearchFilters(minecraft, loaders, chosen, environment, sort);
    }

    public SearchFilters withEnvironment(Environment chosen) {
        return new SearchFilters(minecraft, loaders, tags, chosen, sort);
    }

    public SearchFilters withSort(SearchSort chosen) {
        return new SearchFilters(minecraft, loaders, tags, environment, chosen);
    }
}
