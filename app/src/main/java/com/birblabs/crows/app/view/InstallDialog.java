package com.birblabs.crows.app.view;

import com.birblabs.crows.core.Messages;
import com.birblabs.crows.modpack.ContentKind;
import com.birblabs.crows.modpack.InstallPlan;
import com.birblabs.crows.modpack.Loader;
import com.birblabs.crows.modpack.ModRecord;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Collectors;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

/** The whole list of what will change, shown before anything is downloaded. */
final class InstallDialog extends VBox {
    private final ModpackActions actions;

    InstallDialog(ModpackActions actions) {
        this.actions = actions;
        getStyleClass().add("dialog");
    }

    void update(Messages messages, Locale locale, InstallPlan plan, Optional<Loader> loader, boolean busy) {
        var items = new VBox();
        for (var item : plan.items()) {
            var number = item.version().number();
            var action = switch (item.action()) {
                case INSTALL -> messages.get("modpacks.action.INSTALL", number);
                case REPLACE -> messages.get("modpacks.action.REPLACE",
                        item.current().flatMap(current -> current.record()).map(ModRecord::versionNumber).orElse(""),
                        number);
                case ENABLE -> messages.get("modpacks.action.ENABLE");
            };
            var row = new VBox(Ui.label(item.project().title()), Ui.label(action, "muted", "small"));
            row.getStyleClass().add("row");
            items.getChildren().add(row);
        }
        var scroll = new ScrollPane(items);
        scroll.setFitToWidth(true);
        scroll.setMaxHeight(300);

        var cancel = Ui.button("install-cancel", messages.get("modpacks.cancel").toUpperCase(locale), "ghost", false,
                actions::cancel);
        var confirm = Ui.button("install-confirm", messages.get("modpacks.install").toUpperCase(locale), "primary",
                busy || plan.items().isEmpty(), actions::confirm);
        var buttons = new HBox(10, Ui.spacer(), cancel, confirm);

        var title = plan.items().isEmpty()
                ? messages.get("modpacks.nothing_to_install")
                : messages.count("modpacks.confirm_title", plan.items().size());
        getChildren().setAll(Ui.label(title, "heading"), scroll);
        note(messages, "modpacks.optional", plan.optional());
        note(messages, "modpacks.conflicts", plan.conflicts(), "error");
        note(messages, "modpacks.foreign_loader", loader.map(own -> foreign(plan, own)).orElse(List.of()), "error");
        note(messages, "modpacks.unavailable", plan.unavailable(), "error");
        note(messages, "modpacks.unchecked", plan.unchecked(), "error");
        note(messages, "modpacks.unrecognised", plan.unrecognised(), "error");
        note(messages, "modpacks.duplicates", plan.duplicates(), "error");
        note(messages, "modpacks.elsewhere", plan.elsewhere());
        getChildren().add(buttons);
    }

    private static List<String> foreign(InstallPlan plan, Loader own) {
        return plan.items().stream()
                .filter(item -> VersionDialog.filtered(List.of(item.version()), ContentKind.MOD, "", own).isEmpty())
                .map(item -> item.project().title() + item.version().loaders().stream()
                        .map(VersionDialog::name)
                        .collect(Collectors.joining(", ", " (", ")")))
                .toList();
    }

    private void note(Messages messages, String key, List<String> names, String... styles) {
        if (!names.isEmpty()) {
            getChildren().add(Ui.notice(messages.get(key, String.join(", ", names)), styles));
        }
    }
}
