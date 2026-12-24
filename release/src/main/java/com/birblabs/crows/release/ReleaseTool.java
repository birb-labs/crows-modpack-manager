package com.birblabs.crows.release;

import com.birblabs.crows.core.Language;
import com.birblabs.crows.core.Protocol;
import com.birblabs.crows.core.Version;
import com.birblabs.crows.core.update.Keys;
import com.birblabs.crows.core.update.Manifest;
import com.birblabs.crows.core.update.ManifestCodec;
import com.birblabs.crows.core.update.ManifestException;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.PublicKey;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

public final class ReleaseTool {
    private static final String KEY_VARIABLE = "CROWS_SIGNING_KEY";
    private static final String MAVEN = "https://repo1.maven.org/maven2/org/openjfx/";
    private static final Pattern JAVAFX = Pattern.compile("(javafx-[a-z]+)-([0-9.]+)-[a-z]+\\.jar");

    private ReleaseTool() {
    }

    public static void main(String[] args) throws IOException {
        run(args, System.getenv(KEY_VARIABLE), Keys.embedded());
    }

    static void run(String[] args, String signingKey, PublicKey expected) throws IOException {
        if (args.length == 0 || !args[0].equals("manifest") || args.length % 2 == 0) {
            throw new IllegalArgumentException(
                    "usage: manifest --version <v> --assets <dir> --url-base <url> --notes <dir> --out <file>");
        }
        if (signingKey == null || signingKey.isBlank()) {
            throw new IllegalStateException(KEY_VARIABLE + " is not set");
        }
        var options = new HashMap<String, String>();
        for (var i = 1; i < args.length; i += 2) {
            options.put(args[i], args[i + 1]);
        }
        var version = Version.parse(required(options, "--version"));
        var assets = Path.of(required(options, "--assets"));
        var files = new ArrayList<Manifest.Entry>();
        files.add(entry("any", "crows-app.jar", assets.resolve("crows-app.jar"),
                URI.create(required(options, "--url-base") + "crows-app.jar")));
        for (var system : List.of("linux", "windows")) {
            files.addAll(libraries(system, assets.resolve("javafx").resolve(system)));
        }
        var manifest = new Manifest(version.channel(), version, Protocol.STARTER,
                notes(Path.of(required(options, "--notes"))), files, "");
        var out = Path.of(required(options, "--out"));
        Files.createDirectories(out.toAbsolutePath().getParent());
        var signed = ManifestCodec.sign(manifest, Keys.privateKey(signingKey));
        try {
            ManifestCodec.parse(signed, expected);
        } catch (ManifestException e) {
            throw new IllegalStateException(KEY_VARIABLE + " does not match the key shipped in the program", e);
        }
        Files.writeString(out, signed);
    }

    private static String required(Map<String, String> options, String name) {
        var value = options.get(name);
        if (value == null) {
            throw new IllegalArgumentException("Missing " + name);
        }
        return value;
    }

    private static List<Manifest.Entry> libraries(String system, Path directory) throws IOException {
        var entries = new ArrayList<Manifest.Entry>();
        try (var jars = Files.list(directory)) {
            for (var jar : jars.sorted().toList()) {
                var name = jar.getFileName().toString();
                var match = JAVAFX.matcher(name);
                if (!match.matches()) {
                    throw new IOException("Unexpected library: " + name);
                }
                entries.add(entry(system, "lib/" + match.group(1) + ".jar", jar,
                        URI.create(MAVEN + match.group(1) + "/" + match.group(2) + "/" + name)));
            }
        }
        if (entries.isEmpty()) {
            throw new IOException("No libraries for " + system);
        }
        return entries;
    }

    private static Map<Language, List<String>> notes(Path directory) throws IOException {
        var notes = new EnumMap<Language, List<String>>(Language.class);
        for (var language : Language.values()) {
            var file = directory.resolve(language.tag() + ".txt");
            if (Files.exists(file)) {
                notes.put(language, Files.readAllLines(file).stream().filter(line -> !line.isBlank()).toList());
            }
        }
        return notes;
    }

    private static Manifest.Entry entry(String system, String path, Path file, URI url) throws IOException {
        var bytes = Files.readAllBytes(file);
        try {
            var hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
            return new Manifest.Entry(system, path, bytes.length, hash, url);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
