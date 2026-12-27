package com.birblabs.crows.modpack;

import java.util.List;
import java.util.Map;

public record Project(ModRecord.Source source, String id, String slug, String title, String author, String description, String body,
        String iconUrl, long downloads, long followers, String license, List<String> categories, List<String> gallery,
        Map<String, String> links, String updated, String side, String created, ContentKind kind) {
    /** For where when it was made does not matter. */
    public Project(ModRecord.Source source, String id, String slug, String title, String author, String description,
            String body, String iconUrl, long downloads, long followers, String license, List<String> categories,
            List<String> gallery, Map<String, String> links, String updated, String side) {
        this(source, id, slug, title, author, description, body, iconUrl, downloads, followers, license, categories,
                gallery, links, updated, side, "");
    }

    public Project(ModRecord.Source source, String id, String slug, String title, String author, String description,
            String body, String iconUrl, long downloads, long followers, String license, List<String> categories,
            List<String> gallery, Map<String, String> links, String updated, String side, String created) {
        this(source, id, slug, title, author, description, body, iconUrl, downloads, followers, license, categories,
                gallery, links, updated, side, created, null);
    }

    public ProjectRef ref() {
        return new ProjectRef(source, id);
    }
}
