package com.birblabs.crows.modpack;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class FamiliesTest {
    private static Families.Member mod(String title, String... creators) {
        return new Families.Member(title, title, Arrays.asList(creators));
    }

    @Test
    void aNameThatStartsAnotherMakesAFamily() {
        assertEquals(Map.of("Create", "Create", "Create: Steam 'n' Rails", "Create"),
                Families.of(List.of(mod("Create: Steam 'n' Rails"), mod("Create"), mod("Creative Core"))));
    }

    @Test
    void theSameFirstWordNeedsTheSameCreator() {
        assertEquals(Map.of("Xaero's Minimap", "Xaero's", "Xaero's World Map", "Xaero's"),
                Families.of(List.of(mod("Xaero's Minimap", "xaero96"), mod("Xaero's World Map", "xaero96"),
                        mod("Better Combat", "daedelus"), mod("Better Animals", "itsmeow"),
                        mod("The Undergarden", "quek"), mod("The Bumblezone", "quek"))));
    }

    @Test
    void theFamilyIsNamedByWhatAllShare() {
        assertEquals("Farmer's Delight", Families.of(List.of(mod("Farmer's Delight", "vectorwing"),
                mod("Farmer's Delight Extended"))).get("Farmer's Delight Extended"));
    }

    @Test
    void familiesWithOneNameAreToldApartByTheirMaker() {
        assertEquals(Map.of("Tech Reborn", "Tech (ana)", "Tech Guns", "Tech (ana)",
                        "Tech Armory", "Tech (bob)", "Tech Arsenal", "Tech (bob)"),
                Families.of(List.of(mod("Tech Reborn", "ana"), mod("Tech Guns", "ana"),
                        mod("Tech Armory", "bob"), mod("Tech Arsenal", "bob"))));
    }
}
