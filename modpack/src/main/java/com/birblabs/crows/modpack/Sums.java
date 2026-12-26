package com.birblabs.crows.modpack;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Sums of files. An instance reads each file once unless it changes. */
public final class Sums {
    private static final int MIX = 0x5bd1e995;

    private final Map<String, String> known = new ConcurrentHashMap<>();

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
        var key = format + "|" + file + "|" + Files.size(file) + "|" + Files.getLastModifiedTime(file).toMillis();
        var sum = known.get(key);
        if (sum == null) {
            sum = of(file, format);
            known.put(key, sum);
        }
        return sum;
    }

    public long cachedFingerprint(Path file) throws IOException {
        var key = "print|" + file + "|" + Files.size(file) + "|" + Files.getLastModifiedTime(file).toMillis();
        var sum = known.get(key);
        if (sum == null) {
            sum = Long.toString(fingerprint(file));
            known.put(key, sum);
        }
        return Long.parseLong(sum);
    }

    private static int little(byte[] data, int from, int count) {
        var value = 0;
        for (var i = 0; i < count; i++) {
            value |= (data[from + i] & 0xff) << 8 * i;
        }
        return value;
    }
}
