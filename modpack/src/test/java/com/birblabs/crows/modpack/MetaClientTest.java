package com.birblabs.crows.modpack;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.birblabs.crows.account.FakeServer;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class MetaClientTest {
    private final FakeServer server = new FakeServer();
    private final MetaClient meta = new MetaClient(server.uri(), "tests");

    @AfterEach
    void stop() {
        server.close();
    }

    @Test
    void listsReleasesOnly() {
        server.json("/net.minecraft/index.json", 200, """
                {"versions":[
                  {"version":"1.20.1","type":"release","releaseTime":"2023-06-12T00:00:00+00:00"},
                  {"version":"23w31a","type":"snapshot","releaseTime":"2023-08-01T00:00:00+00:00"},
                  {"version":"1.21.1","type":"release","releaseTime":"2024-08-08T00:00:00+00:00"}]}""");

        assertEquals(List.of("1.21.1", "1.20.1"), meta.minecraft());
    }

    @Test
    void forgeVersionsFollowTheGameVersion() {
        server.json("/net.minecraftforge/index.json", 200, """
                {"versions":[
                  {"version":"47.4.20","releaseTime":"2025-03-01T00:00:00+00:00",
                   "requires":[{"uid":"net.minecraft","equals":"1.20.1"}]},
                  {"version":"52.0.1","releaseTime":"2025-04-01T00:00:00+00:00",
                   "requires":[{"uid":"net.minecraft","equals":"1.21.1"}]},
                  {"version":"47.4.10","recommended":true,"releaseTime":"2025-01-01T00:00:00+00:00",
                   "requires":[{"uid":"net.minecraft","equals":"1.20.1"}]}]}""");

        assertEquals(List.of(new MetaClient.LoaderVersion("47.4.10", true),
                new MetaClient.LoaderVersion("47.4.20", false)), meta.versions(Loader.FORGE, "1.20.1"));
    }

    @Test
    void fabricLoaderServesEveryGameVersion() {
        server.json("/net.fabricmc.fabric-loader/index.json", 200, """
                {"versions":[
                  {"version":"0.16.0","releaseTime":"2024-07-01T00:00:00+00:00",
                   "requires":[{"uid":"net.fabricmc.intermediary"}]},
                  {"version":"0.17.0","releaseTime":"2025-07-01T00:00:00+00:00",
                   "requires":[{"uid":"net.fabricmc.intermediary"}]}]}""");

        assertEquals(List.of("0.17.0", "0.16.0"),
                meta.versions(Loader.FABRIC, "1.20.1").stream().map(MetaClient.LoaderVersion::version).toList());
    }
}
