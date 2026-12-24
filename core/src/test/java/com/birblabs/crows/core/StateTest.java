package com.birblabs.crows.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class StateTest {
    @TempDir
    Path dir;

    @Test
    void round_trips() {
        var file = dir.resolve("state.properties");
        var state = State.empty()
                .withCurrent(Version.parse("1.0.0"))
                .withPrevious(Version.parse("0.9.0"))
                .withStaged(Version.parse("1.1.0-beta.1"))
                .withVerified(Version.parse("1.0.0"))
                .withBad(Set.of(Version.parse("0.9.1"), Version.parse("0.9.2")));
        state.save(file);
        assertEquals(state, State.load(file));
    }

    @Test
    void invalid_versions_are_ignored() throws IOException {
        var file = Files.writeString(dir.resolve("state.properties"), "current=abc\nbad=1.0.0,,zzz\n");
        var state = State.load(file);
        assertNull(state.current());
        assertEquals(Set.of(Version.parse("1.0.0")), state.bad());
    }

    @Test
    void forgets_a_staged_version_the_new_channel_does_not_accept() {
        var staged = State.empty().withStaged(Version.parse("1.1.0-alpha.1"));
        assertNull(staged.discardStagedOutside(Channel.STABLE).staged());
        assertEquals(staged, staged.discardStagedOutside(Channel.ALPHA));
        assertEquals(State.empty(), State.empty().discardStagedOutside(Channel.STABLE));
    }

    @Test
    void missing_file_is_empty() {
        assertEquals(State.empty(), State.load(dir.resolve("missing")));
    }
}
