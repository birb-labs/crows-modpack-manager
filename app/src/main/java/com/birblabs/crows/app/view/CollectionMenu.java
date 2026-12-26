package com.birblabs.crows.app.view;

import com.birblabs.crows.core.Messages;
import com.birblabs.crows.modpack.UserLibrary;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;

/** Where to add something: one of the collections, or a new one, asked for with an empty id. */
final class CollectionMenu {
    private CollectionMenu() {
    }

    static List<MenuItem> entries(UserLibrary library, Messages messages, Consumer<String> chosen) {
        var entries = new ArrayList<MenuItem>();
        for (var collection : library.collections()) {
            entries.add(entry("menu-collect-" + collection.id(), collection.name(), collection.id(), chosen));
        }
        if (!entries.isEmpty()) {
            entries.add(new SeparatorMenuItem());
        }
        entries.add(entry("menu-collect-new", messages.get("collections.add_new"), "", chosen));
        return entries;
    }

    private static MenuItem entry(String id, String text, String collection, Consumer<String> chosen) {
        var entry = new MenuItem(text);
        entry.setId(id);
        entry.setMnemonicParsing(false);
        entry.setOnAction(event -> chosen.accept(collection));
        return entry;
    }
}
