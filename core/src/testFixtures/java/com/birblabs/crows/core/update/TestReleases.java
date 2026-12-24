package com.birblabs.crows.core.update;

import com.birblabs.crows.core.Language;
import com.birblabs.crows.core.Version;
import java.io.ByteArrayInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class TestReleases implements Fetcher {
    public static final URI BASE = URI.create("https://test.invalid/channels/");

    public final KeyPair keys;
    public final List<URI> requests = new ArrayList<>();
    public boolean offline;
    public String offlineMessage = "offline";
    private final Map<URI, byte[]> content = new HashMap<>();

    public TestReleases() {
        try {
            keys = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public Manifest publish(String version) {
        return publish(version, 1);
    }

    public Manifest publish(String version, int minStarter) {
        var parsed = Version.parse(version);
        var payloads = new LinkedHashMap<String, String>();
        payloads.put("any|crows-app.jar", "app " + version);
        payloads.put("linux|lib/javafx-base.jar", "linux " + version);
        payloads.put("windows|lib/javafx-base.jar", "windows " + version);
        var files = payloads.entrySet().stream().map(payload -> {
            var key = payload.getKey().split("\\|");
            var bytes = payload.getValue().getBytes(StandardCharsets.UTF_8);
            var url = URI.create("https://test.invalid/" + version + "/" + key[0] + "/" + key[1]);
            content.put(url, bytes);
            return new Manifest.Entry(key[0], key[1], bytes.length, sha256(bytes), url);
        }).toList();
        var signed = ManifestCodec.sign(new Manifest(parsed.channel(), parsed, minStarter,
                Map.of(Language.PT_BR, List.of("Nota " + version)), files, ""), keys.getPrivate());
        content.put(channelFile(parsed.channel().id()), signed.getBytes(StandardCharsets.UTF_8));
        try {
            return ManifestCodec.parse(signed, keys.getPublic());
        } catch (ManifestException e) {
            throw new IllegalStateException(e);
        }
    }

    public static URI channelFile(String channel) {
        return BASE.resolve(channel + ".txt");
    }

    public void put(URI uri, byte[] bytes) {
        content.put(uri, bytes);
    }

    public byte[] get(URI uri) {
        return content.get(uri);
    }

    public ChannelClient client() {
        return new ChannelClient(this, BASE, keys.getPublic());
    }

    @Override
    public InputStream open(URI uri) throws IOException {
        requests.add(uri);
        if (offline) {
            throw new IOException(offlineMessage);
        }
        var bytes = content.get(uri);
        if (bytes == null) {
            throw new FileNotFoundException(uri.toString());
        }
        return new ByteArrayInputStream(bytes);
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
