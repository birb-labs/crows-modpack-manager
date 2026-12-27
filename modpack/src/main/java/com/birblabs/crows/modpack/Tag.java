package com.birblabs.crows.modpack;

import java.util.List;
import java.util.Locale;

/**
 * The group is the id of a {@link TagGroup}. The color as #RRGGBB and the icon are filled in from it when the tags of
 * an item are asked for; without them the color is a place in the fixed palette.
 */
public record Tag(String id, String name, int color, String group, String hex, String icon) {
    public static final List<String> PALETTE = List.of(
            "#C0392B", "#B45F06", "#8A7300", "#2E7D32", "#00796B", "#1F66B1", "#6A4FB3", "#A83279");
    public static final int COLORS = 8;

    public Tag {
        color = Math.floorMod(color, COLORS);
        group = group == null ? "" : group.strip();
        hex = hex != null && hex.matches("#[0-9a-fA-F]{6}") ? hex.toUpperCase(Locale.ROOT) : "";
        icon = icon == null ? "" : icon;
    }

    public Tag(String id, String name, int color, String group, String hex) {
        this(id, name, color, group, hex, "");
    }

    public Tag(String id, String name, int color, String group) {
        this(id, name, color, group, "", "");
    }

    public String shade() {
        return hex.isEmpty() ? PALETTE.get(color) : hex;
    }
}
