package com.birblabs.crows.app.view;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class UiTest {
    @Test
    void letter_tiles_skip_leading_punctuation() {
        assertEquals("S", Ui.initial("(Sodium) Chloride"));
        assertEquals("E", Ui.initial("[ETF] Entity Texture Features"));
        assertEquals("0", Ui.initial("_0EuphoriaPatches"));
        assertEquals("A", Ui.initial("alpha"));
        assertEquals("?", Ui.initial("..."));
        assertEquals("?", Ui.initial(""));
    }
}
