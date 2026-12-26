package com.birblabs.crows.app.view;

import com.birblabs.crows.core.Messages;
import com.birblabs.crows.modpack.History;
import com.birblabs.crows.modpack.HistoryDiff;
import com.birblabs.crows.modpack.ModRecord;
import com.birblabs.crows.modpack.Restore;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.stream.Collectors;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/** The versions kept of an instance, what each changed and the way back to it. */
final class HistoryPane extends VBox {
    private enum Compare { PREVIOUS, NOW }

    private record Shown(ModpacksState.Past past, String instance, Locale locale, boolean busy) {}

    private final ModpackActions actions;
    private final Label heading = Ui.label("", "heading");
    private final TextField name = new TextField();
    private final Button save = new Button();
    private final Button close = new Button();
    private final ListView<History.Point> points = new ListView<>();
    private final Label empty = Ui.label("", "muted");
    private boolean selecting;
    private final VBox detail = new VBox(12);
    private Shown shown;
    private Messages messages;
    private DateTimeFormatter dates;

    HistoryPane(ModpackActions actions) {
        this.actions = actions;
        setSpacing(12);
        heading.setWrapText(false);
        name.setId("version-name");
        name.setOnAction(event -> save());
        HBox.setHgrow(name, Priority.ALWAYS);
        save.setId("version-save");
        save.getStyleClass().add("ghost");
        save.setOnAction(event -> save());
        close.setId("history-close");
        close.getStyleClass().addAll("ghost", "icon-button");
        close.setGraphic(Icon.X.node(18));
        close.setOnAction(event -> actions.closeHistory());
        var bar = new HBox(heading, name, save, close);
        bar.getStyleClass().add("bar");

        // A list, so a long history builds only the rows in sight.
        points.setId("history-points");
        points.setPrefWidth(300);
        points.setMinWidth(220);
        points.setPlaceholder(empty);
        points.setCellFactory(list -> new Row());
        points.getSelectionModel().selectedItemProperty().addListener((property, old, point) -> {
            if (!selecting && point != null) {
                actions.selectPoint(point.id());
            }
        });
        var changes = new ScrollPane(detail);
        changes.setFitToWidth(true);
        changes.setMinWidth(0);
        HBox.setHgrow(changes, Priority.ALWAYS);
        var body = new HBox(14, points, changes);
        VBox.setVgrow(body, Priority.ALWAYS);
        getChildren().setAll(bar, body);
    }

    void update(Messages messages, Locale locale, String instance, ModpacksState.Past past, boolean busy) {
        this.messages = messages;
        save.setDisable(busy);
        close.setDisable(busy);
        var next = new Shown(past, instance, locale, busy);
        // Rebuilt only on change, so a redraw does not take the focus from a button.
        if (next.equals(shown) && heading.getText().equals(messages.get("history.title"))) {
            return;
        }
        shown = next;
        dates = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT).withLocale(locale);
        heading.setText(messages.get("history.title"));
        name.setPromptText(messages.get("history.name"));
        save.setText(messages.get("history.save"));
        close.setAccessibleText(messages.get("history.close"));
        close.setTooltip(Ui.tip(messages.get("history.close")));

