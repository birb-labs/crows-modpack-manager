package com.birblabs.crows.app.view;

import static java.util.Map.entry;

import java.util.Map;
import java.util.Optional;

/** What Mojang and the community call the update a release belongs to. */
final class UpdateNames {
    // Where one update shares its first two numbers with others, the whole version is listed.
    private static final Map<String, String> NAMES = Map.ofEntries(
            entry("26.4", "Deep Freeze"),
            entry("26.3", "Wilderness Bound"),
            entry("26.2", "Chaos Cubed"),
            entry("26.1", "Tiny Takeover"),
            entry("1.21.11", "Mounts of Mayhem"),
            entry("1.21.10", "The Copper Age"),
            entry("1.21.9", "The Copper Age"),
            entry("1.21.8", "Chase the Skies"),
            entry("1.21.7", "Chase the Skies"),
            entry("1.21.6", "Chase the Skies"),
            entry("1.21.5", "Spring to Life"),
            entry("1.21.4", "The Garden Awakens"),
            entry("1.21.3", "Bundles of Bravery"),
            entry("1.21.2", "Bundles of Bravery"),
            entry("1.21", "Tricky Trials"),
            entry("1.20.6", "Armored Paws"),
            entry("1.20.5", "Armored Paws"),
            entry("1.20.4", "Bats and Pots"),
            entry("1.20.3", "Bats and Pots"),
            entry("1.20", "Trails & Tales"),
            entry("1.19", "The Wild Update"),
            entry("1.18", "Caves & Cliffs: Part II"),
            entry("1.17", "Caves & Cliffs: Part I"),
            entry("1.16", "Nether Update"),
            entry("1.15", "Buzzy Bees"),
            entry("1.14", "Village & Pillage"),
            entry("1.13", "Update Aquatic"),
            entry("1.12", "World of Color Update"),
            entry("1.11", "Exploration Update"),
            entry("1.10", "Frostburn Update"),
            entry("1.9", "Combat Update"),
            entry("1.8", "Bountiful Update"),
            entry("1.7", "The Update that Changed the World"),
            entry("1.6", "Horse Update"),
            entry("1.5", "Redstone Update"),
            entry("1.4", "Pretty Scary Update"),
            entry("1.0", "Adventure Update"));

    private UpdateNames() {
    }

    static Optional<String> of(String version) {
        var name = NAMES.get(version);
        return Optional.ofNullable(name != null ? name : NAMES.get(family(version)));
    }

    /** The first two numbers, for releases nobody named. */
    static String family(String version) {
        var parts = version.split("\\.");
        return parts.length < 2 ? version : parts[0] + "." + parts[1];
    }
}
