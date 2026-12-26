package com.birblabs.crows.app.view;

import com.birblabs.crows.account.Session;
import java.util.List;
import java.util.Locale;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

final class Sidebar extends VBox {
    private final ViewState state;
    private final boolean open;

    Sidebar(ViewState state, ViewActions actions, AccountActions account) {
        this.state = state;
        this.open = state.prefs().sidebarOpen();
        getStyleClass().add("side");
        if (open) {
            getStyleClass().add("wide");
        }
        var toggle = item("nav-toggle", Icon.MENU.node(20), "Crow's", state.messages().get("nav.menu"));
        toggle.setOnAction(event -> actions.prefs(state.prefs().withSidebar(!open)));
        getChildren().add(toggle);
        var tabs = Tab.visible(state.account().session());
        for (var tab : top(tabs)) {
            getChildren().add(nav(actions, tab));
        }
        var space = new Region();
        VBox.setVgrow(space, Priority.ALWAYS);
        getChildren().add(space);
        if (state.account().session() instanceof Session.Guest) {
            var label = state.messages().get("header.signIn");
            var signIn = item("header-sign-in", Icon.SIGN_IN.node(20), label, label);
            signIn.setDisable(state.account().busy());
            signIn.setOnAction(event -> account.signIn(state.settings().language().tag()));
            getChildren().add(signIn);
        }
        for (var tab : bottom(tabs)) {
            getChildren().add(nav(actions, tab));
        }
    }

    static List<Tab> top(List<Tab> visible) {
        return visible.stream().filter(tab -> tab != Tab.PROFILE && tab != Tab.SETTINGS).toList();
    }

    static List<Tab> bottom(List<Tab> visible) {
        return visible.stream().filter(tab -> tab == Tab.PROFILE || tab == Tab.SETTINGS).toList();
    }

    private Button nav(ViewActions actions, Tab tab) {
        var name = state.messages().get("nav." + tab.name().toLowerCase(Locale.ROOT));
        var button = item("nav-" + tab.name(), graphic(tab), name, name);
        if (tab == Tab.PROFILE && state.account().session() instanceof Session.SignedIn(var me, var offline)) {
            button.setText(open ? me.username() : "");
        }
        if (state.tab() == tab) {
            button.getStyleClass().add("selected");
        }
        button.setOnAction(event -> actions.select(tab));
        return button;
    }

    private Node graphic(Tab tab) {
        if (tab == Tab.PROFILE && state.account().session() instanceof Session.SignedIn(var me, var offline)) {
            return Ui.avatar(me.username(), state.account().photos().get(me.id()), 22);
        }
        var icon = switch (tab) {
            case HOME -> Icon.HOME;
            case MODPACKS -> Icon.BOX;
            case FRIENDS -> Icon.USERS;
            case PROFILE -> Icon.EYE;
            case USERS -> Icon.SHIELD;
            case SETTINGS -> Icon.GEAR;
        };
        var pending = tab == Tab.FRIENDS ? pending() : 0;
        if (pending == 0) {
            return icon.node(20);
        }
        var count = Ui.label(Integer.toString(pending), "badge");
        count.setId("nav-pending");
        count.setTranslateX(9);
        count.setTranslateY(-8);
        count.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        var stack = new StackPane(icon.node(20), count);
        StackPane.setAlignment(count, Pos.TOP_RIGHT);
        stack.setMaxSize(20, 20);
        return stack;
    }

    private int pending() {
        if (!(state.account().session() instanceof Session.SignedIn(var me, var offline))) {
            return 0;
        }
        return state.account().friends() == null ? me.pendingRequests() : state.account().friends().incoming().size();
    }

    private Button item(String id, Node graphic, String text, String name) {
        var button = new Button(open ? text : "");
        button.setId(id);
        button.getStyleClass().add("nav");
        button.setGraphic(graphic);
        button.setAccessibleText(name);
        if (!open) {
            button.setTooltip(Ui.tip(name));
        }
        button.setMaxWidth(Double.MAX_VALUE);
        return button;
    }
}
