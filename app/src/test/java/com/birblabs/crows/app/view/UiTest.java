package com.birblabs.crows.app.view;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class UiTest {
    @BeforeAll
    static void toolkit() {
        FxToolkit.require();
    }

    @Test
    void trash_buttons_are_marked_destructive() {
        var plain = Ui.icon("a", Icon.TRASH, "Delete", "ghost", false, () -> {});
        var confirmed = Ui.confirmedIcon("b", Icon.TRASH, "Delete", "Delete", false, () -> {});
        var other = Ui.icon("c", Icon.PLUS, "Add", "ghost", false, () -> {});

        assertTrue(plain.getStyleClass().contains("destructive"));
        assertTrue(confirmed.getStyleClass().contains("destructive"));
        assertFalse(other.getStyleClass().contains("destructive"));
    }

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
