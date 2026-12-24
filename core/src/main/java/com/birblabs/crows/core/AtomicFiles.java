package com.birblabs.crows.core;

import java.io.IOException;
import java.nio.file.CopyOption;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Duration;

public final class AtomicFiles {
    private static final int ATTEMPTS = 10;
    private static final Duration PAUSE = Duration.ofMillis(100);

    interface Action {
        void run() throws IOException;
    }

    private AtomicFiles() {
    }

    public static void move(Path source, Path target, CopyOption... options) throws IOException {
        retry(() -> Files.move(source, target, options), PAUSE);
    }

    // Windows refuses to rename while an antivirus or backup tool holds the file.
    static void retry(Action action, Duration pause) throws IOException {
        for (var attempt = 1; ; attempt++) {
            try {
                action.run();
                return;
            } catch (NoSuchFileException e) {
                throw e;
            } catch (FileSystemException e) {
                if (attempt == ATTEMPTS) {
                    throw e;
                }
                try {
                    Thread.sleep(pause);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw e;
                }
            }
        }
    }
}
