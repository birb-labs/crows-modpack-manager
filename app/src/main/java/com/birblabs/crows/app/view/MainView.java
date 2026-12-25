package com.birblabs.crows.app.view;

import com.birblabs.crows.account.Session;
import java.util.List;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ContentDisplay;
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

    public MainView(ViewState state, ViewActions actions, AccountActions account) {
        var entry = state.account().session() instanceof Session.SignedOut || state.account().waitingBrowser();
        var footer = new HBox(Ui.label(state.messages().get("footer.blocked"), "muted"), Ui.spacer(),
                Ui.label("Birb Labs", "muted"));
        footer.getStyleClass().add("footer");
        if (entry) {
            setCenter(scroll(new EntryView(state, account)));
            setBottom(new VBox(strip(), footer));
            return;
        }
        setTop(new VBox(header(state, actions, account), strip()));
        var page = page(state, actions, account);
        page.getStyleClass().add("card");
        page.setMaxWidth(720);
        page.setMaxHeight(Region.USE_PREF_SIZE);
        if (state.account().messageKey() != null) {
            page.getChildren().add(0, Ui.notice(Ui.message(state), "error"));
        }
        var centered = new StackPane(page);
        centered.getStyleClass().add("page");
        centered.setAlignment(Pos.TOP_CENTER);
        setCenter(scroll(centered));
        setBottom(footer);
    }

    static ImageView logo(int size) {
        var logo = new ImageView(new Image(MainView.class.getResource("/com/birblabs/crows/app/icon.png").toExternalForm()));
        logo.setFitWidth(size);
        logo.setFitHeight(size);
        return logo;
    }

    private static ScrollPane scroll(Region content) {
        var scroll = new ScrollPane(content);
        scroll.setFitToWidth(true);
        return scroll;
    }

    private static VBox page(ViewState state, ViewActions actions, AccountActions account) {
        return switch (state.tab()) {
            case HOME -> new HomePage(state, actions);
            case SETTINGS -> new SettingsPage(state, actions, account);
            case FRIENDS, PROFILE, USERS -> new VBox(Ui.label(state.upper(key(state.tab())), "heading"));
        };
    }

    private static String key(Tab tab) {
        return "nav." + tab.name().toLowerCase(java.util.Locale.ROOT);
    }

    private static HBox header(ViewState state, ViewActions actions, AccountActions account) {
        var header = new HBox(logo(40), Ui.label("CROW'S MODPACK MANAGER", "brand"), Ui.spacer());
        header.getStyleClass().add("header");
        if (state.account().session() instanceof Session.Guest) {
            header.getChildren().add(Ui.button("header-sign-in", state.upper("header.signIn"), "primary",
                    state.account().busy(), () -> account.signIn(state.settings().language().tag())));
        }
        for (var tab : Tab.visible(state.account().session())) {
            header.getChildren().add(nav(state, actions, tab));
        }
        return header;
    }

    private static Button nav(ViewState state, ViewActions actions, Tab tab) {
        var button = new Button(state.upper(key(tab)));
        button.setId("nav-" + tab.name());
        button.getStyleClass().add("nav");
        if (state.tab() == tab) {
            button.getStyleClass().add("selected");
        }
        if (tab == Tab.FRIENDS && state.account().session() instanceof Session.SignedIn signedIn) {
            var pending = state.account().friends() == null
                    ? signedIn.account().pendingRequests()
                    : state.account().friends().incoming().size();
            if (pending > 0) {
                button.setGraphic(Ui.label(Integer.toString(pending), "badge"));
                button.setContentDisplay(ContentDisplay.RIGHT);
            }
        }
        button.setOnAction(event -> actions.select(tab));
        button.setMaxHeight(Double.MAX_VALUE);
        button.setMinWidth(Region.USE_PREF_SIZE);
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
