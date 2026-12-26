package com.birblabs.crows.app.view;

import com.birblabs.crows.core.Messages;
import com.birblabs.crows.modpack.ModRecord;
import com.birblabs.crows.modpack.Project;
import java.text.NumberFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/** Results on the left; the page of the chosen one on the right. What is already installed is dimmed. */
final class SearchPane extends HBox {
    private static final int PAGE = 20;

    private final ModpackActions actions;
    private final RemoteImages images;
    private final ListView<Project> list = new ListView<>();
    private final Button more = new Button();
    private final VBox left = new VBox(8, list, more);
    private Messages messages;
    private Locale locale;
    private List<Project> results = List.of();
    private Set<String> installed = Set.of();
    private String viewing = "";

    SearchPane(ModpackActions actions, RemoteImages images) {
        super(14);
        this.actions = actions;
        this.images = images;
        list.setId("search-results");
        list.setCellFactory(view -> new Row());
        list.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.ENTER) {
                choose(list.getSelectionModel().getSelectedItem());
            }
        });
        more.setId("search-more");
        more.getStyleClass().add("ghost");
        more.setOnAction(event -> actions.more());
        VBox.setVgrow(list, Priority.ALWAYS);
        left.setPrefWidth(1);
        left.setMinWidth(260);
        HBox.setHgrow(left, Priority.ALWAYS);
        getChildren().add(left);
    }

    void update(Messages messages, Locale locale, ModpacksState.Open open, boolean busy, ModPage page) {
        this.messages = messages;
        this.locale = locale;
        installed = open.installed().stream()
                .flatMap(item -> item.record().stream())
                .filter(record -> record.source() == ModRecord.Source.MODRINTH)
                .map(ModRecord::projectId)
                .collect(Collectors.toSet());
        viewing = open.page() == null ? "" : open.page().project().id();
        list.setPlaceholder(Ui.label(messages.get(busy ? "modpacks.loading" : "modpacks.no_results"), "muted"));
        if (!results.equals(open.results())) {
            // Asking for more keeps the place; a new search starts at the top.
            var appended = !results.isEmpty() && open.results().size() > results.size()
                    && open.results().subList(0, results.size()).equals(results);
            results = open.results();
            list.getItems().setAll(results);
            if (!appended) {
                list.scrollTo(0);
            }
        }
        list.refresh();
        var further = !results.isEmpty() && results.size() % PAGE == 0;
        more.setVisible(further);
        more.setManaged(further);
        more.setText(messages.get("modpacks.more").toUpperCase(locale));
        more.setDisable(busy);
        var shown = page == null ? List.of(left) : List.of(left, page);
        if (!getChildren().equals(shown)) {
            getChildren().setAll(shown);
        }
    }

    void imagesArrived() {
        list.refresh();
    }

    private void choose(Project project) {
        if (project != null) {
            actions.view(project.id());
        }
    }

    private final class Row extends ListCell<Project> {
        Row() {
            setPrefWidth(0);
            setOnMouseClicked(event -> choose(getItem()));
        }

        @Override
        protected void updateItem(Project project, boolean empty) {
            super.updateItem(project, empty);
            setText(null);
            getStyleClass().remove("viewing");
            if (empty || project == null) {
                setGraphic(null);
                return;
            }
            var title = new Label(project.title());
            var summary = new Label(project.description());
            summary.getStyleClass().addAll("muted", "small");
            var numbers = new Label(messages.get("modpacks.downloads",
                    NumberFormat.getIntegerInstance(locale).format(project.downloads()))
                    + (installed.contains(project.id())
                            ? " | " + messages.get("modpacks.installed_already")
                            : ""));
            numbers.getStyleClass().addAll("muted", "small");
            var text = new VBox(title, summary, numbers);
            text.setMinWidth(0);
            HBox.setHgrow(text, Priority.ALWAYS);
            var row = new HBox(12, Pictures.tile(project.title(), images.get(project.iconUrl()), 36), text);
            row.setAlignment(Pos.CENTER_LEFT);
            row.setOpacity(installed.contains(project.id()) ? 0.45 : 1);
            if (project.id().equals(viewing)) {
                getStyleClass().add("viewing");
            }
            setGraphic(row);
        }
    }
}
