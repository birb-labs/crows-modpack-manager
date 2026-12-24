package com.birblabs.crows.core.update;

import com.birblabs.crows.core.AtomicFiles;
import com.birblabs.crows.core.DataDirs;
import com.birblabs.crows.core.Os;
import com.birblabs.crows.core.State;
import com.birblabs.crows.core.Version;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.PublicKey;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public final class Installer {
    private static final String MANIFEST = "manifest.txt";

    private final DataDirs dirs;
    private final Fetcher fetcher;
    private final Os os;
    private final PublicKey key;

    public Installer(DataDirs dirs, Fetcher fetcher, Os os, PublicKey key) {
        this.dirs = dirs;
        this.fetcher = fetcher;
        this.os = os;
        this.key = key;
    }

    public void install(Manifest manifest, Progress progress) throws IOException {
        var target = dirs.version(manifest.version());
        var partial = dirs.versions().resolve(manifest.version() + ".partial");
        delete(partial);
        Files.createDirectories(partial);
        try {
            var files = manifest.filesFor(os);
            var total = files.stream().mapToLong(Manifest.Entry::size).sum();
            long done = 0;
            for (var file : files) {
                download(file, partial.resolve(file.path()), done, total, progress);
                done += file.size();
            }
            Files.writeString(partial.resolve(MANIFEST), manifest.signedText(), StandardCharsets.UTF_8);
            delete(target);
            AtomicFiles.move(partial, target, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            delete(partial);
        }
    }

    public Optional<Manifest> installed(Version version) {
        try {
            var stored = Files.readString(dirs.version(version).resolve(MANIFEST));
            var manifest = ManifestCodec.parse(stored, key);
            return manifest.version().equals(version) ? Optional.of(manifest) : Optional.empty();
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    public boolean isIntact(Version version) {
        var manifest = installed(version);
        if (manifest.isEmpty()) {
            return false;
        }
        try {
            for (var file : manifest.get().filesFor(os)) {
                var path = dirs.version(version).resolve(file.path());
                if (Files.size(path) != file.size() || !hash(path).equals(file.sha256())) {
                    return false;
                }
            }
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    public Optional<Version> newestIntact(Set<Version> excluded) {
        try (var entries = Files.list(dirs.versions())) {
            return entries.flatMap(entry -> version(entry.getFileName().toString()))
                    .filter(version -> !excluded.contains(version))
                    .sorted(Comparator.reverseOrder())
                    .filter(this::isIntact)
                    .findFirst();
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    private static Stream<Version> version(String name) {
        try {
            return Stream.of(Version.parse(name));
        } catch (IllegalArgumentException e) {
            return Stream.empty();
        }
    }

    public void prune(State state) {
        var keep = Stream.of(state.current(), state.previous(), state.staged())
                .filter(Objects::nonNull)
                .map(Version::toString)
                .collect(Collectors.toSet());
        try (var entries = Files.list(dirs.versions())) {
            for (var entry : entries.toList()) {
                if (!keep.contains(entry.getFileName().toString())) {
                    delete(entry);
                }
            }
        } catch (IOException ignored) {
            // A locked or missing folder is retried on the next start.
        }
    }

    private void download(Manifest.Entry file, Path target, long before, long total, Progress progress)
            throws IOException {
        Files.createDirectories(target.getParent());
        var digest = digest();
        long size = 0;
        try (var input = fetcher.open(file.url()); OutputStream output = Files.newOutputStream(target)) {
            var buffer = new byte[64 * 1024];
            for (int count; (count = input.read(buffer)) >= 0; ) {
                size += count;
                if (size > file.size()) {
                    break;
                }
                output.write(buffer, 0, count);
                digest.update(buffer, 0, count);
                progress.update(before + size, total);
            }
        }
        if (size != file.size() || !HexFormat.of().formatHex(digest.digest()).equals(file.sha256())) {
            throw new IOException("Corrupted download: " + file.path());
        }
    }

    private static String hash(Path path) throws IOException {
        var digest = digest();
        try (var input = Files.newInputStream(path)) {
            var buffer = new byte[64 * 1024];
            for (int count; (count = input.read(buffer)) >= 0; ) {
                digest.update(buffer, 0, count);
            }
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private static MessageDigest digest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void delete(Path root) throws IOException {
        if (!Files.exists(root)) {
            return;
        }
        try (var paths = Files.walk(root)) {
            for (var path : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(path);
            }
        }
    }
}
