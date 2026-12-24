package com.birblabs.crows.app;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.birblabs.crows.core.Os;
import com.birblabs.crows.core.Theme;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class SystemThemeTest {
    private static Theme detect(Os os, String output) {
        return SystemTheme.detect(os, command -> Optional.ofNullable(output));
    }

    @Test
    void reads_the_linux_portal_answer() {
        assertEquals(Theme.DARK, detect(Os.LINUX, "(<<uint32 1>>,)"));
        assertEquals(Theme.LIGHT, detect(Os.LINUX, "(<<uint32 2>>,)"));
        assertEquals(Theme.DARK, detect(Os.LINUX, "(<<uint32 0>>,)"));
        assertEquals(Theme.DARK, detect(Os.LINUX, null));
    }

    @Test
    void reads_the_windows_registry_answer() {
        assertEquals(Theme.LIGHT, detect(Os.WINDOWS, "    AppsUseLightTheme    REG_DWORD    0x1"));
        assertEquals(Theme.DARK, detect(Os.WINDOWS, "    AppsUseLightTheme    REG_DWORD    0x0"));
        assertEquals(Theme.DARK, detect(Os.WINDOWS, null));
    }

    @Test
    void a_missing_or_slow_command_gives_no_answer() {
        assertEquals(Optional.empty(), SystemTheme.run(java.util.List.of("crows-no-such-command")));
    }
}
