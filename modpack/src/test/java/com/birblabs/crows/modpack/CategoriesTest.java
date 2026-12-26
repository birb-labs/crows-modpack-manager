package com.birblabs.crows.modpack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class CategoriesTest {
    @Test
    void equivalentNamesBecomeOne() {
        assertEquals(List.of("Optimization"), Categories.names(List.of("optimization", "Performance", "fabric")));
        assertEquals(List.of("Equipment", "Game mechanics", "Redstone", "Worldgen"), Categories.names(
                List.of("Armor, Tools, and Weapons", "game-mechanics", "Redstone", "World Gen", "iris", "Forge")));
    }

    @Test
    void a_library_needs_more_than_the_category_when_it_has_others() {
        assertTrue(Categories.library(List.of("library"), "Balm", "balm", "Shared code"));
        assertTrue(Categories.library(List.of("library", "fabric"), "Balm"));
        assertTrue(Categories.library(List.of("library", "utility"), "GeckoLib", "geckolib"));
        assertTrue(Categories.library(List.of("API and Library", "Map and Information"), "Curios API"));
        assertFalse(Categories.library(List.of("library", "utility"), "Just Enough Items", "jei",
                "View Items and Recipes"));
        assertFalse(Categories.library(List.of("utility"), "Some Lib"));
    }
}
