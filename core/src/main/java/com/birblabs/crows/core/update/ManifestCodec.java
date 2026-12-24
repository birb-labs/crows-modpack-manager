package com.birblabs.crows.core.update;

import com.birblabs.crows.core.Channel;
import com.birblabs.crows.core.Language;
import com.birblabs.crows.core.Version;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class ManifestCodec {
    private static final String HEADER = "crows-manifest\t1";
    private static final String SIGNATURE = "signature\t";
    private static final Set<String> SYSTEMS = Set.of("any", "linux", "windows");

    private ManifestCodec() {
    }

    public static String sign(Manifest manifest, PrivateKey key) {
        var body = new StringBuilder(HEADER).append('\n');
        line(body, "channel", manifest.channel().id());
        line(body, "version", manifest.version().toString());
        line(body, "min-starter", Integer.toString(manifest.minStarter()));
        for (var language : Language.values()) {
            for (var note : manifest.notes().getOrDefault(language, List.of())) {
                line(body, "note", language.tag(), note);
            }
        }
        for (var file : manifest.files()) {
            line(body, "file", file.os(), file.path(), Long.toString(file.size()), file.sha256(),
                    file.url().toString());
        }
        try {
            var signature = Signature.getInstance("Ed25519");
            signature.initSign(key);
            signature.update(body.toString().getBytes(StandardCharsets.UTF_8));
            return body + SIGNATURE + Base64.getEncoder().encodeToString(signature.sign()) + "\n";
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    public static Manifest parse(String signed, PublicKey key) throws ManifestException {
        var body = verifiedBody(signed, key);
        var lines = body.split("\n");
        if (!lines[0].equals(HEADER)) {
            throw new ManifestException("Unsupported manifest format");
        }
        try {
            return read(lines, signed);
        } catch (RuntimeException e) {
            throw new ManifestException("Malformed manifest: " + e.getMessage());
        }
    }

    private static String verifiedBody(String signed, PublicKey key) throws ManifestException {
        var start = signed.lastIndexOf("\n" + SIGNATURE) + 1;
        if (start == 0 || signed.indexOf('\n', start) != signed.length() - 1) {
            throw new ManifestException("Missing signature");
        }
        var body = signed.substring(0, start);
        try {
            var signature = Signature.getInstance("Ed25519");
            signature.initVerify(key);
            signature.update(body.getBytes(StandardCharsets.UTF_8));
            var encoded = signed.substring(start + SIGNATURE.length(), signed.length() - 1);
            if (!signature.verify(Base64.getDecoder().decode(encoded))) {
                throw new ManifestException("Invalid signature");
            }
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new ManifestException("Invalid signature");
        }
        return body;
    }

    private static Manifest read(String[] lines, String signed) throws ManifestException {
        Channel channel = null;
        Version version = null;
        var minStarter = 1;
        var notes = new EnumMap<Language, List<String>>(Language.class);
        var files = new ArrayList<Manifest.Entry>();
        for (var line : lines) {
            var fields = line.split("\t", -1);
            switch (fields[0]) {
                case "channel" -> channel = Channel.fromId(fields[1]).orElseThrow();
                case "version" -> version = Version.parse(fields[1]);
                case "min-starter" -> minStarter = Integer.parseInt(fields[1]);
                case "note" -> Language.fromTag(fields[1]).ifPresent(
                        language -> notes.computeIfAbsent(language, unused -> new ArrayList<>()).add(fields[2]));
                case "file" -> files.add(entry(fields));
                default -> {
                }
            }
        }
        if (channel == null || version == null || version.channel() != channel) {
            throw new ManifestException("Version does not match the channel");
        }
        return new Manifest(channel, version, minStarter, Map.copyOf(notes), List.copyOf(files), signed);
    }

    private static Manifest.Entry entry(String[] fields) throws ManifestException {
        var path = fields[2];
        var unsafe = path.contains("\\") || path.contains(":")
                || Arrays.stream(path.split("/", -1)).anyMatch(part -> part.isEmpty() || part.matches("\\.+"));
        var size = Long.parseLong(fields[3]);
        if (unsafe || size < 0 || !SYSTEMS.contains(fields[1]) || !fields[4].matches("[0-9a-f]{64}")) {
            throw new ManifestException("Invalid file entry: " + path);
        }
        return new Manifest.Entry(fields[1], path, size, fields[4], URI.create(fields[5]));
    }

    private static void line(StringBuilder body, String... fields) {
        for (var field : fields) {
            if (field.indexOf('\t') >= 0 || field.indexOf('\n') >= 0 || field.indexOf('\r') >= 0) {
                throw new IllegalArgumentException("Manifest fields cannot contain tabs or line breaks");
            }
        }
        body.append(String.join("\t", fields)).append('\n');
    }
}
