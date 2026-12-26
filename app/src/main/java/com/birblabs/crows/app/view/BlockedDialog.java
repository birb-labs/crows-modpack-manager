package com.birblabs.crows.app.view;

import com.birblabs.crows.core.Messages;
import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.util.Duration;

/** The files the user has to download from the site; the downloads folder is watched while this is on screen. */
final class BlockedDialog extends VBox {
    private final ModpackActions actions;
    private final Consumer<URI> openLink;
    private final Timeline watch;
    private List<ModpacksState.Waiting> shown;
    private Locale locale;

    BlockedDialog(ModpackActions actions, Consumer<URI> openLink) {
        this.actions = actions;
        this.openLink = openLink;
        getStyleClass().add("dialog");
        watch = new Timeline(new KeyFrame(Duration.seconds(1), event -> actions.scanDownloads()));
        watch.setCycleCount(Animation.INDEFINITE);
        sceneProperty().addListener((observable, before, scene) -> {
            if (scene == null) {
                watch.stop();
            } else {
                watch.play();
            }
        });
    }

    static Optional<String> address(ModpacksState.Waiting waiting) {
        return Optional.ofNullable(waiting.item().project().links().get("website"))
                .map(site -> site.replaceAll("/+$", "") + "/download/" + waiting.item().version().id());
    }

    void update(Messages messages, Locale locale, List<ModpacksState.Waiting> waiting) {
        // Rebuilt only on change, so a focused button is not lost to the scan every second.
        if (waiting.equals(shown) && locale.equals(this.locale)) {
            return;
        }
        shown = waiting;
        this.locale = locale;
        var rows = new VBox();
        for (var file : waiting) {
            var name = file.item().version().file().filename();
            var text = new VBox(Ui.label(file.item().project().title()), Ui.label(file.found().isPresent()
                    ? messages.get("modpacks.blocked.found")
                    : messages.get("modpacks.blocked.waiting", name), "muted", "small"));
            text.setMinWidth(0);
            HBox.setHgrow(text, Priority.ALWAYS);
            var row = new HBox(10, text);
            row.getStyleClass().add("row");
            address(file).filter(url -> file.found().isEmpty()).ifPresent(url -> row.getChildren().add(
                    Ui.icon(null, Icon.PAGE, messages.get("modpacks.blocked.open"), "ghost", false,
                            () -> open(url))));
            rows.getChildren().add(row);
        }
        var scroll = new ScrollPane(rows);
        scroll.setFitToWidth(true);
        scroll.setMaxHeight(300);
        var choose = Ui.button("blocked-choose", messages.get("modpacks.blocked.choose").toUpperCase(locale), "ghost",
                false, this::choose);
        var cancel = Ui.button("blocked-cancel", messages.get("modpacks.cancel").toUpperCase(locale), "ghost", false,
                actions::cancel);
        getChildren().setAll(Ui.label(messages.get("modpacks.blocked.title"), "heading"),
                Ui.label(messages.get("modpacks.blocked.hint"), "muted"), scroll,
                new HBox(10, choose, Ui.spacer(), cancel));
    }

    private void choose() {
        var file = new FileChooser().showOpenDialog(getScene().getWindow());
        if (file != null) {
            actions.supply(file.toPath());
        }
    }

    private void open(String url) {
        try {
            var uri = URI.create(url);
            if ("https".equals(uri.getScheme())) {
                openLink.accept(uri);
            }
        } catch (IllegalArgumentException e) {
            // Not an address a browser could take.
        }
    }
}
