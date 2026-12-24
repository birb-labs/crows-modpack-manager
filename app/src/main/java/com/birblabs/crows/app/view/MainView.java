package com.birblabs.crows.app.view;

import java.util.List;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ScrollPane;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

public final class MainView extends BorderPane {
    private static final List<String> PRISM =
            List.of("#df6277", "#fb9168", "#f3db6c", "#99cd61", "#7ab392", "#4b7cbc", "#6f488c");

    public MainView(ViewState state, ViewActions actions) {
        setTop(new VBox(header(state, actions), strip()));
        var page = state.tab() == Tab.HOME ? new HomePage(state, actions) : new SettingsPage(state, actions);
        page.getStyleClass().add("card");
        page.setMaxWidth(720);
        page.setMaxHeight(Region.USE_PREF_SIZE);
        var centered = new StackPane(page);
        centered.getStyleClass().add("page");
        centered.setAlignment(Pos.TOP_CENTER);
        var scroll = new ScrollPane(centered);
        scroll.setFitToWidth(true);
        setCenter(scroll);
        var footer = new HBox(Ui.label(state.messages().get("footer.blocked"), "muted"), Ui.spacer(),
                Ui.label("Birb Labs", "muted"));
        footer.getStyleClass().add("footer");
        setBottom(footer);
    }

    private static HBox header(ViewState state, ViewActions actions) {
        var logo = new ImageView(new Image(MainView.class.getResource("/com/birblabs/crows/app/icon.png").toExternalForm()));
        logo.setFitWidth(40);
        logo.setFitHeight(40);
        var header = new HBox(logo, Ui.label("CROW'S MODPACK MANAGER", "brand"), Ui.spacer(),
                nav(state, actions, Tab.HOME, "nav.home"), nav(state, actions, Tab.SETTINGS, "nav.settings"));
        header.getStyleClass().add("header");
        return header;
    }

    private static Button nav(ViewState state, ViewActions actions, Tab tab, String key) {
        var button = new Button(state.messages().get(key).toUpperCase(state.settings().language().locale()));
        button.setId("nav-" + tab.name());
        button.getStyleClass().add("nav");
        if (state.tab() == tab) {
            button.getStyleClass().add("selected");
        }
        button.setOnAction(event -> actions.select(tab));
        button.setMaxHeight(Double.MAX_VALUE);
        return button;
    }

    private static HBox strip() {
        var strip = new HBox();
        for (var color : PRISM) {
            var band = new Region();
            band.setStyle("-fx-background-color: " + color + ";");
            band.setMinHeight(4);
            HBox.setHgrow(band, Priority.ALWAYS);
            band.setPrefWidth(1);
            strip.getChildren().add(band);
        }
        return strip;
    }
}
