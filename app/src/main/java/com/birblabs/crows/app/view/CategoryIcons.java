package com.birblabs.crows.app.view;

import com.birblabs.crows.modpack.ModRecord;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** The picture of a category: a line drawing for Modrinth's, pixel art for CurseForge's. */
final class CategoryIcons {
    private record Pair(String line, String pixel) {}

    private static final Pair UNKNOWN = new Pair("tag", "crate");
    private static final Map<String, Pair> KNOWN = Map.ofEntries(
            entry("addons", "puzzle", "crate"), entry("adventure", "compass", "compass"),
            entry("applied energistics 2", "hexagon", "orb"), entry("atmosphere", "cloud", "snowflake"),
            entry("audio", "music", "orb"), entry("automation", "cog", "gear"), entry("biomes", "trees", "tree"),
            entry("blocks", "box", "bricks"), entry("blood magic", "droplet", "droplet"),
            entry("bloom", "sun", "sun"), entry("bug fixes", "bug", "bug"), entry("buildcraft", "brick-wall", "bricks"),
            entry("cartoon", "paintbrush", "flower"), entry("colored lighting", "lightbulb", "lantern"),
            entry("combat", "swords", "sword"), entry("core shaders", "sparkles", "bolt"), entry("create", "cog", "gear"),
            entry("creativemode", "sparkles", "gem"), entry("cursed", "ghost", "skull"),
            entry("decoration", "lamp", "flower"), entry("dimensions", "orbit", "swirl"),
            entry("economy", "coins", "gem"), entry("education", "book-open", "book"),
            entry("energy", "battery-charging", "lightbulb"),
            entry("energy, fluid, and item transport", "route", "minecart"), entry("entities", "cat", "cat"),
            entry("environment", "mountain", "mountain"), entry("equipment", "swords", "sword"),
            entry("fantasy", "castle", "tower"), entry("farming", "wheat", "sprout"), entry("foliage", "leaf", "sprout"),
            entry("fonts", "hash", "scroll"), entry("food", "apple", "apple"), entry("galacticraft", "rocket", "rocket"),
            entry("game mechanics", "sliders-horizontal", "gear"), entry("genetics", "dna", "potion"),
            entry("gui", "layout-grid", "map"), entry("horror", "skull", "skull"),
            entry("industrialcraft", "factory", "bricks"), entry("items", "package", "chest"),
            entry("library", "library", "book"), entry("locale", "globe", "map"), entry("magic", "wand-sparkles", "wand"),
            entry("management", "server", "key"), entry("map and information", "map", "map"),
            entry("mcreator", "hammer", "pickaxe"), entry("minigame", "dices", "star"),
            entry("miscellaneous", "boxes", "crate"), entry("mobs", "paw-print", "paw"),
            entry("models", "boxes", "cake"), entry("modded", "puzzle", "gear"),
            entry("optimization", "zap", "bolt"), entry("ores and resources", "pickaxe", "pickaxe"),
            entry("path tracing", "eclipse", "moon"), entry("pbr", "gem", "gem"), entry("realistic", "eye", "mountain"),
            entry("redstone", "circuit-board", "torch"), entry("reflections", "waves", "droplet"),
            entry("semi realistic", "eye", "tree"), entry("shadows", "moon", "moon"),
            entry("simplistic", "square", "egg"), entry("skyblock", "cloud", "mountain"),
            entry("social", "message-circle", "heart"), entry("storage", "archive", "chest"),
            entry("structures", "castle", "tower"), entry("technology", "cpu", "gear"),
            entry("thaumcraft", "scroll", "scroll"), entry("themed", "palette", "crown"),
            entry("thermal expansion", "flame", "flame"), entry("tinker's construct", "hammer", "axe"),
            entry("transportation", "truck", "minecart"), entry("tweaks", "sliders-horizontal", "key"),
            entry("twitch integration", "radio", "orb"), entry("utility", "wrench", "key"),
            entry("vanilla like", "house", "house"), entry("worldgen", "earth", "tree"));

    private CategoryIcons() {
    }

    static String key(ModRecord.Source source, String category) {
        var pair = KNOWN.getOrDefault(category.toLowerCase(Locale.ROOT), UNKNOWN);
        return source == ModRecord.Source.CURSEFORGE ? "pixel." + pair.pixel() : "line." + pair.line();
    }

    static Set<String> names() {
        return KNOWN.keySet();
    }

    private static Map.Entry<String, Pair> entry(String category, String line, String pixel) {
        return Map.entry(category, new Pair(line, pixel));
    }
}
