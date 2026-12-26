package com.birblabs.crows.app.view;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class InstalledPaneTest {
    @Test
    void anEmptyListSaysWhy() {
        assertEquals("modpacks.loading", InstalledPane.emptyKey(true, 0));
        assertEquals("modpacks.empty", InstalledPane.emptyKey(false, 0));
        assertEquals("modpacks.no_match", InstalledPane.emptyKey(false, 3));
    }
}
