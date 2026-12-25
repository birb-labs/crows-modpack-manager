package com.birblabs.crows.modpack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class SafeNameTest {
    @Test
    void acceptsOrdinaryModNames() {
        for (var name : new String[] {"create-1.20.1-0.5.1.j.jar", "[Forge] Mod+extra (1).jar", "Faithful 32x.zip", "conflux.jar"}) {
            assertEquals(name, SafeName.check(name));
        }
    }

    @Test
    void refusesNamesWithPaths() {
        for (var name : new String[] {"../a.jar", "a/b.jar", "a\\b.jar", ".hidden.jar", "", " ", "con.jar", "NUL",
                "a:b.jar", "a.jar.", "a\nb.jar", "x".repeat(201), null}) {
            var error = assertThrows(ModrinthException.class, () -> SafeName.check(name), name);
            assertEquals("unsafe_name", error.code());
        }
    }
}
