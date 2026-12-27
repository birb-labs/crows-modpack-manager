package com.birblabs.crows.app.view;

import com.birblabs.crows.core.Messages;
import com.birblabs.crows.modpack.Checkup;
import com.birblabs.crows.modpack.Installed;
import java.net.URI;
import java.nio.file.Path;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextArea;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/** What the check of an instance found, each finding with what can be done about it. */
final class CheckPane extends VBox {
    private record Shown(ModpacksState.Check check, List<Installed> installed, Locale locale, boolean busy) {}

    private final ModpackActions actions;
    private final Consumer<String> search;
    private final Consumer<URI> open;
    private static final int CAUSES = 10;

    private final Label heading = Ui.label("", "heading");
    private final Button again = new Button();
    private final Button close = new Button();
    private final VBox found = new VBox(12);
    private Shown shown;
    private Messages messages;
    private Path everyCauseOf;

    CheckPane(ModpackActions actions, Consumer<String> search, Consumer<URI> open) {
        this.actions = actions;
        this.search = search;
        this.open = open;
        setSpacing(12);
        heading.setWrapText(false);
        again.setId("check-again");
        again.getStyleClass().add("ghost");
        again.setOnAction(event -> actions.check());
        close.setId("check-close");
        close.getStyleClass().addAll("ghost", "icon-button");
        close.setGraphic(Icon.X.node(18));
        close.setOnAction(event -> actions.closeCheck());
        var bar = new HBox(heading, Ui.spacer(), again, close);
        bar.getStyleClass().add("bar");
        var scroll = new ScrollPane(found);
        scroll.setFitToWidth(true);
        VBox.setVgrow(scroll, Priority.ALWAYS);
        getChildren().setAll(bar, scroll);
    }

    void update(Messages messages, Locale locale, ModpacksState.Open open, boolean busy) {
        this.messages = messages;
        var next = new Shown(open.check(), open.installed(), locale, busy);
        // Rebuilt only on change, so a redraw does not take the focus from a button.
        if (next.equals(shown) && heading.getText().equals(messages.get("check.heading"))) {
            return;
        }
        shown = next;
        heading.setText(messages.get("check.heading"));
        again.setText(messages.get("check.again"));
        again.setDisable(busy);
        close.setAccessibleText(messages.get("check.close"));
        close.setTooltip(Ui.tip(messages.get("check.close")));
        found.getChildren().clear();
        var findings = open.check().findings();
        if (findings == null) {
            if (busy) {
                found.getChildren().add(Ui.label(messages.get("check.loading"), "muted"));
            }
            return;
        }
        var crash = open.check().crash();
        if (crash != null) {
            failure(crash, locale);
            found.getChildren().add(Ui.label(messages.get("check.crash.instance"), "heading"));
        }
        if (findings.isEmpty()) {
            found.getChildren().add(Ui.label(messages.get("check.clean"), "muted"));
            return;
        }
        var ordered = findings.stream().sorted(Comparator.comparing(Checkup.Finding::level)).toList();
        Checkup.Level level = null;
        var keys = false;
        for (var finding : ordered) {
            var bound = finding.key().equals("keys");
            if (bound && keys) {
                continue;
            }
            keys |= bound;
            if (finding.level() != level) {
                level = finding.level();
                found.getChildren().add(Ui.label(messages.get("check.level." + level.name()), "heading"));
            }
            found.getChildren().add(card(finding, ordered));
        }
    }

