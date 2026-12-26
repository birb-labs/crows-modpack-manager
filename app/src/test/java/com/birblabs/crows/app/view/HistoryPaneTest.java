package com.birblabs.crows.app.view;

import static com.birblabs.crows.app.view.Views.MESSAGES;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.birblabs.crows.modpack.History;
import com.birblabs.crows.modpack.HistoryDiff;
import com.birblabs.crows.modpack.Restore;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Collectors;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Labeled;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class HistoryPaneTest {
    private static final List<History.Point> POINTS = List.of(
            new History.Point("two", History.Kind.CHANGE, "Sodium", Instant.parse("2026-12-02T10:00:00Z")),
            new History.Point("one", History.Kind.NAMED, "Before", Instant.parse("2026-12-01T10:00:00Z")));

    private static final HistoryDiff.Changelog CHANGES = new HistoryDiff.Changelog(List.of("Sodium"), List.of(),
            List.of(new HistoryDiff.Update("Iris", "iris-1.jar", "iris-2.jar"),
                    new HistoryDiff.Update("own.jar", "own.jar", "own.jar")),
            List.of(), List.of("Lithium"), List.of(), List.of(), List.of("options.txt"),
            Optional.of(new HistoryDiff.Update("", "1.20.1 Fabric 1", "1.21 Fabric 2")));

    @BeforeAll
    static void toolkit() {
        FxToolkit.require();
    }

    private static String texts(Node node) {
        if (node instanceof ScrollPane scroll && scroll.getSkin() == null) {
            return texts(scroll.getContent());
        }
        var own = node instanceof Labeled labeled
                ? labeled.getText() + (labeled.getGraphic() == null ? "" : texts(labeled.getGraphic()))
                : "";
        return node instanceof Parent parent && !(node instanceof Label)
                ? own + parent.getChildrenUnmodifiable().stream().map(HistoryPaneTest::texts)
                        .collect(Collectors.joining("\n", "\n", ""))
                : own;
    }

    private static HistoryPane shown(Views views, ModpacksState.Past past) {
        var pane = new HistoryPane(views.record(ModpackActions.class));
        pane.update(MESSAGES, Locale.US, "Alpha", past, false);
        return pane;
    }

    @SuppressWarnings("unchecked")
    private static ListView<History.Point> versions(HistoryPane pane) {
        return FxToolkit.find(pane, ListView.class, "history-points");
    }

    private static void layOut(HistoryPane pane) {
        new javafx.scene.Scene(pane, 900, 600);
        pane.applyCss();
        pane.layout();
    }

    private static ModpacksState.Past past(Restore.Plan plan) {
        return new ModpacksState.Past(POINTS, "two", false, CHANGES, plan);
    }

    private static Restore.Plan plan(List<com.birblabs.crows.modpack.Changes.Step> steps) {
        return new Restore.Plan(steps, List.of("Back"), List.of("Gone"), List.of(), List.of(), List.of("options.txt"),
                List.of("Lost"), Optional.of(new HistoryDiff.Update("", "1.21 Fabric 2", "1.20.1 Fabric 1")), List.of());
    }

    @Test
    void listsThePointsAndWhatTheSelectedOneChanged() {
        var views = new Views();
        FxToolkit.run(() -> {
            var pane = shown(views, past(null));
            layOut(pane);

            var text = texts(pane);
            assertTrue(text.contains(MESSAGES.get("history.kind.CHANGE", "Sodium")), text);
            assertTrue(text.contains("Before"), text);
            assertTrue(text.contains(MESSAGES.get("history.added")), text);
            assertTrue(text.contains("Iris: iris-1.jar -> iris-2.jar"), text);
            assertTrue(text.contains("options.txt"), text);
            assertFalse(text.contains(MESSAGES.get("history.removed")), text);

            versions(pane).getSelectionModel().select(1);
            FxToolkit.find(pane, ToggleButton.class, "compare-NOW").fire();
            FxToolkit.find(pane, Button.class, "history-restore").fire();
            FxToolkit.find(pane, Button.class, "history-close").fire();
        });
        assertEquals(List.of("selectPoint one", "compareWithNow true", "restore two", "closeHistory"), views.calls);
    }

    @Test
    void savesAVersionUnderTheTypedName() {
        var views = new Views();
        FxToolkit.run(() -> {
            var pane = shown(views, past(null));
            var name = FxToolkit.find(pane, TextField.class, "version-name");
            name.setText("Trip");

            FxToolkit.find(pane, Button.class, "version-save").fire();

            assertEquals("", name.getText());
        });
        assertEquals(List.of("saveVersion Trip"), views.calls);
    }

    @Test
    void asksBeforeGoingBackAndSaysWhatStays() {
        var views = new Views();
        FxToolkit.run(() -> {
            var steps = List.of(new com.birblabs.crows.modpack.Changes.Step(
                    new com.birblabs.crows.modpack.Change.Write(java.nio.file.Path.of("x"), new byte[0])));
            var pane = shown(views, past(plan(steps)));

            var text = texts(pane);
            assertTrue(text.contains(MESSAGES.get("history.unavailable")), text);
            assertTrue(text.contains("Lost"), text);
            assertTrue(text.contains(MESSAGES.get("history.platform", "1.20.1 Fabric 1", "1.21 Fabric 2")), text);

            FxToolkit.find(pane, Button.class, "history-confirm").fire();
            FxToolkit.find(pane, Button.class, "history-cancel").fire();

            var nothing = shown(views, past(plan(List.of())));
            assertTrue(FxToolkit.find(nothing, Button.class, "history-confirm").isDisabled());
        });
        assertEquals(List.of("confirm", "cancel"), views.calls);
    }

    @Test
    void aLongHistoryBuildsOnlyTheRowsInSight() {
        var views = new Views();
        FxToolkit.run(() -> {
            var many = java.util.stream.IntStream.range(0, 2000)
                    .mapToObj(number -> new History.Point("p" + number, History.Kind.NAMED, "n" + number,
                            Instant.parse("2026-12-01T10:00:00Z")))
                    .toList();
            var pane = shown(views, new ModpacksState.Past(many, "p0", false, null, null));
            layOut(pane);

            var rows = versions(pane).lookupAll(".list-cell").stream()
                    .map(node -> (javafx.scene.control.ListCell<?>) node)
                    .filter(cell -> !cell.isEmpty())
                    .toList();

            assertTrue(!rows.isEmpty() && rows.size() < 40, "rows " + rows.size());
            rows.forEach(row -> assertTrue(row.getHeight() > 20 && row.getHeight() < 90,
                    "height " + row.getHeight()));
        });
        assertEquals(List.of(), views.calls);
    }

    @Test
    void theKeyboardStaysInTheHistoryWhenThePreviewOpens() {
        var views = new Views();
        FxToolkit.run(() -> {
            var pane = shown(views, past(null));
            layOut(pane);
            FxToolkit.find(pane, Button.class, "history-restore").requestFocus();
            var plan = new Restore.Plan(List.of(), List.of(), List.of(), List.of(), List.of(), List.of(),
                    List.of("Lost"), Optional.empty(), List.of());

            pane.update(MESSAGES, java.util.Locale.ENGLISH, "A", past(plan), false);

            assertEquals("history-cancel", pane.getScene().getFocusOwner().getId());
        });
    }

    @Test
    void saysWhenASiteDidNotAnswer() {
        var views = new Views();
        FxToolkit.run(() -> {
            var plan = new Restore.Plan(List.of(), List.of(), List.of(), List.of(), List.of(), List.of(),
                    List.of("Lost"), Optional.empty(), List.of(com.birblabs.crows.modpack.ModRecord.Source.MODRINTH));

            var text = texts(shown(views, past(plan)));

            assertTrue(text.contains(MESSAGES.get("history.silent", "Modrinth")), text);
        });
    }

    @Test
    void writesTheChangelogAsMarkdown() {
        assertEquals("""
                ## Alpha: Before

                ### %s
                - Sodium

                ### %s
                - Iris: iris-1.jar -> iris-2.jar
                - own.jar

                ### %s
                - Lithium

                ### %s
                - options.txt

                1.20.1 Fabric 1 -> 1.21 Fabric 2
                """.formatted(MESSAGES.get("history.added"), MESSAGES.get("history.updated"),
                        MESSAGES.get("history.disabled"), MESSAGES.get("history.files")),
                HistoryPane.markdown(MESSAGES, "Alpha: Before", CHANGES));
    }
}
