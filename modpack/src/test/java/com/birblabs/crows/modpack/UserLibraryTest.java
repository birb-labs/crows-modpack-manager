package com.birblabs.crows.modpack;

import static com.birblabs.crows.modpack.ModRecord.Source.CURSEFORGE;
import static com.birblabs.crows.modpack.ModRecord.Source.MODRINTH;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class UserLibraryTest {
    private static String code(Runnable action) {
        return assertThrows(ModrinthException.class, action::run).code();
    }

    private static UserLibrary tagged(String... names) {
        var library = UserLibrary.empty();
        for (var name : names) {
            library = library.saveTag(new Tag("", name, 1, ""));
        }
        return library;
    }

    private static String id(UserLibrary library, String name) {
        return library.tags().stream().filter(tag -> tag.name().equals(name)).findFirst().orElseThrow().id();
    }

    private static List<String> names(List<Tag> tags) {
        return tags.stream().map(Tag::name).toList();
    }

    @Test
    void deletingATagTakesItOffEveryMod() {
        var library = tagged("Perf", "Visual");
        library = library.tag(List.of("modrinth:a", "modrinth:b"), id(library, "Perf"), true);
        library = library.tag(List.of("modrinth:a"), id(library, "Visual"), true);

        library = library.deleteTag(id(library, "Perf"));

        assertEquals(List.of("Visual"), names(library.tags()));
        assertEquals(Set.of("modrinth:a"), library.tagged().keySet());
    }

    @Test
    void bothSitesOfAModShareTags() {
        var library = tagged("Visual", "Perf");
        library = library.tag(List.of("modrinth:a"), id(library, "Visual"), true);
        library = library.tag(List.of("curseforge:1"), id(library, "Perf"), true);

        assertEquals(List.of("Perf", "Visual"), names(library.tagsOf(List.of("modrinth:a", "curseforge:1"))));

        library = library.tag(List.of("modrinth:a", "curseforge:1"), id(library, "Perf"), false);
        assertEquals(List.of("Visual"), names(library.tagsOf(List.of("modrinth:a", "curseforge:1"))));
    }

    @Test
    void namesAreChecked() {
        var library = tagged("Perf");

        assertEquals("tag_name", code(() -> library.saveTag(new Tag("", " perf ", 0, ""))));
        assertEquals("tag_name", code(() -> library.saveTag(new Tag("", " ", 0, ""))));
        var renamed = library.saveTag(new Tag(id(library, "Perf"), "PERF", 9, " Kind "));
        assertEquals(new Tag(id(library, "Perf"), "PERF", 1, "Kind"), renamed.tags().getFirst());
        assertEquals("collection_name", code(() -> library.createCollection("c", "  ")));
    }

    @Test
    void addingTwiceKeepsOneEntry() {
        var sodium = new ModCollection.Entry(ContentKind.MOD, MODRINTH, "sodium", "Sodium");
        var library = UserLibrary.empty().createCollection("c1", "Base").createCollection("c2", "base");

        library = library.add("c1", List.of(sodium, sodium))
                .add("c1", List.of(new ModCollection.Entry(ContentKind.MOD, MODRINTH, "sodium", "Renamed"),
                        new ModCollection.Entry(ContentKind.MOD, CURSEFORGE, "5", "Jade")));

        assertEquals(List.of("Base", "base 2"), library.collections().stream().map(ModCollection::name).toList());
        assertEquals(List.of("Sodium", "Jade"),
                library.collections().getFirst().entries().stream().map(ModCollection.Entry::name).toList());
        assertEquals(1, library.remove("c1", sodium).collections().getFirst().entries().size());
        assertEquals(1, library.deleteCollection("c1").collections().size());
    }

    @Test
    void nullFieldsReadAsEmpty() {
        var library = new UserLibrary(Arrays.asList((Tag) null), null,
                Arrays.asList(new ModCollection("c", "Base", null,
                        Arrays.asList(new ModCollection.Entry(null, MODRINTH, "a", "A")))));

        assertEquals(List.of(), library.tags());
        assertEquals(Map.of(), library.tagged());
        assertEquals("", library.collections().getFirst().description());
        assertEquals(List.of(), library.collections().getFirst().entries());
    }
}
