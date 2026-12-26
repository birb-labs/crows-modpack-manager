package com.birblabs.crows.app.view;

import com.birblabs.crows.core.Messages;
import com.birblabs.crows.modpack.Discovery;
import com.birblabs.crows.modpack.ModRecord;
import com.birblabs.crows.modpack.ProjectRef;
import java.text.NumberFormat;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/** Results on the left; the page of the chosen one on the right. What is already installed is dimmed. */
final class SearchPane extends HBox {
    private final ModpackActions actions;
    private final RemoteImages images;
    private final ListView<Discovery.Listing> list = new ListView<>();
    private final Button more = new Button();
    private final VBox missing = new VBox(8);
    private final VBox left = new VBox(8, missing, list, more);
    private Messages messages;
    private Locale locale;
    private List<Discovery.Listing> results = List.of();
    private Map<ProjectRef, ModRecord.Source> installed = Map.of();
    private ProjectRef viewing;
    private boolean narrow;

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
        installed = installed(open);
        viewing = open.page() == null ? null : open.page().project().ref();
        narrow = page != null;
        missing.getChildren().setAll(open.missing().entrySet().stream()
                .map(site -> Ui.notice(notice(messages, site.getKey(), site.getValue()), "error"))
                .toList());
        missing.setVisible(!open.missing().isEmpty());
        missing.setManaged(!open.missing().isEmpty());
        list.setPlaceholder(Ui.label(messages.get(busy ? "modpacks.loading" : "modpacks.no_results"), "muted"));
        if (!results.equals(open.results())) {
            // Asking for more keeps the place; a new search starts at the top.
            var appended = !results.isEmpty() && open.results().size() >= results.size()
                    && shown(open.results().subList(0, results.size())).equals(shown(results));
            results = open.results();
            list.getItems().setAll(results);
            if (!appended) {
                list.scrollTo(0);
            }
        }
        list.refresh();
        more.setVisible(open.further());
        more.setManaged(open.further());
        more.setText(messages.get("modpacks.more").toUpperCase(locale));
        more.setDisable(busy);
        var columns = page == null ? List.of(left) : List.of(left, page);
        if (!getChildren().equals(columns)) {
            getChildren().setAll(columns);
        }
    }

    static String notice(Messages messages, String site, String code) {
        var source = site.equals("curseforge") ? ModRecord.Source.CURSEFORGE : ModRecord.Source.MODRINTH;
        if (source == ModRecord.Source.CURSEFORGE && code.equals("unauthorized")) {
            return messages.get("modpacks.missing.curseforge");
        }
        return code.equals("curseforge_unavailable")
                ? messages.get("error." + code)
                : messages.get("modpacks.no_answer", Badges.name(source)) + " " + messages.get("error." + code);
    }

    static List<ModRecord.Source> badges(Discovery.Listing entry) {
        return Stream.concat(Stream.of(entry.shown().source()), entry.other().map(ProjectRef::source).stream())
                .sorted()
                .toList();
    }

    // Each project the instance has, with the site it was installed from.
    private static Map<ProjectRef, ModRecord.Source> installed(ModpacksState.Open open) {
        var found = new HashMap<ProjectRef, ModRecord.Source>();
        open.installed().forEach(item -> item.record().ifPresent(record -> {
            found.put(record.ref(), record.source());
            var twin = open.twins().get(item.file());
            if (twin != null) {
                found.put(twin, record.source());
            }
        }));
        return found;
    }

    void imagesArrived() {
        list.refresh();
    }

    private static List<ProjectRef> shown(List<Discovery.Listing> entries) {
        return entries.stream().map(entry -> entry.shown().ref()).toList();
    }

    private void choose(Discovery.Listing entry) {
        if (entry != null) {
            actions.view(entry.shown().ref(), entry.other());
        }
    }

    private final class Row extends ListCell<Discovery.Listing> {
        Row() {
            setPrefWidth(0);
            setOnMouseClicked(event -> choose(getItem()));
        }

        @Override
        protected void updateItem(Discovery.Listing entry, boolean empty) {
            super.updateItem(entry, empty);
            setText(null);
            getStyleClass().remove("viewing");
            if (empty || entry == null) {
                setGraphic(null);
                return;
            }
            var project = entry.shown();
            var refs = Stream.concat(Stream.of(project.ref()), entry.other().stream()).toList();
            var from = refs.stream().map(installed::get).filter(Objects::nonNull).findFirst();
            var present = from.isPresent();
            // Beside the name, the badges would leave no room for it in the narrow list.
            var sites = new HBox(8);
            sites.setAlignment(Pos.CENTER_LEFT);
            sites.getChildren().addAll(Badges.of(badges(entry)));
            var name = new Label(project.title());
            Pane title = narrow ? new VBox(2, name, sites) : new HBox(8, name, sites);
            if (title instanceof HBox line) {
                line.setAlignment(Pos.CENTER_LEFT);
            }
            var summary = new Label(project.description());
            summary.getStyleClass().addAll("muted", "small");
            var numbers = new Label(messages.get("modpacks.downloads",
                    NumberFormat.getIntegerInstance(locale).format(project.downloads()))
                    + from.map(source -> " | " + (entry.other().isPresent()
                                    ? messages.get("modpacks.installed_from", Badges.name(source))
                                    : messages.get("modpacks.installed_already")))
                            .orElse(""));
            numbers.getStyleClass().addAll("muted", "small");
            var text = new VBox(title, summary, numbers);
            text.setMinWidth(0);
            HBox.setHgrow(text, Priority.ALWAYS);
            var row = new HBox(12, Pictures.tile(project.title(), images.get(project.iconUrl()), 36), text);
            row.setAlignment(Pos.CENTER_LEFT);
            row.setOpacity(present ? 0.45 : 1);
            if (refs.contains(viewing)) {
                getStyleClass().add("viewing");
            }
            setGraphic(row);
        }
    }
}
