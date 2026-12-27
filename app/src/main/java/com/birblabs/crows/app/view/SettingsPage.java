package com.birblabs.crows.app.view;

import com.birblabs.crows.core.Channel;
import com.birblabs.crows.core.Language;
import com.birblabs.crows.core.Provider;
import com.birblabs.crows.core.Settings;
import com.birblabs.crows.core.Theme;
import java.util.List;
import java.util.Locale;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

final class SettingsPage extends VBox {
    private enum Section {
        APPEARANCE, CONTENT, UPDATES, GENERAL
    }

    private final ViewState state;
    private final ViewActions actions;
    private final AccountActions account;

    SettingsPage(ViewState state, ViewActions actions, AccountActions account) {
        this.state = state;
        this.actions = actions;
        this.account = account;
        getChildren().add(Ui.label(state.upper("nav.settings"), "heading"));
        getChildren().add(new Tabs<>("settings-tab", List.of(Section.values()), state.drafts(),
                section -> state.messages().get("settings.tab." + section.name().toLowerCase(Locale.ROOT)),
                section -> switch (section) {
                    case APPEARANCE -> appearance();
                    case CONTENT -> content();
                    case UPDATES -> updates();
                    case GENERAL -> general();
                }));
    }

    private VBox appearance() {
        var messages = state.messages();
        var settings = state.settings();
        var theme = SegmentedControl.icons("theme", List.of(Theme.values()), settings.theme(),
                value -> messages.get("theme." + value.name().toLowerCase(Locale.ROOT)),
                value -> switch (value) {
                    case SYSTEM -> Icon.MONITOR;
                    case DARK -> Icon.MOON;
                    case LIGHT -> Icon.SUN;
                },
                value -> actions.apply(new Settings(settings.language(), value, settings.channel(),
                        settings.autoUpdate(), settings.notifications(), settings.provider(), settings.photos())));
        var language = new SegmentedControl<>("language", List.of(Language.values()), settings.language(),
                Language::tag, value -> actions.apply(new Settings(value, settings.theme(), settings.channel(),
                        settings.autoUpdate(), settings.notifications(), settings.provider(), settings.photos())));
        return new VBox(row(messages.get("settings.theme"), null, theme),
                row(messages.get("settings.language"), null, language));
    }

    private VBox content() {
        var messages = state.messages();
        var settings = state.settings();
        var provider = SegmentedControl.icons("provider", List.of(Provider.values()), settings.provider(),
                value -> value == Provider.CURSEFORGE ? "CurseForge" : "Modrinth",
                value -> value == Provider.CURSEFORGE ? Icon.CURSEFORGE : Icon.MODRINTH,
                value -> actions.apply(new Settings(settings.language(), settings.theme(), settings.channel(),
                        settings.autoUpdate(), settings.notifications(), value, settings.photos())));
        var photos = SegmentedControl.icons("photos", List.of(Provider.values()), settings.photos(),
                value -> value == Provider.CURSEFORGE ? "CurseForge" : "Modrinth",
                value -> value == Provider.CURSEFORGE ? Icon.CURSEFORGE : Icon.MODRINTH,
                value -> actions.apply(new Settings(settings.language(), settings.theme(), settings.channel(),
                        settings.autoUpdate(), settings.notifications(), settings.provider(), value)));
        return new VBox(row(messages.get("settings.provider"), messages.get("settings.provider.hint"), provider),
                row(messages.get("settings.photos"), messages.get("settings.photos.hint"), photos));
    }

    private VBox updates() {
        var messages = state.messages();
        var settings = state.settings();
        var channel = new SegmentedControl<>("channel", List.of(Channel.values()), settings.channel(),
                value -> messages.get("channel." + value.id()),
                value -> actions.apply(new Settings(settings.language(), settings.theme(), value,
                        settings.autoUpdate(), settings.notifications(), settings.provider(), settings.photos())));
        var automatic = new ToggleSwitch("auto-update", messages.get("settings.autoUpdate"), settings.autoUpdate(),
                value -> actions.apply(new Settings(settings.language(), settings.theme(), settings.channel(),
                        value, settings.notifications(), settings.provider(), settings.photos())));
        var check = Ui.icon("check-now", Icon.REFRESH, messages.get("settings.checkNow"), "ghost", state.busy(),
                actions::checkNow);
        var status = state.notice().map(notice -> messages.get(notice.key(), notice.argument()))
                .orElse(state.lastChecked() == null ? "" : messages.get("settings.lastChecked", state.lastChecked()));
        var statusLabel = Ui.label(status, "muted");
        statusLabel.setMaxWidth(440);
        return new VBox(
                row(messages.get("settings.channel"),
                        messages.get("channel." + settings.channel().id() + ".hint"), channel),
                row(messages.get("settings.autoUpdate"), messages.get("settings.autoUpdate.hint"), automatic),
                Ui.line(statusLabel, check));
    }

    private VBox general() {
        var messages = state.messages();
        var settings = state.settings();
        var notifications = new ToggleSwitch("notifications", messages.get("settings.notifications"),
                settings.notifications(), value -> actions.apply(new Settings(settings.language(), settings.theme(),
                        settings.channel(), settings.autoUpdate(), value, settings.provider(), settings.photos())));
        return new VBox(
                row(messages.get("settings.notifications"), messages.get("settings.notifications.hint"), notifications),
                row(messages.get("settings.server"), messages.get("settings.server.hint"), server()));
    }

    private HBox server() {
        if (state.drafts().get("server").isEmpty()) {
            state.drafts().set("server", state.account().server().toString());
        }
        var field = Ui.field("server", state.drafts(), state.account().server().toString());
        field.setPrefColumnCount(22);
        field.setOnAction(event -> account.changeServer(field.getText()));
        var row = new HBox(8, field, Ui.button("save-server", state.upper("settings.server.save"), "ghost",
                state.account().busy(), () -> account.changeServer(field.getText())));
        row.setAlignment(Pos.CENTER_RIGHT);
        return row;
    }

    private static HBox row(String title, String hint, Node control) {
        return Ui.line(Ui.titled(title, hint), control);
    }
}
