package com.birblabs.crows.modpack;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class CategoriesTest {
    @Test
    void equivalentNamesBecomeOne() {
        assertEquals(List.of("Optimization"), Categories.names(List.of("optimization", "Performance", "fabric")));
        assertEquals(List.of("Equipment", "Game mechanics", "Redstone", "Worldgen"), Categories.names(
                List.of("Armor, Tools, and Weapons", "game-mechanics", "Redstone", "World Gen", "iris", "Forge")));
    }
}
