package com.birblabs.crows.app.view;

import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** The line drawing of a category, whichever site named it. */
final class CategoryIcons {
    private static final Map<String, String> KNOWN = Map.ofEntries(
            Map.entry("addons", "puzzle"), Map.entry("adventure", "compass"),
            Map.entry("applied energistics 2", "hexagon"), Map.entry("atmosphere", "cloud"),
            Map.entry("audio", "music"), Map.entry("automation", "cog"), Map.entry("biomes", "trees"),
            Map.entry("blocks", "box"), Map.entry("blood magic", "droplet"),
            Map.entry("bloom", "sun"), Map.entry("bug fixes", "bug"), Map.entry("buildcraft", "brick-wall"),
            Map.entry("cartoon", "paintbrush"), Map.entry("colored lighting", "lightbulb"),
            Map.entry("combat", "swords"), Map.entry("core shaders", "sparkles"), Map.entry("create", "cog"),
            Map.entry("creativemode", "sparkles"), Map.entry("cursed", "ghost"),
            Map.entry("decoration", "lamp"), Map.entry("dimensions", "orbit"),
            Map.entry("economy", "coins"), Map.entry("education", "book-open"),
            Map.entry("energy", "battery-charging"),
            Map.entry("energy, fluid, and item transport", "route"), Map.entry("entities", "cat"),
            Map.entry("environment", "mountain"), Map.entry("equipment", "swords"),
            Map.entry("fantasy", "castle"), Map.entry("farming", "wheat"), Map.entry("foliage", "leaf"),
            Map.entry("fonts", "hash"), Map.entry("food", "apple"), Map.entry("galacticraft", "rocket"),
            Map.entry("game mechanics", "sliders-horizontal"), Map.entry("genetics", "dna"),
            Map.entry("gui", "layout-grid"), Map.entry("horror", "skull"),
            Map.entry("industrialcraft", "factory"), Map.entry("items", "package"),
            Map.entry("library", "library"), Map.entry("locale", "globe"), Map.entry("magic", "wand-sparkles"),
            Map.entry("management", "server"), Map.entry("map and information", "map"),
            Map.entry("mcreator", "hammer"), Map.entry("minigame", "dices"),
            Map.entry("miscellaneous", "boxes"), Map.entry("mobs", "paw-print"),
            Map.entry("models", "boxes"), Map.entry("modded", "puzzle"),
            Map.entry("optimization", "zap"), Map.entry("ores and resources", "pickaxe"),
            Map.entry("path tracing", "eclipse"), Map.entry("pbr", "gem"), Map.entry("realistic", "eye"),
            Map.entry("redstone", "circuit-board"), Map.entry("reflections", "waves"),
            Map.entry("semi realistic", "eye"), Map.entry("shadows", "moon"),
            Map.entry("simplistic", "square"), Map.entry("skyblock", "cloud"),
            Map.entry("social", "message-circle"), Map.entry("storage", "archive"),
            Map.entry("structures", "castle"), Map.entry("technology", "cpu"),
            Map.entry("thaumcraft", "scroll"), Map.entry("themed", "palette"),
            Map.entry("thermal expansion", "flame"), Map.entry("tinker's construct", "hammer"),
            Map.entry("transportation", "truck"), Map.entry("tweaks", "sliders-horizontal"),
            Map.entry("twitch integration", "radio"), Map.entry("utility", "wrench"),
            Map.entry("vanilla like", "house"), Map.entry("worldgen", "earth"));

    private CategoryIcons() {
    }

    static String key(String category) {
        return "line." + KNOWN.getOrDefault(category.toLowerCase(Locale.ROOT), "tag");
    }

    static Set<String> names() {
        return KNOWN.keySet();
    }
}
