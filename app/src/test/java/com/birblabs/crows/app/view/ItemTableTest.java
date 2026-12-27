package com.birblabs.crows.app.view;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import javafx.scene.control.Label;
import javafx.scene.image.ImageView;
import javafx.scene.image.WritableImage;
import java.util.Map;
import java.util.EnumSet;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.birblabs.crows.modpack.ModRecord;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import javafx.geometry.Bounds;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.shape.Path;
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

    private static List<Group> folders() {
        var render = new Group("render", "Render", List.of(), List.of("a"), "FOLDER", "");
        return List.of(new Group("perf", "Performance", List.of(render), List.of("b"), "FOLDER", ""),
                new Group("rest", "Rest", List.of(), List.of("c"), "FOLDER", ""));
    }

    private static ItemTable drawn(List<Group> groups, Set<String> closed) {
        var table = table(groups, closed);
        table.applyCss();
        table.layout();
        return table;
    }

    private static Node node(ItemTable table, String id) {
        return FxToolkit.find(table, Node.class, id);
    }

    private static Bounds place(Node node) {
        return node.localToScene(node.getBoundsInLocal());
    }

    private static boolean shows(ItemTable table, String column) {
        return view(table).getColumns().stream().filter(found -> found.getId().equals(column)).findFirst()
                .orElseThrow().isVisible();
    }

    private static Path tree(ItemTable table, String key) {
        return (Path) node(table, "branch-" + key).lookup(".tree-line");
    }

    @Test
    void aGroupedTableDrawsThePictureBesideTheName() {
        FxToolkit.run(() -> {
            var table = drawn(folders(), Set.of());

            assertFalse(shows(table, "PICTURE"));
            assertSame(node(table, "branch-a"), node(table, "picture-a").getParent().getParent());

            table.group(List.of(), Set.of());
            table.update(Views.MESSAGES, ROWS, Column.defaults(), "", row -> List.of());

            assertTrue(shows(table, "PICTURE"));
        });
    }

    @Test
    void pictureLessColumnsStayPictureLessInsideTheTree() {
        FxToolkit.run(() -> {
            var table = new ItemTable("t", true, url -> null);
            table.group(folders(), Set.of());
            table.update(Views.MESSAGES, ROWS, Set.of(Column.NAME), "", row -> List.of());
            new Scene(table, 900, 600);
            table.applyCss();
            table.layout();

            assertNull(table.lookup("#picture-a"));
        });
    }

    @Test
    void everyLevelStepsInFromTheOneAbove() {
        FxToolkit.run(() -> {
            var table = drawn(folders(), Set.of());

            var edge = place(node(table, "branch-perf")).getMinX();
            assertEquals(edge, place(node(table, "group-perf")).getMinX(), 0.5);
            assertEquals(edge + Branch.STEP, place(node(table, "group-render")).getMinX(), 0.5);
            assertEquals(edge + Branch.STEP, place(node(table, "picture-b")).getMinX(), 0.5);
            assertEquals(edge + 2 * Branch.STEP, place(node(table, "picture-a")).getMinX(), 0.5);
        });
    }

    @Test
    void linesRunFromAGroupToItsChildren() {
        FxToolkit.run(() -> {
            var table = drawn(folders(), Set.of());

            var stem = place(tree(table, "perf"));
            var parent = place(node(table, "branch-perf").getParent());
            assertTrue(stem.getMinY() > parent.getCenterY());
            assertEquals(parent.getMaxY(), stem.getMaxY(), 2);

            var middle = place(tree(table, "render"));
            var between = place(node(table, "branch-render").getParent());
            assertEquals(between.getMinY(), middle.getMinY(), 2);
            assertEquals(between.getMaxY(), middle.getMaxY(), 2);

            var end = place(tree(table, "b"));
            var last = place(node(table, "branch-b").getParent());
            assertEquals(last.getMinY(), end.getMinY(), 2);
            assertEquals(last.getCenterY(), end.getMaxY(), 2);
        });
    }

    @Test
    void aClosedGroupHasNoLineBelowIt() {
        FxToolkit.run(() -> assertTrue(tree(drawn(folders(), Set.of("perf")), "perf").getElements().isEmpty()));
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
            var both = List.of(new Group("one", "one", List.of(), List.of("a"), "TAG", ""),
                    new Group("two", "two", List.of(), List.of("a"), "TAG", ""));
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
            var both = List.of(new Group("one", "one", List.of(), List.of("a"), "TAG", ""),
                    new Group("two", "two", List.of(), List.of("a"), "TAG", ""));
            var table = table(both, Set.of());
            table.onSelection(keys -> {});
            var second = lines(table).lastIndexOf("a");
            view(table).getSelectionModel().select(second);

            var more = new ArrayList<>(ROWS);
            more.add(row("d", "mezz"));
            table.group(List.of(new Group("one", "one", List.of(), List.of("a", "d"), "TAG", ""), both.get(1)), Set.of());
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
            var groups = List.of(new Group("one", "one", List.of(), List.of("a"), "WAND", "#AA00FF"),
                    new Group("two", "two", List.of(), List.of("b"), "TAG", ""));
            var table = table(groups, Set.of());
            table.applyCss();
            table.layout();

            var painted = FxToolkit.find(table, Node.class, "group-icon-one").lookup(".icon");
            var plain = FxToolkit.find(table, Node.class, "group-icon-two").lookup(".icon");

            assertEquals("-fx-stroke: #AA00FF;", painted.getStyle());
            assertEquals("", plain.getStyle());
        });
    }

    @Test
    void selecting_a_row_does_not_shift_its_content() {
        FxToolkit.run(() -> {
            var table = table(List.of(), Set.of());
            for (var sheet : List.of("dark", "theme")) {
                table.getScene().getStylesheets().add(ItemTable.class
                        .getResource("/com/birblabs/crows/app/" + sheet + ".css").toExternalForm());
            }
            view(table).getSelectionModel().select(1);
            table.applyCss();
            table.layout();
            var rows = table.lookupAll(".table-row-cell").stream()
                    .map(TableRow.class::cast)
                    .filter(row -> !row.isEmpty())
                    .toList();

            assertEquals(1, rows.stream().map(row -> row.getInsets().getLeft()).distinct().count());
            assertEquals(3, rows.size());
        });
    }

    @Test
    void loaders_are_shown_by_their_marks() {
        FxToolkit.run(() -> {
            var row = new ItemRow("a", "a", "a.jar", "", ModRecord.Source.NONE, ModRecord.Source.NONE, "",
                    List.of("fabric", "quilt"), List.of(), true, false, false, List.of(), List.of(), List.of(), "");
            var table = new ItemTable("t", true, url -> null);
            table.group(List.of(), Set.of());
            table.update(Views.MESSAGES, List.of(row), EnumSet.of(Column.NAME, Column.LOADER), "", found -> List.of());
            new Scene(table, 900, 600);
            table.applyCss();
            table.layout();

            var fabric = (Label) FxToolkit.find(table, Node.class, "loader-fabric");

            assertEquals("Fabric", fabric.getTooltip().getText());
            assertNotNull(FxToolkit.find(table, Node.class, "loader-quilt"));
        });
    }

    @Test
    void creators_are_shown_as_faces_named_on_hover() {
        FxToolkit.run(() -> {
            var names = List.of("Ann", "Bob", "Cid", "Dee", "Eve", "Fay");
            var row = new ItemRow("a", "a", "a.jar", "", ModRecord.Source.NONE, ModRecord.Source.NONE, "", List.of(),
                    names, true, false, false, List.of(), List.of(), List.of(), "", Map.of("Ann", "https://x/ann.png"));
            var face = new WritableImage(8, 8);
            var table = new ItemTable("t", true, url -> url.equals("https://x/ann.png") ? face : null);
            table.group(List.of(), Set.of());
            table.update(Views.MESSAGES, List.of(row), EnumSet.of(Column.NAME, Column.CREATOR), "", found -> List.of());
            new Scene(table, 900, 600);
            table.applyCss();
            table.layout();

            var first = (Label) FxToolkit.find(table, Node.class, "creator-0");
            var second = (Label) FxToolkit.find(table, Node.class, "creator-1");
            var more = (Label) FxToolkit.find(table, Node.class, "creator-more");

            assertEquals("Ann", first.getTooltip().getText());
            assertTrue(first.getGraphic() instanceof ImageView);
            assertEquals("B", second.getText());
            assertEquals("Bob", second.getAccessibleText());
            assertEquals("+2", more.getText());
            assertEquals("Eve, Fay", more.getTooltip().getText());
            assertEquals(22, first.getMinWidth());
        });
    }
}
