package com.birblabs.crows.core;

import static com.birblabs.crows.core.Channel.ALPHA;
import static com.birblabs.crows.core.Channel.BETA;
import static com.birblabs.crows.core.Channel.STABLE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class VersionTest {
    @Test
    void orders_prereleases_below_the_final_version() {
        var sorted = Stream.of("1.0.0", "1.0.0-beta.1", "0.9.9", "1.0.0-alpha.2", "1.0.0-alpha.10")
                .map(Version::parse).sorted().map(Version::toString).toList();
        assertEquals(List.of("0.9.9", "1.0.0-alpha.2", "1.0.0-alpha.10", "1.0.0-beta.1", "1.0.0"), sorted);
    }

    @Test
    void rejects_malformed_versions() {
        for (var bad : List.of("", "1.0", "1.0.0-rc.1", "v1.0.0", "1.0.0-alpha", "../1.0.0", "99999999999.0.0")) {
            assertThrows(IllegalArgumentException.class, () -> Version.parse(bad), bad);
        }
    }

    @Test
    void each_channel_accepts_itself_and_more_stable_ones() {
        assertEquals(List.of(STABLE), STABLE.accepted());
        assertEquals(List.of(BETA, STABLE), BETA.accepted());
        assertEquals(List.of(ALPHA, BETA, STABLE), ALPHA.accepted());
    }

    @Test
    void os_is_recognised_from_the_system_property() {
        assertEquals(Os.WINDOWS, Os.of("Windows 11"));
        assertEquals(Os.LINUX, Os.of("Linux"));
    }
}
