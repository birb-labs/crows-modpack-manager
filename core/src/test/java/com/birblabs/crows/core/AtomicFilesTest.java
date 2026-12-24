package com.birblabs.crows.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.NoSuchFileException;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class AtomicFilesTest {
    private final AtomicInteger attempts = new AtomicInteger();

    private void retry(int failures, IOException error) throws IOException {
        AtomicFiles.retry(() -> {
            if (attempts.incrementAndGet() <= failures) {
                throw error;
            }
        }, Duration.ofMillis(1));
    }

    @Test
    void waits_out_a_file_held_by_another_program() throws IOException {
        retry(2, new AccessDeniedException("state"));
        assertEquals(3, attempts.get());
    }

    @Test
    void gives_up_after_a_few_attempts() {
        assertThrows(AccessDeniedException.class, () -> retry(100, new AccessDeniedException("state")));
        assertEquals(10, attempts.get());
    }

    @Test
    void does_not_retry_a_missing_file() {
        assertThrows(NoSuchFileException.class, () -> retry(100, new NoSuchFileException("state")));
        assertEquals(1, attempts.get());
    }
}
