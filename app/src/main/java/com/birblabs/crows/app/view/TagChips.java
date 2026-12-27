package com.birblabs.crows.app.view;

import com.birblabs.crows.core.Messages;
import com.birblabs.crows.modpack.Installed;
import com.birblabs.crows.modpack.ItemKeys;
import com.birblabs.crows.modpack.ProjectRef;
import com.birblabs.crows.modpack.Tag;
import com.birblabs.crows.modpack.UserLibrary;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import javafx.scene.control.CheckMenuItem;
import javafx.scene.control.Label;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;

final class TagChips {
    /** Where a tag menu gets the library from and whom it tells. */
    record Tagging(UserLibrary library, Function<Installed, Optional<ProjectRef>> twin, OrganizeActions actions,
            Runnable firstTag, Runnable manage) {
        List<Tag> of(Installed item) {
            return library.tagsOf(ItemKeys.read(item, twin.apply(item)));
        }

        /** One box per tag, ticked when every item has it. */
        List<MenuItem> menu(List<Installed> items, Messages messages) {
            var entries = new ArrayList<MenuItem>();
            var carried = items.stream().map(this::of).toList();
            for (var tag : library.ordered()) {
                var entry = new CheckMenuItem(tag.name());
                entry.setId("menu-tag-" + tag.id());
                entry.setMnemonicParsing(false);
                entry.setSelected(carried.stream().allMatch(tags -> tags.contains(tag)));
                entry.setOnAction(event -> {
                    var first = entry.isSelected() && library.tagged().isEmpty();
                    actions.tag(items, tag.id(), entry.isSelected());
                    if (first) {
                        firstTag.run();
                    }
                });
                entries.add(entry);
            }
            managing(entries, messages);
            return entries;
        }

        /** Every tag, to give to all the items at once. */
        List<MenuItem> adding(List<Installed> items, Messages messages) {
            var entries = new ArrayList<MenuItem>();
            for (var tag : library.ordered()) {
                entries.add(entry("menu-tag-", tag, () -> {
                    var first = library.tagged().isEmpty();
                    actions.tag(items, tag.id(), true);
                    if (first) {
                        firstTag.run();
                    }
                }));
            }
            managing(entries, messages);
            return entries;
        }

        /** The tags any of the items has. */
        List<MenuItem> removing(List<Installed> items) {
            var carried = items.stream().flatMap(item -> of(item).stream()).collect(Collectors.toSet());
            return library.ordered().stream()
                    .filter(carried::contains)
                    .map(tag -> entry("menu-untag-", tag, () -> actions.tag(items, tag.id(), false)))
                    .toList();
        }

        private static MenuItem entry(String prefix, Tag tag, Runnable action) {
            var entry = new MenuItem(tag.name());
            entry.setId(prefix + tag.id());
            entry.setMnemonicParsing(false);
            entry.setOnAction(event -> action.run());
            return entry;
        }

        private void managing(List<MenuItem> entries, Messages messages) {
            if (!entries.isEmpty()) {
                entries.add(new SeparatorMenuItem());
            }
            var edit = new MenuItem(messages.get("tags.manage"));
            edit.setId("menu-tags-manage");
            edit.setOnAction(event -> manage.run());
            entries.add(edit);
        }
    }

    private TagChips() {
    }

    static Label chip(Tag tag, IconLibrary icons) {
        var chip = new Label(tag.name());
        chip.getStyleClass().addAll("tag-chip", "tag-" + tag.color());
        var text = "#FFFFFF";
        if (!tag.hex().isEmpty()) {
            text = ColorMath.light(ColorMath.parse(tag.hex()).orElse(0)) ? "#141414" : "#FFFFFF";
            chip.setStyle("-fx-background-color: " + tag.hex() + "; -fx-text-fill: " + text + ";");
        }
        if (!tag.icon().isEmpty()) {
            chip.setGraphic(icons.node(tag.icon(), 12, text));
        }
        chip.setMinWidth(0);
        return chip;
    }
}
