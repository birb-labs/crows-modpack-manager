package com.birblabs.crows.modpack;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** The categories of both sites under one set of names. */
public final class Categories {
    private static final Map<String, String> CURSEFORGE = Map.ofEntries(
            Map.entry("adventure and rpg", "adventure"), Map.entry("armor, tools, and weapons", "equipment"),
            Map.entry("api and library", "library"), Map.entry("cosmetic", "decoration"),
            Map.entry("player transport", "transportation"), Map.entry("performance", "optimization"),
            Map.entry("server utility", "management"), Map.entry("utility & qol", "utility"),
            Map.entry("world gen", "worldgen"), Map.entry("food", "food"), Map.entry("magic", "magic"),
            Map.entry("mobs", "mobs"), Map.entry("storage", "storage"), Map.entry("technology", "technology"));
    // Sites list loaders and shader runtimes among the categories.
    private static final Set<String> NOT_CATEGORIES = Set.of("fabric", "forge", "neoforge", "quilt", "liteloader",
            "modloader", "rift", "datapack", "iris", "optifine", "canvas", "vanilla", "minecraft");
    private static final Pattern SAYS_LIBRARY = Pattern.compile("(?i)(lib(rary|s)?\\b|\\bapi\\b)");

    private Categories() {
    }

    public static List<String> names(List<String> raw) {
        return raw.stream()
                .filter(Objects::nonNull)
                .filter(name -> !NOT_CATEGORIES.contains(name.toLowerCase(Locale.ROOT)))
                .map(name -> readable(CURSEFORGE.getOrDefault(name.toLowerCase(Locale.ROOT), name)))
                .distinct()
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .toList();
    }

    /**
     * Sites also mark as libraries mods that merely offer something to others, so beside other
     * categories one of the texts has to say so too.
     */
    public static boolean library(List<String> main, String... texts) {
        var found = names(main);
        return found.contains("Library")
                && (found.size() == 1 || Stream.of(texts).filter(Objects::nonNull)
                        .anyMatch(text -> SAYS_LIBRARY.matcher(text).find()));
    }

    static List<String> notLibraries(List<String> raw) {
        return raw.stream().filter(name -> !names(List.of(name)).contains("Library")).toList();
    }

    // Modrinth gives identifiers such as game-mechanics.
    private static String readable(String name) {
        if (name.isEmpty() || !name.equals(name.toLowerCase(Locale.ROOT))) {
            return name;
        }
        return name.substring(0, 1).toUpperCase(Locale.ROOT) + name.substring(1).replace('-', ' ');
    }
}
