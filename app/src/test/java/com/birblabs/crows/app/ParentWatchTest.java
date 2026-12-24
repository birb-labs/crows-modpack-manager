package com.birblabs.crows.app;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class ParentWatchTest {
    @Test
    void reacts_when_the_parent_process_ends() throws Exception {
        var java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        var parent = new ProcessBuilder(java, "-version").redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
        var gone = new CountDownLatch(1);
        ParentWatch.watch(parent.pid(), gone::countDown);
        assertTrue(gone.await(30, TimeUnit.SECONDS));
    }

    @Test
    void stays_while_the_parent_lives() throws Exception {
        var gone = new CountDownLatch(1);
        ParentWatch.watch(ProcessHandle.current().parent().orElseThrow().pid(), gone::countDown);
        assertFalse(gone.await(200, TimeUnit.MILLISECONDS));
    }
}
