package com.birblabs.crows.app.view;

import com.birblabs.crows.account.Session;
import java.util.List;
import javafx.geometry.Pos;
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

    public MainView(ViewState state, ViewActions actions, AccountActions account, ModpacksView modpacks) {
        var entry = state.account().session() instanceof Session.SignedOut || state.account().waitingBrowser();
        var footer = new HBox(Ui.label(state.messages().get("footer.blocked"), "muted"), Ui.spacer(),
                Ui.label("Birb Labs", "muted"));
        footer.getStyleClass().add("footer");
        if (entry) {
            setCenter(scroll(new EntryView(state, account)));
            setBottom(new VBox(strip(), footer));
            return;
        }
        setTop(strip());
        setLeft(new Sidebar(state, actions, account));
        if (state.tab() == Tab.MODPACKS && !gated(state.account(), state.tab())) {
            var body = new VBox(modpacks);
            VBox.setVgrow(modpacks, Priority.ALWAYS);
            if (state.account().messageKey() != null) {
                body.getChildren().addFirst(Ui.notice(Ui.message(state), "error"));
            }
            setCenter(body);
            setBottom(footer);
            return;
        }
        var content = new VBox(16);
        content.setMaxHeight(Region.USE_PREF_SIZE);
        if (state.account().messageKey() != null) {
            content.getChildren().add(Ui.notice(Ui.message(state), "error"));
        }
        content.getChildren().add(page(state, actions, account, content));
        var centered = new StackPane(content);
        centered.getStyleClass().add("page");
        centered.setAlignment(Pos.TOP_CENTER);
        var scroll = scroll(centered);
        scroll.setId("content");
        setCenter(scroll);
        setBottom(footer);
    }

    /** Whether the tab waits behind the setup of two-step verification; playing and settings never do. */
    static boolean gated(AccountState account, Tab tab) {
        return tab != Tab.HOME && tab != Tab.SETTINGS
                && account.session() instanceof Session.SignedIn(var signed, var offline) && signed.mfaRequired()
                && (signed.mustEnroll() || !account.recoveryCodes().isEmpty());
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

    private static Region page(ViewState state, ViewActions actions, AccountActions account, VBox content) {
        content.setMaxWidth(720);
        if (gated(state.account(), state.tab())) {
            return card(new EnrollPage(state, account));
        }
        return switch (state.tab()) {
            case HOME -> card(new HomePage(state, actions));
            case MODPACKS -> throw new IllegalStateException("The tab is placed without a page");
            case SETTINGS -> card(new SettingsPage(state, actions, account));
            case PROFILE -> {
                if (state.account().session() instanceof Session.SignedIn(var signed, var offline) && offline) {
                    content.getChildren().add(Ui.notice(state.messages().get("profile.offline"), "error"));
                }
                yield card(new ProfilePage(state, account));
            }
            case FRIENDS -> {
                content.setMaxWidth(1100);
                var side = state.account().viewing() == null
                        ? FriendsPage.side(state, account)
                        : new PersonView(state, account);
                yield columns(card(new FriendsPage(state, account)), card(side));
            }
            case USERS -> {
                content.setMaxWidth(1100);
                yield card(new UsersPage(state, account));
            }
        };
    }

    private static VBox card(VBox card) {
        card.getStyleClass().add("card");
        return card;
    }

    private static HBox columns(VBox left, VBox right) {
        for (var column : List.of(left, right)) {
            column.setPrefWidth(1);
            column.setMaxHeight(Region.USE_PREF_SIZE);
            HBox.setHgrow(column, Priority.ALWAYS);
        }
        var columns = new HBox(16, left, right);
        columns.setFillHeight(false);
        return columns;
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
