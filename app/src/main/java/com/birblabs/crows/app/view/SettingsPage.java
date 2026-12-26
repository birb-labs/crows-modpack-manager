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
import javafx.scene.control.Button;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

final class SettingsPage extends VBox {
    SettingsPage(ViewState state, ViewActions actions, AccountActions account) {
        var messages = state.messages();
        var settings = state.settings();
        var locale = settings.language().locale();

        var language = new SegmentedControl<>("language", List.of(Language.values()), settings.language(),
                Language::tag, value -> actions.apply(new Settings(value, settings.theme(), settings.channel(),
                        settings.autoUpdate(), settings.notifications(), settings.provider())));
        var theme = new SegmentedControl<>("theme", List.of(Theme.values()), settings.theme(),
                value -> messages.get("theme." + value.name().toLowerCase(Locale.ROOT)),
                value -> actions.apply(new Settings(settings.language(), value, settings.channel(),
                        settings.autoUpdate(), settings.notifications(), settings.provider())));
        var channel = new SegmentedControl<>("channel", List.of(Channel.values()), settings.channel(),
                value -> messages.get("channel." + value.id()),
                value -> actions.apply(new Settings(settings.language(), settings.theme(), value,
                        settings.autoUpdate(), settings.notifications(), settings.provider())));
        var provider = new SegmentedControl<>("provider", List.of(Provider.values()), settings.provider(),
                value -> value == Provider.CURSEFORGE ? "CurseForge" : "Modrinth",
                value -> actions.apply(new Settings(settings.language(), settings.theme(), settings.channel(),
                        settings.autoUpdate(), settings.notifications(), value)));
        var automatic = new ToggleSwitch("auto-update", messages.get("settings.autoUpdate"), settings.autoUpdate(),
                value -> actions.apply(new Settings(settings.language(), settings.theme(), settings.channel(),
                        value, settings.notifications(), settings.provider())));
        var notifications = new ToggleSwitch("notifications", messages.get("settings.notifications"),
                settings.notifications(), value -> actions.apply(new Settings(settings.language(), settings.theme(),
                        settings.channel(), settings.autoUpdate(), value, settings.provider())));

        var check = new Button(messages.get("settings.checkNow").toUpperCase(locale));
        check.setId("check-now");
        check.getStyleClass().add("ghost");
        check.setDisable(state.busy());
        check.setOnAction(event -> actions.checkNow());
        var status = state.notice().map(notice -> messages.get(notice.key(), notice.argument()))
                .orElse(state.lastChecked() == null ? "" : messages.get("settings.lastChecked", state.lastChecked()));
        var statusLabel = Ui.label(status, "muted");
        statusLabel.setMaxWidth(440);

        getChildren().addAll(
                Ui.label(messages.get("nav.settings").toUpperCase(locale), "heading"),
                row(messages.get("settings.language"), null, language),
                row(messages.get("settings.theme"), null, theme),
                row(messages.get("settings.channel"),
                        messages.get("channel." + settings.channel().id() + ".hint"), channel),
                row(messages.get("settings.provider"), messages.get("settings.provider.hint"), provider),
                row(messages.get("settings.autoUpdate"), messages.get("settings.autoUpdate.hint"), automatic),
                row(messages.get("settings.notifications"), messages.get("settings.notifications.hint"), notifications),
                row(messages.get("settings.server"), messages.get("settings.server.hint"), server(state, account)),
                Ui.line(statusLabel, check));
    }

    private static HBox server(ViewState state, AccountActions account) {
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
