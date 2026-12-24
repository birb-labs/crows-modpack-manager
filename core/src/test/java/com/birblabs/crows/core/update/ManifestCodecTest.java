package com.birblabs.crows.core.update;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.birblabs.crows.core.Channel;
import com.birblabs.crows.core.Language;
import com.birblabs.crows.core.Os;
import com.birblabs.crows.core.Version;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class ManifestCodecTest {
    private static final String HASH = "a".repeat(64);
    private static KeyPair keys;

    @BeforeAll
    static void generateKeys() throws Exception {
        keys = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
    }

    private static Manifest sample(String path) {
        return new Manifest(Channel.BETA, Version.parse("0.2.0-beta.1"), 1,
                Map.of(Language.PT_BR, List.of("Primeira linha", "Segunda linha"), Language.ES, List.of("Linea")),
                List.of(
                        new Manifest.Entry("any", path, 10, HASH, URI.create("https://example.com/a.jar")),
                        new Manifest.Entry("linux", "lib/javafx-base.jar", 20, HASH, URI.create("https://example.com/l.jar")),
                        new Manifest.Entry("windows", "lib/javafx-base.jar", 30, HASH, URI.create("https://example.com/w.jar"))),
                "");
    }

    private static String signRaw(String body) throws Exception {
        var signature = Signature.getInstance("Ed25519");
        signature.initSign(keys.getPrivate());
        signature.update(body.getBytes(StandardCharsets.UTF_8));
        return body + "signature\t" + Base64.getEncoder().encodeToString(signature.sign()) + "\n";
    }

    private static void assertRejected(String signed) {
        assertThrows(ManifestException.class, () -> ManifestCodec.parse(signed, keys.getPublic()));
    }

    @Test
    void round_trips_a_signed_manifest() throws Exception {
        var signed = ManifestCodec.sign(sample("crows-app.jar"), keys.getPrivate());
        var parsed = ManifestCodec.parse(signed, keys.getPublic());
        var expected = sample("crows-app.jar");
        assertEquals(new Manifest(expected.channel(), expected.version(), expected.minStarter(), expected.notes(),
                expected.files(), signed), parsed);
        assertEquals(List.of("any", "linux"), parsed.filesFor(Os.LINUX).stream().map(Manifest.Entry::os).toList());
    }

    @Test
    void rejects_any_changed_byte() throws Exception {
        var signed = ManifestCodec.sign(sample("crows-app.jar"), keys.getPrivate());
        assertRejected(signed.replace("0.2.0-beta.1", "0.3.0-beta.1"));
        assertRejected(signed.substring(0, signed.lastIndexOf("signature")));
        assertRejected(signed + "file\tany\tevil.jar\t1\t" + HASH + "\thttps://example.com/e.jar\n");
        var other = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        assertThrows(ManifestException.class, () -> ManifestCodec.parse(signed, other.getPublic()));
        assertRejected("");
        assertRejected("signature\t!!!\n");
    }

    @Test
    void rejects_unsafe_paths() {
        for (var path : List.of("../x.jar", "/etc/x", "lib\\x.jar", "C:x", "lib/../../x", "lib//x", "")) {
            assertRejected(ManifestCodec.sign(sample(path), keys.getPrivate()));
        }
    }

    @Test
    void rejects_a_version_outside_its_channel() throws Exception {
        assertRejected(signRaw("crows-manifest\t1\nchannel\tstable\nversion\t1.0.0-beta.1\nmin-starter\t1\n"));
    }

    @Test
    void ignores_unknown_lines() throws Exception {
        var signed = signRaw("crows-manifest\t1\nchannel\tstable\nversion\t1.0.0\nmin-starter\t1\nfuture\tx\ty\n");
        assertEquals(Version.parse("1.0.0"), ManifestCodec.parse(signed, keys.getPublic()).version());
    }

    @Test
    void reads_keys_from_base64_and_the_embedded_resource() {
        var encoder = Base64.getEncoder();
        assertEquals(keys.getPublic(), Keys.publicKey(encoder.encodeToString(keys.getPublic().getEncoded()) + "\n"));
        assertEquals(keys.getPrivate(), Keys.privateKey(encoder.encodeToString(keys.getPrivate().getEncoded())));
        assertNotNull(Keys.embedded());
    }
}
