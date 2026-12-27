package com.birblabs.crows.app.view;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Optional;
import org.junit.jupiter.api.Test;

class UpdateNamesTest {
    @Test
    void aVersionBelongsToItsUpdate() {
        assertEquals(Optional.of("Tricky Trials"), UpdateNames.of("1.21.1"));
        assertEquals(Optional.of("Tricky Trials"), UpdateNames.of("1.21"));
        assertEquals(Optional.of("Mounts of Mayhem"), UpdateNames.of("1.21.11"));
        assertEquals(Optional.of("The Copper Age"), UpdateNames.of("1.21.10"));
        assertEquals(Optional.of("Trails & Tales"), UpdateNames.of("1.20.2"));
        assertEquals(Optional.of("Armored Paws"), UpdateNames.of("1.20.5"));
        assertEquals(Optional.of("The Wild Update"), UpdateNames.of("1.19.4"));
        assertEquals(Optional.of("Tiny Takeover"), UpdateNames.of("26.1.2"));
        assertEquals(Optional.of("Deep Freeze"), UpdateNames.of("26.4"));
    }

    @Test
    void aVersionWithoutANameGivesNone() {
        assertEquals(Optional.empty(), UpdateNames.of("27.1"));
        assertEquals(Optional.empty(), UpdateNames.of("1.3.2"));
        assertEquals(Optional.empty(), UpdateNames.of("odd"));
    }
}
