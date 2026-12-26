package com.birblabs.crows.account;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PhoneNumbersTest {
    // What the server takes.
    private static final String ACCEPTED = "\\+?[0-9 ()-]{0,30}";

    @Test
    void knowsTheCallingCodeOfACountry() {
        assertEquals("+55", PhoneNumbers.prefix("BR"));
        assertEquals("+1", PhoneNumbers.prefix("US"));
        assertEquals("", PhoneNumbers.prefix(""));
        assertEquals("", PhoneNumbers.prefix("ZZ"));
    }

    @Test
    void shapesANumberTheWayItsCountryWritesIt() {
        assertEquals("+55 11 91234-5678", PhoneNumbers.format("BR", "11912345678"));
        assertEquals("+55 11 91234-5678", PhoneNumbers.format("BR", "+55 (11) 91234 5678"));
        assertEquals("+1 650-253-0000", PhoneNumbers.format("US", "6502530000"));
    }

    @Test
    void shapesAHalfTypedNumberAndKeepsItStable() {
        var half = PhoneNumbers.format("BR", "119");

        assertTrue(half.startsWith("+55 11"), half);
        assertEquals(half, PhoneNumbers.format("BR", half));
    }

    @Test
    void respectsACountryCodeWrittenByHand() {
        assertEquals("+1 650-253-0000", PhoneNumbers.format("BR", "+1 650 253 0000"));
    }

    @Test
    void movesANumberToTheNewCountry() {
        var brazilian = PhoneNumbers.format("BR", "11912345678");

        assertEquals("35111912345678", PhoneNumbers.move("BR", "PT", brazilian).replaceAll("[^0-9]", ""));
        assertEquals(brazilian, PhoneNumbers.move("BR", "BR", brazilian));
        assertEquals("", PhoneNumbers.move("BR", "PT", ""));
        assertTrue(PhoneNumbers.move("", "BR", "11912345678").startsWith("+55 11"));
        assertEquals("+55 11 91234-5678", PhoneNumbers.move("BR", "", brazilian));
    }

    @Test
    void keepsWhatTheServerAccepts() {
        assertEquals("", PhoneNumbers.format("BR", ""));
        assertEquals("", PhoneNumbers.format("BR", "letters"));
        assertEquals("", PhoneNumbers.format("BR", "+55"));
        for (var typed : new String[] {"1".repeat(80), "+999999999999999999999999999999999999", "(0)", "--"}) {
            var shaped = PhoneNumbers.format("BR", typed);
            assertTrue(shaped.matches(ACCEPTED), shaped);
        }
        assertEquals("123456", PhoneNumbers.format("", "123456"));
    }
}