        empty.setText(messages.get(busy ? "modpacks.loading" : "history.empty"));
        var selected = past.points().stream().filter(point -> point.id().equals(past.selected())).findFirst();
        selecting = true;
        if (!points.getItems().equals(past.points())) {
            points.getItems().setAll(past.points());
        }
        // While the next point is read, the row the user moved to stays selected.
        if (!busy || points.getSelectionModel().isEmpty()) {
            selected.ifPresentOrElse(points.getSelectionModel()::select, points.getSelectionModel()::clearSelection);
        }
        selecting = false;
        points.refresh();
        detail.getChildren().clear();
        if (selected.isEmpty()) {
            return;
        }
        if (past.plan() != null) {
            preview(past.plan(), busy);
        } else {
            changes(selected.get(), past, busy);
        }
    }

    private final class Row extends ListCell<History.Point> {
        private final Label title = new Label();
        private final Label when = new Label();
        private final VBox text = new VBox(title, when);

        Row() {
            when.getStyleClass().addAll("muted", "small");
            text.setMinWidth(0);
            setPrefWidth(0);
        }

        @Override
        protected void updateItem(History.Point point, boolean none) {
            super.updateItem(point, none);
            if (none || point == null) {
                setGraphic(null);
                setAccessibleText(null);
                return;
            }
            title.setText(title(point));
            when.setText(date(point));
            setAccessibleText(title(point) + ", " + date(point));
            setGraphic(text);
        }
    }

    private void changes(History.Point point, ModpacksState.Past past, boolean busy) {
        var compare = new SegmentedControl<>("compare", List.of(Compare.values()),
                past.withNow() ? Compare.NOW : Compare.PREVIOUS,
                value -> messages.get("history.compare." + value.name()),
                value -> actions.compareWithNow(value == Compare.NOW));
        var found = past.changes();
        detail.getChildren().addAll(Ui.label(title(point), "heading"), compare);
        if (found == null) {
            detail.getChildren().add(Ui.label(messages.get(busy ? "modpacks.loading" : "history.first"), "muted"));
        } else if (found.isEmpty()) {
            detail.getChildren().add(Ui.label(messages.get("history.nothing"), "muted"));
        } else {
            section("history.added", found.added());
            section("history.removed", found.removed());
            section("history.updated", found.updated().stream().map(HistoryPane::line).toList());
            section("history.enabled", found.enabled());
            section("history.disabled", found.disabled());
            section("history.locked", found.locked());
            section("history.unlocked", found.unlocked());
            section("history.files", found.files());
            found.platform().ifPresent(platform -> detail.getChildren()
                    .add(Ui.label(platform.from() + " -> " + platform.to())));
        }
        var copy = Ui.button("history-copy", messages.get("history.copy"), "ghost",
                found == null || found.isEmpty(),
                () -> Ui.copy(markdown(messages, shown.instance() + ": " + title(point), found)));
        var restore = Ui.button("history-restore", messages.get("history.restore"), "primary", busy,
                () -> actions.restore(point.id()));
        detail.getChildren().add(new HBox(10, copy, Ui.spacer(), restore));
    }

    private void preview(Restore.Plan plan, boolean busy) {
        detail.getChildren().add(Ui.label(messages.get("history.restore.title"), "heading"));
        plan.platform().ifPresent(platform -> detail.getChildren()
                .add(Ui.notice(messages.get("history.platform", platform.to(), platform.from()), "error")));
        if (!plan.silent().isEmpty()) {
            var sites = plan.silent().stream()
                    .map(site -> site == ModRecord.Source.CURSEFORGE ? "CurseForge" : "Modrinth")
                    .collect(Collectors.joining(", "));
            detail.getChildren().add(Ui.notice(messages.get("history.silent", sites), "error"));
        }
        if (plan.steps().isEmpty()) {
            detail.getChildren().add(Ui.label(messages.get("history.nothing_to_restore"), "muted"));
        }
        section("history.install", plan.install());
        section("history.remove", plan.remove());
        section("history.enable", plan.enable());
        section("history.disable", plan.disable());
        section("history.overwrite", plan.overwrite());
        section("history.unavailable", plan.unavailable());
        var cancel = Ui.button("history-cancel", messages.get("modpacks.cancel"), "ghost", false, actions::cancel);
        var confirm = Ui.button("history-confirm", messages.get("history.confirm"), "primary",
                busy || plan.steps().isEmpty(), actions::confirm);
        detail.getChildren().add(new HBox(10, Ui.spacer(), cancel, confirm));
        // The button that asked for the preview is gone, and the focus would jump out of the history.
        cancel.requestFocus();
    }

    private void section(String key, List<String> lines) {
        if (lines.isEmpty()) {
            return;
        }
        var box = new VBox(2, Ui.label(messages.get(key), "muted", "small"));
        lines.forEach(line -> box.getChildren().add(Ui.label(line)));
        detail.getChildren().add(box);
    }

    private void save() {
        var typed = name.getText().strip();
        if (!typed.isEmpty() && !save.isDisabled()) {
            name.clear();
            actions.saveVersion(typed);
        }
    }

    private String title(History.Point point) {
        return messages.get("history.kind." + point.kind().name(), point.detail());
    }

    private String date(History.Point point) {
        return dates.format(point.at().atZone(ZoneId.systemDefault()));
    }

    private static String line(HistoryDiff.Update update) {
        return Objects.equals(update.from(), update.to())
                ? update.name()
                : update.name() + ": " + update.from() + " -> " + update.to();
    }

    static String markdown(Messages messages, String title, HistoryDiff.Changelog changes) {
        var text = new StringBuilder("## ").append(title).append('\n');
        BiConsumer<String, List<String>> section = (key, lines) -> {
            if (!lines.isEmpty()) {
                text.append("\n### ").append(messages.get(key)).append('\n');
                lines.forEach(line -> text.append("- ").append(line).append('\n'));
            }
        };
        section.accept("history.added", changes.added());
        section.accept("history.removed", changes.removed());
        section.accept("history.updated", changes.updated().stream().map(HistoryPane::line).toList());
        section.accept("history.enabled", changes.enabled());
        section.accept("history.disabled", changes.disabled());
        section.accept("history.locked", changes.locked());
        section.accept("history.unlocked", changes.unlocked());
        section.accept("history.files", changes.files());
        changes.platform().ifPresent(platform ->
                text.append('\n').append(platform.from()).append(" -> ").append(platform.to()).append('\n'));
        return text.toString();
    }
}
