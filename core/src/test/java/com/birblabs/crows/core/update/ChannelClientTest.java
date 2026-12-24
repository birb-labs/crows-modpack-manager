package com.birblabs.crows.core.update;

import static com.birblabs.crows.core.Channel.BETA;
import static com.birblabs.crows.core.Channel.STABLE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.birblabs.crows.core.Version;
import java.io.IOException;
import org.junit.jupiter.api.Test;

class ChannelClientTest {
    private final TestReleases releases = new TestReleases();

    private static Version version(Manifest manifest) {
        return manifest.version();
    }

    @Test
    void picks_the_highest_version_among_accepted_channels() throws IOException {
        releases.publish("1.0.0");
        releases.publish("1.1.0-beta.1");
        releases.publish("0.9.0-alpha.1");
        assertEquals("1.1.0-beta.1", version(releases.client().latest(BETA).orElseThrow()).toString());
        assertEquals("1.0.0", version(releases.client().latest(STABLE).orElseThrow()).toString());
    }

    @Test
    void missing_channel_file_means_empty_channel() throws IOException {
        assertTrue(releases.client().latest(STABLE).isEmpty());
    }

    @Test
    void network_and_signature_errors_propagate() {
        releases.offline = true;
        assertThrows(IOException.class, () -> releases.client().latest(STABLE));
        releases.offline = false;
        releases.put(TestReleases.channelFile("stable"), "garbage".getBytes());
        assertThrows(ManifestException.class, () -> releases.client().latest(STABLE));
    }

    @Test
    void rejects_a_manifest_published_under_another_channel() {
        releases.publish("1.0.0-beta.1");
        releases.put(TestReleases.channelFile("stable"), releases.get(TestReleases.channelFile("beta")));
        assertThrows(ManifestException.class, () -> releases.client().latest(STABLE));
    }

    @Test
    void first_install_falls_back_to_beta_then_alpha() throws IOException {
        assertTrue(releases.client().firstInstall(STABLE).isEmpty());
        releases.publish("0.1.0-alpha.1");
        assertEquals("0.1.0-alpha.1", version(releases.client().firstInstall(STABLE).orElseThrow()).toString());
        releases.publish("0.1.0-beta.1");
        assertEquals("0.1.0-beta.1", version(releases.client().firstInstall(STABLE).orElseThrow()).toString());
    }
}
