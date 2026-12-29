package com.birblabs.crows.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.util.Set;
import org.junit.jupiter.api.Test;

class RustStateTest {
    @Test
    void the_starter_reads_a_state_written_by_rust() {
        var state = State.load(Path.of("../rust/crates/core/tests/fixtures/rust-state.properties"));
        var before = Version.parse("0.4.0-alpha.5");
        assertEquals(new State(Version.parse("0.5.0-alpha.1"), before, null, before,
                Set.of(Version.parse("0.4.0-alpha.4"))), state);
    }
}
