package com.birblabs.crows.modpack;

import com.birblabs.crows.core.AtomicFiles;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Sums of files. An instance reads each file once unless it changes. */
public final class Sums {
    private static final int MIX = 0x5bd1e995;

    private static final Gson GSON = new Gson();

    private interface Read<T> {
        T of(Path file) throws IOException;
    }

    private record Kept(long size, long modified, String sum) {}

    private final Map<String, Kept> known = new ConcurrentHashMap<>();
    private final Path store;
    private volatile boolean changed;

    public Sums() {
        this.store = null;
    }

    /** Remembers the sums in a file, so the next run does not read every file again. */
    public Sums(Path store) {
        this.store = store;
        try {
            Map<String, Kept> saved = GSON.fromJson(Files.readString(store), new TypeToken<Map<String, Kept>>() {});
            if (saved != null) {
                saved.forEach((key, kept) -> {
                    var file = Path.of(key.substring(key.indexOf('|') + 1));
                    if (kept != null && kept.sum() != null && Files.exists(file)) {
                        known.put(key, kept);
                    }
                });
            }
        } catch (IOException | RuntimeException e) {
            // A missing or damaged store only means reading the files once more.
        }
    }

    public synchronized void save() {
        if (store == null || !changed) {
            return;
        }
        changed = false;
        try {
            Files.createDirectories(store.getParent());
            var temporary = Files.createTempFile(store.getParent(), "sums", ".tmp");
            try {
                Files.writeString(temporary, GSON.toJson(known));
                AtomicFiles.move(temporary, store, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(temporary);
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    public static String of(Path file, String format) throws IOException {
        var algorithm = switch (format) {
            case "sha512" -> "SHA-512";
            case "sha1" -> "SHA-1";
            case "md5" -> "MD5";
            default -> throw new ModrinthException("bad_download");
        };
        try (var input = Files.newInputStream(file)) {
            var digest = MessageDigest.getInstance(algorithm);
            var buffer = new byte[1 << 16];
            for (int read; (read = input.read(buffer)) > 0; ) {
                digest.update(buffer, 0, read);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** How CurseForge recognises a file: MurmurHash2 of its bytes without tabs, line breaks and spaces. */
    public static long fingerprint(Path file) throws IOException {
        var data = Files.readAllBytes(file);
        var length = 0;
        for (var value : data) {
            if (value != 9 && value != 10 && value != 13 && value != 32) {
                data[length++] = value;
            }
        }
        var hash = 1 ^ length;
        var at = 0;
        for (; at + 4 <= length; at += 4) {
            var block = little(data, at, 4) * MIX;
            block ^= block >>> 24;
            hash = hash * MIX ^ block * MIX;
        }
        if (at < length) {
            hash = (hash ^ little(data, at, length - at)) * MIX;
        }
        hash ^= hash >>> 13;
        hash *= MIX;
        return Integer.toUnsignedLong(hash ^ hash >>> 15);
    }

    public String cached(Path file, String format) throws IOException {
        return cached(format, file, path -> of(path, format));
    }

    public Map<Path, String> cached(List<Path> files, String format) throws IOException {
        return all(files, file -> cached(file, format));
    }

    public long cachedFingerprint(Path file) throws IOException {
        return Long.parseLong(cached("print", file, path -> Long.toString(fingerprint(path))));
    }

    public Map<Path, Long> fingerprints(List<Path> files) throws IOException {
        return all(files, this::cachedFingerprint);
    }

    private String cached(String kind, Path file, Read<String> read) throws IOException {
        var key = kind + "|" + file.toAbsolutePath();
        var size = Files.size(file);
        var modified = Files.getLastModifiedTime(file).toMillis();
        var kept = known.get(key);
        if (kept == null || kept.size() != size || kept.modified() != modified) {
            kept = new Kept(size, modified, read.of(file));
            known.put(key, kept);
            changed = true;
        }
        return kept.sum();
    }

    // Several files are read at once; a large instance has hundreds.
    private static <T> Map<Path, T> all(List<Path> files, Read<T> read) throws IOException {
        try {
            var found = files.parallelStream().distinct().collect(Collectors.toConcurrentMap(Function.identity(),
                    file -> {
                        try {
                            return read.of(file);
                        } catch (IOException e) {
                            throw new UncheckedIOException(e);
                        }
                    }));
            var ordered = new LinkedHashMap<Path, T>();
            files.forEach(file -> ordered.put(file, found.get(file)));
            return ordered;
        } catch (UncheckedIOException e) {
            throw e.getCause();
        }
    }

    private static int little(byte[] data, int from, int count) {
        var value = 0;
        for (var i = 0; i < count; i++) {
            value |= (data[from + i] & 0xff) << 8 * i;
        }
        return value;
    }
}
