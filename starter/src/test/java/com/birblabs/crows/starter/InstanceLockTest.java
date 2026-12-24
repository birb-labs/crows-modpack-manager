package com.birblabs.crows.starter;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class InstanceLockTest {
    @Test
    void only_one_holder_at_a_time(@TempDir Path dir) throws IOException {
        var file = dir.resolve("new/lock");
        var first = InstanceLock.acquire(file);
        assertTrue(first.isPresent());
        assertTrue(InstanceLock.acquire(file).isEmpty());
        first.get().close();
        var again = InstanceLock.acquire(file);
        assertTrue(again.isPresent());
        again.get().close();
    }
}
