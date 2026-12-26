package com.birblabs.crows.app.view;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.birblabs.crows.modpack.ModRecord;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class ItemTableTest {
    private static final List<ItemRow> ROWS = List.of(row("b", "mezz"), row("a", "mezz"), row("c", "snownee"));

    @BeforeAll
    static void toolkit() {
        FxToolkit.require();
    }

    private static ItemRow row(String key, String creator) {
        return new ItemRow(key, key, key + ".jar", "", ModRecord.Source.NONE, ModRecord.Source.NONE, "", List.of(),
                List.of(creator), true, false, false, List.of(), List.of(), List.of(), "");
    }

    private static ItemTable table(List<Group> groups, Set<String> closed) {
        var table = new ItemTable("t", true, url -> null);
        table.group(groups, closed);
        table.update(Views.MESSAGES, ROWS, Column.defaults(), "", row -> List.of());
        new Scene(table, 900, 600);
        return table;
    }

    private static List<Group> creators() {
        return Grouping.CREATOR.groups(ROWS, null, null, Views.MESSAGES);
    }

    @SuppressWarnings("unchecked")
    private static TableView<Line> view(ItemTable table) {
        return (TableView<Line>) FxToolkit.find(table, TableView.class, "t");
    }

    private static List<String> lines(ItemTable table) {
        return view(table).getItems().stream().map(line -> switch (line) {
            case Line.Header header -> "[" + header.group().title() + "]";
            case Line.Item item -> item.row().key();
        }).toList();
    }

    @Test
    void headersStayPutWhenAColumnIsSorted() {
        FxToolkit.run(() -> {
            var table = table(creators(), Set.of());
            var name = view(table).getColumns().stream().filter(column -> column.getId().equals("NAME"))
                    .findFirst().orElseThrow();

            view(table).getSortOrder().setAll(List.of(name));
            assertEquals(List.of("[mezz]", "a", "b", "[snownee]", "c"), lines(table));

            name.setSortType(TableColumn.SortType.DESCENDING);
            assertEquals(List.of("[mezz]", "b", "a", "[snownee]", "c"), lines(table));

            view(table).getSortOrder().clear();
            assertEquals(List.of("[mezz]", "b", "a", "[snownee]", "c"), lines(table));
        });
    }

    @Test
    void openingAHeaderAsksForTheOppositeState() {
        var asked = new ArrayList<String>();
        FxToolkit.run(() -> {
            var table = table(creators(), Set.of("creator:snownee"));
            table.onOpenGroup((key, open) -> asked.add(key + " " + open));

            assertEquals(List.of("[mezz]", "b", "a", "[snownee]"), lines(table));
            table.activate(view(table).getItems().get(0));
            table.activate(view(table).getItems().get(3));

            assertEquals(List.of("creator:mezz false", "creator:snownee true"), asked);
        });
    }

    @Test
    void theSelectionSurvivesARedraw() {
        var selections = new ArrayList<List<String>>();
        FxToolkit.run(() -> {
            var table = table(List.of(), Set.of());
            table.onSelection(selections::add);
            view(table).getSelectionModel().select(0);
            view(table).getSelectionModel().select(2);
            assertEquals(List.of("b", "c"), table.selected());

            table.group(creators(), Set.of());
            table.update(Views.MESSAGES, ROWS, Column.defaults(), "", row -> List.of());

            assertEquals(List.of("b", "c"), table.selected());
            assertEquals(List.of("b", "c"), selections.getLast());
        });
    }

    @Test
    void aRowShownInTwoGroupsIsChosenOnce() {
        FxToolkit.run(() -> {
            var both = List.of(new Group("one", "one", List.of(), List.of("a"), Icon.TAG, ""),
                    new Group("two", "two", List.of(), List.of("a"), Icon.TAG, ""));
            var table = table(both, Set.of());
            table.onSelection(keys -> {});

            view(table).getSelectionModel().selectAll();

            assertEquals(1, table.selected().stream().filter("a"::equals).count());
        });
    }

    @Test
    void aFlatListKeepsTheOrderItWasGiven() {
        FxToolkit.run(() -> assertEquals(List.of("b", "a", "c"), lines(table(List.of(), Set.of()))));
    }

    @Test
    void aChosenHeadingStaysChosenAfterItCloses() {
        FxToolkit.run(() -> {
            var table = table(creators(), Set.of());
            view(table).getSelectionModel().select(0);

            table.group(creators(), Set.of("creator:mezz"));
            table.update(Views.MESSAGES, ROWS, Column.defaults(), "", row -> List.of());

            assertEquals("creator:mezz",
                    ((Line.Header) view(table).getSelectionModel().getSelectedItem()).group().key());
        });
    }

    @Test
    void aRedrawDoesNotChooseTheOtherCopyOfARow() {
        FxToolkit.run(() -> {
            var both = List.of(new Group("one", "one", List.of(), List.of("a"), Icon.TAG, ""),
                    new Group("two", "two", List.of(), List.of("a"), Icon.TAG, ""));
            var table = table(both, Set.of());
            table.onSelection(keys -> {});
            var second = lines(table).lastIndexOf("a");
            view(table).getSelectionModel().select(second);

            var more = new ArrayList<>(ROWS);
            more.add(row("d", "mezz"));
            table.group(List.of(new Group("one", "one", List.of(), List.of("a", "d"), Icon.TAG, ""), both.get(1)), Set.of());
            table.update(Views.MESSAGES, more, Column.defaults(), "", row -> List.of());

            assertEquals(List.of(lines(table).lastIndexOf("a")),
                    view(table).getSelectionModel().getSelectedIndices());
        });
    }

    @Test
    void anItemWithANoteIsMarked() {
        FxToolkit.run(() -> {
            var noted = new ItemRow("n", "n", "n.jar", "", ModRecord.Source.NONE, ModRecord.Source.NONE, "",
                    List.of(), List.of(), true, false, false, List.of(), List.of(), List.of(), "keep this");
            var table = new ItemTable("t", true, url -> null);
            table.update(Views.MESSAGES, List.of(noted), Column.defaults(), "", row -> List.of());
            var scene = new Scene(table, 900, 600);
            scene.getRoot().applyCss();
            table.layout();

            var mark = FxToolkit.find(table, javafx.scene.layout.StackPane.class, "note-n");
            assertEquals("keep this", mark.getAccessibleText());
        });
    }

    @Test
    void aHeadingShowsItsIconInItsColor() {
        FxToolkit.run(() -> {
            var groups = List.of(new Group("one", "one", List.of(), List.of("a"), Icon.WAND, "#AA00FF"),
                    new Group("two", "two", List.of(), List.of("b"), Icon.TAG, ""));
            var table = table(groups, Set.of());
            table.applyCss();
            table.layout();

            var painted = FxToolkit.find(table, Node.class, "group-icon-one").lookup(".icon");
            var plain = FxToolkit.find(table, Node.class, "group-icon-two").lookup(".icon");

            assertEquals("-fx-stroke: #AA00FF;", painted.getStyle());
            assertEquals("", plain.getStyle());
        });
    }
}
