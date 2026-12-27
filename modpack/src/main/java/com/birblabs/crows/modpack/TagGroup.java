package com.birblabs.crows.modpack;

import java.util.Locale;

/** Tags of a group share its color and icon. The general group may have no name, which is then shown translated. */
public record TagGroup(String id, String name, String hex, String icon) {
    public static final String GENERAL = "general";
    public static final String ICON = "line.tag";

    public TagGroup {
        name = name == null ? "" : name.strip();
        hex = hex != null && hex.matches("#[0-9a-fA-F]{6}") ? hex.toUpperCase(Locale.ROOT) : Tag.PALETTE.get(5);
        icon = icon == null || icon.isEmpty() ? ICON : icon;
    }
}
