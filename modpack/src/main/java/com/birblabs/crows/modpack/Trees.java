package com.birblabs.crows.modpack;

import com.birblabs.crows.core.AtomicFiles;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;

// Files or whole folders, never following links.
final class Trees {
    private Trees() {
    }

    static boolean exists(Path path) {
        return Files.exists(path, LinkOption.NOFOLLOW_LINKS);
    }

    static void copy(Path from, Path to) throws IOException {
        for (var path : walk(from)) {
            Files.copy(path, to.resolve(from.relativize(path).toString()), LinkOption.NOFOLLOW_LINKS);
        }
    }

    static void delete(Path root) throws IOException {
        if (!exists(root)) {
            return;
        }
        for (var path : walk(root).reversed()) {
            Files.delete(path);
        }
    }

    // A folder leaves in one rename, so a kill never leaves half of it in place.
    static void remove(Path path, Path aside) throws IOException {
        if (Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) {
            AtomicFiles.move(path, aside);
            delete(aside);
        } else {
            Files.deleteIfExists(path);
        }
    }

    static void place(Path from, Path to, Path part) throws IOException {
        delete(part);
        copy(from, part);
        AtomicFiles.move(part, to, StandardCopyOption.ATOMIC_MOVE);
    }

    static String digest(Path root) throws IOException {
        if (Files.isSymbolicLink(root)) {
            return "link:" + Files.readSymbolicLink(root);
        }
        if (!Files.isDirectory(root)) {
            return ModrinthClient.sha512(root);
        }
        try {
            var digest = MessageDigest.getInstance("SHA-512");
            for (var path : walk(root)) {
                var content = Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS) ? "" : digest(path);
                digest.update((root.relativize(path) + "\n" + content + "\n").getBytes(StandardCharsets.UTF_8));
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static List<Path> walk(Path root) throws IOException {
        try (var paths = Files.walk(root)) {
            return paths.sorted(Comparator.naturalOrder()).toList();
        }
    }
}
