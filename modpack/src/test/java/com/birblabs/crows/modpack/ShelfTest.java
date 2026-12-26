package com.birblabs.crows.modpack;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ShelfTest {
    @TempDir
    Path dir;

    private static String id(Shelf shelf, String name) {
        return shelf.folders().stream().filter(folder -> folder.name().equals(name)).findFirst().orElseThrow().id();
    }

    private static String code(Runnable action) {
        return assertThrows(ModrinthException.class, action::run).code();
    }

    @Test
    void namesAreTrimmedAndUniqueAmongSiblings() {
        var shelf = Shelf.EMPTY.create("", " Perf ");

        assertEquals("Perf", shelf.folders().getFirst().name());
        assertEquals("folder_name", code(() -> shelf.create("", "perf")));
        assertEquals("folder_name", code(() -> shelf.create("", "a/b")));
        assertEquals("folder_name", code(() -> shelf.create("", "  ")));
        assertEquals(2, shelf.create(id(shelf, "Perf"), "Perf").folders().size());
    }

    @Test
    void deletingLiftsTheContentOneLevel() {
        var shelf = Shelf.EMPTY.create("", "A");
        shelf = shelf.create(id(shelf, "A"), "B");
        var a = id(shelf, "A");
        var b = id(shelf, "B");
        shelf = shelf.assign(List.of("modrinth:x"), b);

        assertEquals("", shelf.delete(a).folders().getFirst().parent());
        assertEquals("", shelf.delete(a).delete(b).folderOf(List.of("modrinth:x")));
        assertEquals(a, shelf.delete(b).folderOf(List.of("modrinth:x")));
    }

    @Test
    void aFolderCannotGoInsideItself() {
        var shelf = Shelf.EMPTY.create("", "A");
        shelf = shelf.create(id(shelf, "A"), "B");
        var given = shelf;

        assertEquals("folder_cycle", code(() -> given.move(id(given, "A"), id(given, "B"))));
        assertEquals("folder_cycle", code(() -> given.move(id(given, "A"), id(given, "A"))));
        assertEquals("", given.move(id(given, "B"), "").folders().stream()
                .filter(folder -> folder.name().equals("B")).findFirst().orElseThrow().parent());
    }

    @Test
    void brokenTreesAreRepaired() {
        var folders = Arrays.asList(new Shelf.Folder("a", "A", "b"), new Shelf.Folder("b", "B", "a"),
                new Shelf.Folder("c", "C", "missing"), null);

        var shelf = new Shelf(folders, Map.of("modrinth:x", "gone"), null);

        assertEquals(3, shelf.folders().size());
        assertEquals("", shelf.folders().get(2).parent());
        assertEquals("", shelf.folderOf(List.of("modrinth:x")));
        // One of the two in the loop becomes a root, so walking up always ends.
        assertEquals(1, shelf.folders().stream().filter(folder -> !folder.id().equals("c"))
                .filter(folder -> folder.parent().isEmpty()).count());
        assertEquals(Shelf.EMPTY, new Shelf(null, null, null));
    }

    @Test
    void aModKeepsItsFolderAcrossVersionsAndSites() {
        var recorded = installed("sodium-1.jar", "sodium", Optional.of(dir.resolve("sodium.pw.toml")));
        var twin = Optional.of(new ProjectRef(ModRecord.Source.CURSEFORGE, "394468"));
        var shelf = Shelf.EMPTY.create("", "Perf");
        var folder = id(shelf, "Perf");

        shelf = shelf.assign(ItemKeys.written(recorded, twin), folder);

        assertEquals(folder, shelf.folderOf(ItemKeys.read(installed("sodium-2.jar", "sodium", Optional.empty()),
                Optional.empty())));
        assertEquals(folder, shelf.folderOf(List.of(ItemKeys.of(twin.get()))));
        assertEquals(Set.of("modrinth:sodium", "curseforge:394468"), shelf.members().keySet());
    }

    @Test
    void anUnrecordedFileIsAlsoRememberedByName() {
        var unknown = new Installed(dir.resolve("loose.jar.disabled"), false, false, Optional.empty(), Optional.empty());

        assertEquals(List.of("file:loose.jar"), ItemKeys.written(unknown, Optional.empty()));
    }

    private Installed installed(String filename, String project, Optional<Path> recordFile) {
        var record = ModRecord.read(write(filename, project));
        return new Installed(dir.resolve(filename), true, false, record, recordFile);
    }

    private Path write(String filename, String project) {
        try {
            return java.nio.file.Files.writeString(dir.resolve(project + ".pw.toml"),
                    "filename = '%s'\nname = 'x'\n[update.modrinth]\nmod-id = '%s'\nversion = '1'\n"
                            .formatted(filename, project));
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    @Test
    void aFolderGivenByFileNameMovesToTheProject() {
        var shelf = Shelf.EMPTY.create("", "Perf");
        var folder = id(shelf, "Perf");
        shelf = shelf.assign(List.of("file:a.jar"), folder);

        var moved = shelf.learn(List.of(new ItemKeys.Known(List.of("modrinth:a"), "file:a.jar", true)));
        var copied = shelf.learn(List.of(new ItemKeys.Known(List.of("modrinth:a"), "file:a.jar", false)));

        assertEquals(Map.of("modrinth:a", folder), moved.members());
        assertEquals(Set.of("file:a.jar", "modrinth:a"), copied.members().keySet());
    }

    @Test
    void aNoteFollowsTheProject() {
        var shelf = Shelf.EMPTY.note(List.of("file:a.jar"), List.of("file:a.jar"), " keep this one ");

        var learnt = shelf.learn(List.of(new ItemKeys.Known(List.of("modrinth:a"), "file:a.jar", true)));

        assertEquals("keep this one", learnt.noteOf(List.of("modrinth:a")));
        assertEquals("", learnt.noteOf(List.of("file:a.jar")));
    }

    @Test
    void anEmptyNoteIsRemovedAndALongOneCut() {
        var keys = List.of("modrinth:a");
        var shelf = Shelf.EMPTY.note(keys, keys, "x".repeat(3000));

        assertEquals(2000, shelf.noteOf(keys).length());
        assertEquals(Shelf.EMPTY, shelf.note(keys, keys, "  "));
        assertEquals(shelf.noteOf(keys), shelf.create("", "A").open("folder:x", false).noteOf(keys));
    }

    @Test
    void aNoteWrittenByHandIsCutToTheLimit() {
        var shelf = new Shelf(List.of(), Map.of(), Set.of(), Map.of("file:a.jar", "x".repeat(3000)));

        assertEquals(Shelf.NOTE_LIMIT, shelf.noteOf(List.of("file:a.jar")).length());
    }

    @Test
    void theLookAndRuleOfAFolderSurviveWhatHappensToIt() {
        var shelf = Shelf.EMPTY.create("", "A");
        shelf = shelf.create("", "B");
        var a = id(shelf, "A");
        var rule = new Shelf.Rule(List.of("Magic"), List.of(), false);
        shelf = shelf.style(a, "WAND", "#aa00ff", rule);

        var changed = shelf.rename(a, "C").move(a, id(shelf, "B")).delete(id(shelf, "B"));

        var folder = changed.folders().getFirst();
        assertEquals("C", folder.name());
        assertEquals("WAND", folder.icon());
        assertEquals("#AA00FF", folder.color());
        assertEquals(rule, folder.rule());
    }

    @Test
    void aRuleTakesAnyOrAllAndNothingWhenItIsEmpty() {
        var any = new Shelf.Rule(List.of("Magic"), List.of("Favourite"), false);
        var all = new Shelf.Rule(List.of("Magic"), List.of("Favourite"), true);

        assertTrue(any.matches(List.of("magic"), List.of()));
        assertTrue(any.matches(List.of(), List.of("favourite")));
        assertFalse(any.matches(List.of("Food"), List.of("Later")));
        assertTrue(all.matches(List.of("Magic", "Food"), List.of("Favourite")));
        assertFalse(all.matches(List.of("Magic"), List.of()));
        assertFalse(Shelf.Rule.NONE.matches(List.of("Magic"), List.of("Favourite")));
        assertFalse(new Shelf.Rule(null, null, true).matches(List.of("Magic"), List.of()));
    }

    @Test
    void foldersWrittenBeforeTheyHadALookStillLoad() {
        var shelf = new com.google.gson.Gson().fromJson("""
                {"folders":[{"id":"a","name":"A","parent":""},{"id":"b","name":"B","parent":"","color":"red",
                "rule":{"categories":[null,"Food"]}}],"members":{},"closed":[]}""", Shelf.class);

        var first = shelf.folders().getFirst();
        assertEquals("", first.icon());
        assertEquals("", first.color());
        assertEquals(Shelf.Rule.NONE, first.rule());
        var second = shelf.folders().getLast();
        assertEquals("", second.color());
        assertEquals(List.of("Food"), second.rule().categories());
    }
}
