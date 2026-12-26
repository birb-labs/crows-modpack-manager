package com.birblabs.crows.account;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.birblabs.crows.core.Language;
import java.util.List;
import org.junit.jupiter.api.Test;

class SubdivisionsTest {
    @Test
    void listsTheStatesOfACountryByName() {
        var states = Subdivisions.of("BR", Language.PT_BR);

        assertEquals(27, states.size());
        assertEquals(new Subdivisions.Subdivision("BR-AC", "Acre"), states.getFirst());
        assertTrue(states.contains(new Subdivisions.Subdivision("BR-SP", "São Paulo")));
    }

    @Test
    void namesAStoredCodeAndLeavesOtherTextAlone() {
        assertEquals("Califórnia", Subdivisions.name("US-CA", Language.PT_BR));
        assertEquals("California", Subdivisions.name("US-CA", Language.EN_US));
        assertEquals("Ceará", Subdivisions.name("Ceará", Language.EN_US));
        assertEquals("", Subdivisions.name("", Language.EN_US));
    }

    @Test
    void hasNothingToOfferForAPlaceWithoutStates() {
        assertEquals(List.of(), Subdivisions.of("VA", Language.ES));
        assertEquals(List.of(), Subdivisions.of("", Language.ES));
        assertEquals(List.of(), Subdivisions.of("ZZ", Language.ES));
    }
}
