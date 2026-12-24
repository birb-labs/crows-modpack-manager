package com.birblabs.crows.core.update;

import com.birblabs.crows.core.Channel;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.PublicKey;
import java.util.Comparator;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.Stream;

public final class ChannelClient {
    private static final int MANIFEST_LIMIT = 1 << 20;

    private final Fetcher fetcher;
    private final URI base;
    private final PublicKey key;

    public ChannelClient(Fetcher fetcher, URI base, PublicKey key) {
        this.fetcher = fetcher;
        this.base = base;
        this.key = key;
    }

    public Optional<Manifest> latest(Channel selected) throws IOException {
        return latest(selected, manifest -> true);
    }

    public Optional<Manifest> latest(Channel selected, Predicate<Manifest> usable) throws IOException {
        Manifest best = null;
        for (var channel : selected.accepted()) {
            var candidate = read(channel).filter(usable);
            best = Stream.concat(Stream.ofNullable(best), candidate.stream())
                    .max(Comparator.comparing(Manifest::version))
                    .orElse(null);
        }
        return Optional.ofNullable(best);
    }

    public Optional<Manifest> firstInstall(Channel selected) throws IOException {
        return firstInstall(selected, manifest -> true);
    }

    public Optional<Manifest> firstInstall(Channel selected, Predicate<Manifest> usable) throws IOException {
        for (var channel : new Channel[] {selected, Channel.BETA, Channel.ALPHA}) {
            var found = latest(channel, usable);
            if (found.isPresent()) {
                return found;
            }
        }
        return Optional.empty();
    }

    private Optional<Manifest> read(Channel channel) throws IOException {
        try (var stream = fetcher.open(base.resolve(channel.id() + ".txt"))) {
            var signed = new String(stream.readNBytes(MANIFEST_LIMIT), StandardCharsets.UTF_8);
            var manifest = ManifestCodec.parse(signed, key);
            if (manifest.channel() != channel) {
                throw new ManifestException("Manifest published under the wrong channel");
            }
            return Optional.of(manifest);
        } catch (FileNotFoundException e) {
            return Optional.empty();
        }
    }
}
