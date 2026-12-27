package com.birblabs.crows.modpack;

import java.nio.file.Path;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** One site mods come from. */
public interface Catalog {
    ModRecord.Source source();

    /** One page of 20 results, starting at the offset of the query. */
    List<Project> search(SearchQuery query);

    /** The categories a search of this kind can ask for. */
    List<SearchTag> tags(ContentKind kind);

    /** With its full description and pictures. */
    Project project(String id);

    List<Project> projects(List<String> ids);

    record About(String title, String iconUrl, List<String> creators, boolean library, List<String> categories,
            Map<String, String> photos) {
        public About(String title, String iconUrl, List<String> creators, boolean library, List<String> categories) {
            this(title, iconUrl, creators, library, categories, Map.of());
        }
    }

    Map<String, About> about(List<String> ids);

    List<Project> bySlug(List<String> slugs, ContentKind kind);

    List<ProjectVersion> versions(String projectId, ContentKind kind, Optional<Loader> loader, String minecraft);

    /** Every version of the project; where a site cannot list them all, at least those that fit the instance. */
    List<ProjectVersion> allVersions(String projectId, ContentKind kind, Optional<Loader> loader, String minecraft);

    default Map<String, ProjectVersion> latestCompatible(List<String> projectIds, ContentKind kind,
            Optional<Loader> loader, String minecraft) {
        var latest = new LinkedHashMap<String, ProjectVersion>();
        projectIds.forEach(id -> versions(id, kind, loader, minecraft).stream()
                .max(Comparator.comparing(ProjectVersion::publishedAt))
                .ifPresent(version -> latest.put(id, version)));
        return latest;
    }

    /** The project may be null where the site finds a version by its own id. */
    ProjectVersion version(String projectId, String versionId);

    List<ProjectVersion> versionsById(List<String> versionIds);

    String changelog(String projectId, String versionId);

    /** The versions of the files the site knows by their content. */
    Map<Path, ProjectVersion> recognise(List<Path> files);

    /** For installed files recorded on this site, the newer version each could move to. */
    Map<Path, ProjectVersion> newer(List<Installed> installed, ContentKind kind, Optional<Loader> loader,
            String minecraft);
}