    private void failure(ModpacksState.Crash crash, Locale locale) {
        var when = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT).withLocale(locale)
                .withZone(ZoneId.systemDefault()).format(crash.when());
        found.getChildren().addAll(Ui.label(messages.get("check.crash.heading"), "heading"),
                Ui.label(messages.get("check.crash.from", crash.file().getFileName(), when), "muted"));
        if (crash.modsChanged()) {
            found.getChildren().add(Ui.notice(messages.get("check.crash.changed"), "error"));
        } else if (crash.ranAgain()) {
            found.getChildren().add(Ui.notice(messages.get("check.crash.ran_again"), "error"));
        }
        var causes = new VBox(12);
        var all = crash.file().equals(everyCauseOf);
        crash.causes().stream().limit(all ? Long.MAX_VALUE : CAUSES)
                .forEach(cause -> causes.getChildren().add(card(cause, crash.causes())));
        found.getChildren().add(causes);
        if (!all && crash.causes().size() > CAUSES) {
            var more = Ui.button("crash-more", messages.count("crash.more", crash.causes().size() - CAUSES), "ghost",
                    false, () -> {});
            more.setOnAction(event -> {
                everyCauseOf = crash.file();
                crash.causes().stream().skip(CAUSES)
                        .forEach(cause -> causes.getChildren().add(card(cause, crash.causes())));
                found.getChildren().remove(more);
            });
            found.getChildren().add(more);
        }
        var excerpt = new TextArea(crash.excerpt());
        excerpt.setEditable(false);
        excerpt.setPrefRowCount(8);
        var buttons = new HBox(10, Ui.spacer(),
                Ui.button("crash-copy", messages.get("crash.copy"), "ghost", false, () -> Ui.copy(crash.excerpt())),
                Ui.button("crash-open", messages.get("crash.open"), "ghost", false,
                        () -> open.accept(crash.file().toUri())));
        found.getChildren().addAll(excerpt, buttons);
    }

    private Node card(Checkup.Finding finding, List<Checkup.Finding> all) {
        var key = finding.key();
        var card = new VBox(Ui.label(messages.get("check.title." + key), "group-title"),
                Ui.label(messages.get("check.text." + key, finding.args().toArray())));
        card.getStyleClass().add("card");
        if (key.equals("keys")) {
            // A big pack binds dozens of keys twice; they are one matter.
            all.stream().filter(other -> other.key().equals(key)).forEach(other -> card.getChildren()
                    .add(Ui.label(other.args().getFirst() + ": " + other.args().getLast())));
        } else if (!key.equals("license")) {
            finding.files().forEach(file -> row(file, card));
        }
        var buttons = new HBox(10, Ui.spacer());
        if (!finding.missing().isEmpty()) {
            buttons.getChildren().add(Ui.button("fix-search", messages.get("fix.search", finding.missing()), "ghost",
                    shown.busy(), () -> search.accept(finding.missing())));
        }
        if (!finding.setting().isEmpty()) {
            buttons.getChildren().add(Ui.button("fix-open", messages.get("fix.open"), "ghost", shown.busy(),
                    () -> actions.openSetting(finding.setting())));
        }
        if (buttons.getChildren().size() > 1) {
            card.getChildren().add(buttons);
        }
        return card;
    }

    // A file that was renamed or removed since the check gets no buttons: there is nothing left to act on.
    private void row(Path file, VBox card) {
        shown.installed().stream()
                .filter(item -> !item.directory() && item.file().equals(file))
                .findFirst()
                .ifPresent(item -> {
                    var name = new VBox(Ui.label(item.title()));
                    // Two copies of a mod share a title; the file tells them apart.
                    if (!item.title().equals(item.filename())) {
                        name.getChildren().add(Ui.label(item.filename(), "muted", "small"));
                    }
                    name.setMinWidth(0);
                    HBox.setHgrow(name, Priority.ALWAYS);
                    var show = Ui.button("fix-show", messages.get("fix.show"), "ghost", shown.busy(), () -> {
                        actions.closeCheck();
                        actions.searching(false);
                        actions.details(file);
                    });
                    var toggle = Ui.button(item.enabled() ? "fix-off" : "fix-on",
                            messages.get(item.enabled() ? "fix.off" : "fix.on"), "ghost", shown.busy(),
                            () -> actions.enable(item, !item.enabled()));
                    card.getChildren().add(new HBox(10, name, show, toggle));
                });
    }
}
