package com.birblabs.crows.app.view;

import com.birblabs.crows.core.Messages;
import com.birblabs.crows.modpack.Shelf;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/** The name, icon, color and rule of one folder. Nothing changes before saving. */
final class FolderDialog extends VBox {
    static final List<Icon> ICONS = List.of(Icon.FOLDER, Icon.STAR, Icon.SWORD, Icon.WAND, Icon.SPARKLE, Icon.BOLT,
            Icon.GAUGE, Icon.WRENCH, Icon.GEAR, Icon.BOOK, Icon.MAP, Icon.GLOBE, Icon.LEAF, Icon.FOOD, Icon.PAW,
            Icon.CHEST, Icon.BOX, Icon.BRICK, Icon.HOME, Icon.CART, Icon.CHAT, Icon.SHIELD, Icon.KEY, Icon.EYE);

    private final OrganizeActions actions;
    private final Runnable close;
    private final ColorChooser colors;
    private String color;

    FolderDialog(OrganizeActions actions, Runnable close, ColorChooser colors) {
        this.actions = actions;
        this.close = close;
        this.colors = colors;
        getStyleClass().addAll("dialog", "folder-dialog");
    }

    /** Draws the folder anew; categories and tags are the names that can be picked for a rule. */
    void show(Messages messages, Shelf.Folder folder, List<String> categories, List<String> tags) {
        color = folder.color();
        var name = new TextField(folder.name());
        name.setId("folder-name");

        var group = new ToggleGroup();
        var icons = new FlowPane(6, 6);
        for (var icon : ICONS) {
            var choice = new ToggleButton();
            choice.setId("folder-icon-" + icon.name());
            choice.getStyleClass().add("icon-choice");
            choice.setGraphic(icon.node(18));
            choice.setUserData(icon);
            choice.setToggleGroup(group);
            choice.setSelected(icon.name().equals(folder.icon()));
            choice.setAccessibleText(icon.name());
            icons.getChildren().add(choice);
        }

        var swatch = new Region();
        swatch.getStyleClass().add("swatch");
        swatch.setMinSize(16, 16);
        swatch.setMaxSize(16, 16);
        var picker = Ui.button("folder-color", "", "ghost", false, () -> {});
        picker.setGraphic(swatch);
        var none = Ui.button("folder-color-none", messages.get("folder.settings.no_color"), "link", false, () -> {});
        Runnable paint = () -> {
            swatch.setStyle(color.isEmpty() ? "" : "-fx-background-color: " + color + ";");
            swatch.setVisible(!color.isEmpty());
            picker.setText(color.isEmpty() ? messages.get("folder.settings.pick") : color);
            none.setVisible(!color.isEmpty());
        };
        none.setOnAction(event -> {
            color = "";
            paint.run();
        });
        picker.setOnAction(event -> colors.choose(this, messages, color, chosen -> {
            color = chosen;
            paint.run();
        }));
        paint.run();
        var colorRow = new HBox(8, picker, none);
        colorRow.setAlignment(Pos.CENTER_LEFT);

        var dynamic = new CheckBox(messages.get("folder.settings.dynamic"));
        dynamic.setId("folder-dynamic");
        dynamic.setSelected(folder.dynamic());
        var categoryBoxes = boxes("folder-rule-category-", categories, folder.rule().categories());
        var tagBoxes = boxes("folder-rule-tag-", tags, folder.rule().tags());
        var all = new CheckBox(messages.get("folder.settings.all"));
        all.setId("folder-rule-all");
        all.setSelected(folder.rule().all());
        var rule = new VBox(8, Ui.label(messages.get("folder.settings.categories"), "muted"),
                pick(messages, categoryBoxes), Ui.label(messages.get("folder.settings.tags"), "muted"),
                pick(messages, tagBoxes), all);
        rule.managedProperty().bind(rule.visibleProperty());
        rule.visibleProperty().bind(dynamic.selectedProperty());
        var scroll = new ScrollPane(rule);
        scroll.setFitToWidth(true);
        scroll.setMinHeight(130);
        scroll.setMaxHeight(220);
        scroll.managedProperty().bind(scroll.visibleProperty());
        scroll.visibleProperty().bind(dynamic.selectedProperty());

        var save = Ui.button("folder-save", messages.get("folder.settings.save"), "primary", false, () -> {
            var chosen = group.getSelectedToggle() == null ? "" : ((Icon) group.getSelectedToggle().getUserData()).name();
            var made = dynamic.isSelected()
                    ? new Shelf.Rule(ticked(categoryBoxes), ticked(tagBoxes), all.isSelected())
                    : Shelf.Rule.NONE;
            if (actions.styleFolder(folder.id(), name.getText().strip(), chosen, color, made)) {
                close.run();
            }
        });
        // A rule with nothing in it would quietly save a folder that gathers nothing.
        var ruleBoxes = Stream.concat(categoryBoxes.values().stream(), tagBoxes.values().stream()).toList();
        Runnable check = () -> save.setDisable(dynamic.isSelected() && ruleBoxes.stream().noneMatch(CheckBox::isSelected));
        Stream.concat(ruleBoxes.stream(), Stream.of(dynamic))
                .forEach(box -> box.selectedProperty().addListener((observable, before, on) -> check.run()));
        check.run();
        var cancel = Ui.button("folder-cancel", messages.get("folder.settings.cancel"), "ghost", false, close);
        var buttons = new HBox(8, Ui.spacer(), cancel, save);
        getChildren().setAll(Ui.label(messages.get("folder.settings"), "heading"),
                Ui.label(messages.get("folder.settings.name"), "muted"), name,
                Ui.label(messages.get("folder.settings.icon"), "muted"), icons,
                Ui.label(messages.get("folder.settings.color"), "muted"), colorRow, dynamic, scroll, buttons);
    }

    Node field() {
        return lookup("#folder-name");
    }

    // Names the rule already has stay offered, even when nothing carries them now.
    private static Map<String, CheckBox> boxes(String id, List<String> offered, List<String> chosen) {
        var names = new TreeMap<String, String>(String.CASE_INSENSITIVE_ORDER);
        chosen.forEach(name -> names.put(name, name));
        offered.forEach(name -> names.put(name, name));
        var boxes = new java.util.LinkedHashMap<String, CheckBox>();
        names.values().forEach(name -> {
            var box = new CheckBox(name);
            box.setId(id + name);
            box.setMnemonicParsing(false);
            box.setSelected(chosen.stream().anyMatch(name::equalsIgnoreCase));
            boxes.put(name, box);
        });
        return boxes;
    }

    private static FlowPane pick(Messages messages, Map<String, CheckBox> boxes) {
        var pane = new FlowPane(12, 6);
        if (boxes.isEmpty()) {
            pane.getChildren().add(Ui.label(messages.get("folder.settings.none"), "muted"));
        }
        pane.getChildren().addAll(boxes.values());
        return pane;
    }

    private static List<String> ticked(Map<String, CheckBox> boxes) {
        var names = new ArrayList<String>();
        boxes.forEach((name, box) -> {
            if (box.isSelected()) {
                names.add(name);
            }
        });
        return names;
    }
}
