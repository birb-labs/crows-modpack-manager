package com.birblabs.crows.app.view;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.birblabs.crows.core.Language;
import com.birblabs.crows.core.Messages;
import com.birblabs.crows.modpack.ModRecord;
import com.birblabs.crows.modpack.Shelf;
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
}
