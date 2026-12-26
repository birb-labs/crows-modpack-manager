package com.birblabs.crows.modpack;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SumsTest {
    @TempDir
    Path dir;

    private Path file(String content) throws IOException {
        return Files.writeString(Files.createTempFile(dir, "sum", ".jar"), content);
    }

    @Test
    void fingerprintMatchesCurseForge() throws IOException {
        assertEquals(1540447798L, Sums.fingerprint(file("")));
        assertEquals(1621425345L, Sums.fingerprint(file("abc")));
        assertEquals(2824650221L, Sums.fingerprint(file("hello world\n")));
        assertEquals(1621425345L, Sums.fingerprint(file("a b\tc\r\n")));
    }

    @Test
    void hashesInTheFormatAsked() throws IOException {
        assertEquals("a9993e364706816aba3e25717850c26c9cd0d89d", Sums.of(file("abc"), "sha1"));
        assertEquals("900150983cd24fb0d6963f7d28e17f72", Sums.of(file("abc"), "md5"));
        assertEquals(128, Sums.of(file("abc"), "sha512").length());
    }

    @Test
    void readsAFileAgainOnlyWhenItChanges() throws IOException {
        var sums = new Sums();
        var file = file("abc");
        assertEquals(Sums.of(file, "sha1"), sums.cached(file, "sha1"));

        Files.writeString(file, "abcd");

        assertEquals(Sums.of(file, "sha1"), sums.cached(file, "sha1"));
        assertEquals(Sums.of(file, "md5"), sums.cached(file, "md5"));
    }
}
