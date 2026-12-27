package com.birblabs.crows.app.view;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.birblabs.crows.core.Language;
import com.birblabs.crows.core.Messages;
import com.birblabs.crows.modpack.ModRecord;
import com.birblabs.crows.modpack.Shelf;
import com.birblabs.crows.modpack.Tag;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class GroupingTest {
    private static final Messages MESSAGES = Messages.load(Language.EN_US);

    private static ItemRow row(String key, List<String> creators, List<String> categories) {
        return new ItemRow(key, key, key + ".jar", "", ModRecord.Source.NONE, ModRecord.Source.NONE, "", List.of(),
                creators, true, false, false, List.of(), categories, List.of(), "");
    }

    private static String text(List<Line> lines) {
        return lines.stream().map(line -> switch (line) {
            case Line.Header header -> "  ".repeat(header.depth()) + "[" + header.group().title() + " "
                    + header.rows().size() + (header.open() ? "" : " closed") + "]";
            case Line.Item item -> "  ".repeat(item.depth()) + item.row().key();
        }).collect(Collectors.joining("\n"));
    }

    private static List<Line> arrange(Grouping grouping, List<ItemRow> rows, Shelf shelf, Map<String, String> folders,
            Set<String> closed, boolean filtered) {
        return Line.arrange(rows, grouping.groups(rows, shelf, folders, MESSAGES), closed, filtered);
    }

    @Test
    void foldersNestAndCountTheirSubtree() {
        var shelf = new Shelf(List.of(new Shelf.Folder("p", "Performance", ""), new Shelf.Folder("r", "Render", "p"),
                new Shelf.Folder("e", "Empty", "")), Map.of(), Set.of());
        var rows = List.of(row("lithium", List.of(), List.of()), row("sodium", List.of(), List.of()),
                row("jei", List.of(), List.of()));
        var folders = Map.of("lithium", "p", "sodium", "r");

        assertEquals("""
                [Empty 0]
                [Performance 2]
                  [Render 1]
                    sodium
                  lithium
                [No folder 1]
                  jei""", text(arrange(Grouping.FOLDER, rows, shelf, folders, Set.of(), false)));
    }

    @Test
    void eachLineKnowsWhichBranchesGoOnBelowIt() {
        var shelf = new Shelf(List.of(new Shelf.Folder("p", "Performance", ""), new Shelf.Folder("r", "Render", "p"),
                new Shelf.Folder("e", "Empty", "")), Map.of(), Set.of());
        var rows = List.of(row("lithium", List.of(), List.of()), row("sodium", List.of(), List.of()),
                row("jei", List.of(), List.of()));

        var lines = arrange(Grouping.FOLDER, rows, shelf, Map.of("lithium", "p", "sodium", "r"), Set.of(), false);

        assertEquals(List.of(List.of(), List.of(), List.of(true), List.of(true, false), List.of(false), List.of(),
                List.of(false)), lines.stream().map(Line::rails).toList());
        assertEquals(List.of(false, true, true, false, false, true, false), lines.stream().map(Line::stem).toList());
    }

    @Test
    void anItemShowsUnderEachOfItsCategoriesAndTheLeftoverComesLast() {
        var rows = List.of(row("a", List.of(), List.of("Magic", "Food")), row("b", List.of(), List.of()),
                row("c", List.of(), List.of("Food")));

        assertEquals("""
                [Food 2]
                  a
                  c
                [Magic 1]
                  a
                [No category 1]
                  b""", text(arrange(Grouping.CATEGORY, rows, Shelf.EMPTY, Map.of(), Set.of(), false)));
    }

    @Test
    void aFilterHidesEmptyGroupsAndClosedOnesKeepTheirCount() {
        var shelf = new Shelf(List.of(new Shelf.Folder("e", "Empty", "")), Map.of(), Set.of());
        var rows = List.of(row("a", List.of("mezz"), List.of()), row("b", List.of("mezz"), List.of()));

        assertEquals("[No folder 2]\n  a\n  b",
                text(arrange(Grouping.FOLDER, rows, shelf, Map.of(), Set.of(), true)));
        assertEquals("[mezz 2 closed]",
                text(arrange(Grouping.CREATOR, rows, Shelf.EMPTY, Map.of(), Set.of("creator:mezz"), false)));
    }

    @Test
    void theOrderInsideAGroupFollowsTheSortedRows() {
        var rows = List.of(row("z", List.of("mezz"), List.of()), row("a", List.of("mezz"), List.of()));

        assertEquals("[mezz 2]\n  z\n  a",
                text(arrange(Grouping.CREATOR, rows, Shelf.EMPTY, Map.of(), Set.of(), false)));
    }

    @Test
    void withoutGroupingTheRowsStayAsTheyAre() {
        var rows = List.of(row("b", List.of(), List.of()), row("a", List.of(), List.of()));

        assertEquals("b\na", text(arrange(Grouping.NONE, rows, Shelf.EMPTY, Map.of(), Set.of(), false)));
    }

    @Test
    void aDynamicFolderGathersWhatMatchesAndKeepsWhatWasPutThere() {
        var shelf = new Shelf(List.of(
                new Shelf.Folder("m", "Magic", "", "", "", new Shelf.Rule(List.of("Magic"), List.of(), false)),
                new Shelf.Folder("f", "Mine", "", "", "", new Shelf.Rule(List.of(), List.of("Fav"), false))),
                Map.of(), Set.of());
        var fav = new ItemRow("b", "b", "b.jar", "", ModRecord.Source.NONE, ModRecord.Source.NONE, "", List.of(),
                List.of(), true, false, false, List.of(), List.of("Magic"),
                List.of(new com.birblabs.crows.modpack.Tag("t", "Fav", 0, "")), "");
        var rows = List.of(row("a", List.of(), List.of("Magic")), fav, row("c", List.of(), List.of()),
                row("d", List.of(), List.of()));

        assertEquals("""
                [Magic 3]
                  a
                  b
                  d
                [Mine 1]
                  b
                [No folder 1]
                  c""", text(arrange(Grouping.FOLDER, rows, shelf, Map.of("d", "m"), Set.of(), false)));
    }

    private static List<String> looks(List<Group> groups) {
        return groups.stream().map(group -> group.title() + " " + group.icon() + " " + group.color()).toList();
    }

    @Test
    void foldersShowTheIconAndColorChosenForThem() {
        var shelf = new Shelf(List.of(new Shelf.Folder("a", "Arcane", "", "WAND", "#aa00ff", null),
                new Shelf.Folder("b", "Basic", ""), new Shelf.Folder("c", "Ciphered", "", "NO_SUCH", "", null)),
                Map.of(), Set.of());

        assertEquals(List.of("Arcane WAND #AA00FF", "Basic FOLDER ", "Ciphered NO_SUCH ", "No folder FOLDER "),
                looks(Grouping.FOLDER.groups(List.of(), shelf, Map.of(), MESSAGES)));
    }

    @Test
    void categoriesHaveIconsOfTheirOwn() {
        var rows = List.of(row("a", List.of(), List.of("Magic", "Food", "Game mechanics", "Something odd")),
                row("b", List.of(), List.of()));

        assertEquals(List.of("Food FOOD ", "Game mechanics GEAR ", "Magic WAND ", "Something odd TAG ",
                "No category TAG "), looks(Grouping.CATEGORY.groups(rows, null, null, MESSAGES)));
    }

    @Test
    void tagGroupsTakeTheColorOfTheirTag() {
        var tagged = new ItemRow("a", "a", "a.jar", "", ModRecord.Source.NONE, ModRecord.Source.NONE, "", List.of(),
                List.of(), true, false, false, List.of(), List.of(),
                List.of(new Tag("t", "Magia", 5, "k", "#1F66B1", "line.star"),
                        new Tag("u", "Own", 0, "", "#123456")), "");

        assertEquals(List.of("Magia line.star #1F66B1", "Own TAG #123456"),
                looks(Grouping.TAG.groups(List.of(tagged), null, null, MESSAGES)));
        assertEquals(List.of("Own TAG #123456", "Magia line.star #1F66B1"),
                looks(Grouping.TAG.groups(List.of(tagged), null, null, MESSAGES, List.of("Own", "Magia"))));
    }

    @Test
    void otherGroupingsHaveAnIconOfTheirKind() {
        var rows = List.of(row("a", List.of("mezz"), List.of()), row("b", List.of(), List.of()));

        assertEquals(List.of("mezz USERS ", "No creator USERS "),
                looks(Grouping.CREATOR.groups(rows, null, null, MESSAGES)));
    }
}
