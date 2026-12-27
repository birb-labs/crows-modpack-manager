package com.birblabs.crows.modpack;

import static org.junit.jupiter.api.Assertions.assertSame;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import static com.birblabs.crows.modpack.ModRecord.Source.CURSEFORGE;
import static com.birblabs.crows.modpack.ModRecord.Source.MODRINTH;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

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
        assertEquals(new Tag(id(library, "Perf"), "PERF", 1, "general"), renamed.tags().getFirst());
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
                        Arrays.asList(new ModCollection.Entry(null, MODRINTH, "a", "A")))), null, null);

        assertEquals(List.of(), library.tags());
        assertEquals(Map.of(), library.tagged());
        assertEquals(Map.of(), library.links());
        assertEquals("", library.collections().getFirst().description());
        assertEquals(List.of(), library.collections().getFirst().entries());
    }

    private static UserLibrary taggedByName() {
        var library = UserLibrary.empty().saveTag(new Tag("", "Perf", 0, ""));
        return library.tag(List.of("file:a.jar"), library.tags().getFirst().id(), true);
    }

    @Test
    void marksMadeByFileNameMoveToTheProject() {
        var known = List.of(new ItemKeys.Known(List.of("modrinth:a", "curseforge:5"), "file:a.jar", true));

        var learnt = taggedByName().learn(known);

        assertEquals(Set.of("modrinth:a", "curseforge:5"), learnt.tagged().keySet());
        assertEquals(Optional.of(new ProjectRef(ModRecord.Source.CURSEFORGE, "5")),
                learnt.twinOf(new ProjectRef(ModRecord.Source.MODRINTH, "a")));
        assertSame(learnt, learnt.learn(known));
    }

    @Test
    void aFileWithoutARecordStaysTiedToItsProject() {
        var learnt = taggedByName().learn(List.of(new ItemKeys.Known(List.of("modrinth:a"), "file:a.jar", false)));
        var tag = learnt.tags().getFirst().id();

        assertEquals(Set.of("modrinth:a", "file:a.jar"), learnt.tagged().keySet());
        var untagged = learnt.tag(learnt.linked(List.of("modrinth:a")), tag, false);
        assertEquals(List.of(), untagged.tagsOf(List.of("file:a.jar", "modrinth:a")));
    }

    @Test
    void editingATagChangesOnlyWhatIsGivenAndNeverBringsOneBack() {
        var library = UserLibrary.empty().saveTag(new Tag("", "Perf", 3, ""));
        var id = library.tags().getFirst().id();

        assertEquals(new Tag(id, "Speed", 3, "general"), library.editTag(id, "Speed", null).tags().getFirst());
        var deleted = library.deleteTag(id);
        assertEquals(deleted, deleted.editTag(id, "Speed", null));
    }

    private static final String OLD = """
            {"tags":[{"id":"1","name":"Fast","color":0,"group":"Tech","hex":"#112233"},
                     {"id":"2","name":"Gears","color":3,"group":"tech","hex":""},
                     {"id":"3","name":"Loose","color":4,"group":"","hex":""}],
             "tagged":{"modrinth:a":["1","3"]}}""";

    private static UserLibrary stored(Path folder, String json) throws IOException {
        var file = Files.writeString(folder.resolve(UserLibrary.FILE), json);
        return new JsonStore<>(file, UserLibrary.class, UserLibrary::empty).load().value();
    }

    @Test
    void groupsTypedBeforeBecomeGroupsWithTheirColor(@TempDir Path folder) throws IOException {
        var library = stored(folder, OLD);

        assertEquals(List.of("Tech #112233", "general:" + Tag.PALETTE.get(4)), library.groups().stream()
                .map(group -> group.id().equals("general")
                        ? "general:" + group.hex()
                        : group.name() + " " + group.hex())
                .toList());
        var tech = library.groups().getFirst().id();
        assertEquals(List.of(tech, tech, "general"), library.tags().stream().map(Tag::group).toList());
        assertEquals(Set.of("1", "3"), library.tagged().get("modrinth:a"));
        assertEquals(library, stored(folder, OLD));
    }

    private static UserLibrary twoGroups() {
        var library = UserLibrary.empty()
                .saveGroup(new TagGroup("a", "Alpha", "#111111", "line.star"))
                .saveGroup(new TagGroup("b", "Beta", "#222222", "line.leaf"))
                .saveTag(new Tag("1", "Zed", 0, "a"))
                .saveTag(new Tag("2", "Ant", 0, "b"));
        return library;
    }

    @Test
    void tagsComeWithTheirGroupsLookInTheOrderOfPriority() {
        var library = twoGroups();
        for (var tag : library.tags()) {
            library = library.tag(List.of("modrinth:a"), tag.id(), true);
        }
        var shown = library.tagsOf(List.of("modrinth:a"));

        assertEquals(List.of("Zed", "Ant"), names(shown));
        assertEquals("#111111", shown.getFirst().shade());
        assertEquals("line.star", shown.getFirst().icon());
        assertEquals(List.of("Ant", "Zed"),
                names(library.moveGroup("b", library.groups().stream().map(TagGroup::id).toList().indexOf("a"))
                        .tagsOf(List.of("modrinth:a"))));
    }

    @Test
    void newGroupsGoAboveTheGeneralOne() {
        assertEquals(List.of("a", "b", "general"), twoGroups().groups().stream().map(TagGroup::id).toList());
    }

    @Test
    void deletingAGroupKeepsItsTagsInTheGeneralOne() {
        var library = twoGroups();
        var changed = library.deleteGroup("a");

        assertEquals("general", changed.tags().getFirst().group());
        assertEquals(List.of("b", "general"), changed.groups().stream().map(TagGroup::id).toList());
        assertEquals(changed, changed.deleteGroup("general"));
    }

    @Test
    void groupNamesAreChecked() {
        var library = twoGroups();

        assertEquals("group_name", code(() -> library.saveGroup(new TagGroup("", " alpha ", "", ""))));
        assertEquals("group_name", code(() -> library.saveGroup(new TagGroup("a", " ", "", ""))));
        assertEquals("#333333", library.saveGroup(new TagGroup("general", "", "#333333", ""))
                .groupOf(new Tag("9", "New", 0, "")).hex());
    }

    @Test
    void aTagOfAGroupThatIsNotThereIsInTheGeneralOne() {
        var library = new UserLibrary(List.of(new Tag("1", "Lost", 0, "gone")), null, null, null,
                List.of(new TagGroup("a", "Alpha", "", "")));

        assertEquals("general", library.tags().getFirst().group());
        assertEquals(List.of("a", "general"), library.groups().stream().map(TagGroup::id).toList());
    }
}
