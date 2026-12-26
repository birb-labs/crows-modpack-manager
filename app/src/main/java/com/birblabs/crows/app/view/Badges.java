package com.birblabs.crows.app.view;

import com.birblabs.crows.modpack.ModRecord;
import java.util.List;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.layout.Region;

/** The names of the sites a mod comes from. */
final class Badges {
    private Badges() {
    }

    static String name(ModRecord.Source source) {
        return source == ModRecord.Source.CURSEFORGE ? "CurseForge" : "Modrinth";
    }

    static List<Node> of(List<ModRecord.Source> sources) {
        return sources.stream().<Node>map(source -> {
            var badge = new Label(name(source));
            badge.getStyleClass().addAll("source", source == ModRecord.Source.CURSEFORGE ? "curseforge" : "modrinth");
            badge.setMinWidth(Region.USE_PREF_SIZE);
            return badge;
        }).toList();
    }
}
