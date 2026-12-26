package com.birblabs.crows.modpack;

import java.util.List;
import java.util.Map;

public record Project(ModRecord.Source source, String id, String slug, String title, String author, String description, String body,
        String iconUrl, long downloads, long followers, String license, List<String> categories, List<String> gallery,
        Map<String, String> links, String updated, String side) {
    public ProjectRef ref() {
        return new ProjectRef(source, id);
    }
}
