package com.birblabs.crows.modpack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class HistoryDiffTest {
    private static History.Item recorded(String id, String filename, String version, boolean enabled) {
        var toml = """
                filename = '%s'
                name = '%s'
                [update.modrinth]
                mod-id = '%s'
                version = '%s'""".formatted(filename, id.toUpperCase(), id, version);
        return new History.Item(ContentKind.MOD, filename, enabled, toml, id, null, 1);
    }

    private static History.Item kept(String filename, String blob) {
        return new History.Item(ContentKind.MOD, filename, true, null, null, blob, 1);
    }

    private static History.Snapshot snapshot(List<History.Item> items) {
        return new History.Snapshot("1.20.1", "FORGE", "47", items, Map.of());
    }

    @Test
    void tellsAddedRemovedUpdatedAndSwitched() {
        var from = snapshot(List.of(recorded("a", "a-1.jar", "1", true), recorded("b", "b.jar", "1", true),
                recorded("c", "c.jar", "1", true), recorded("d", "d.jar", "1", false), kept("own.jar", "x")));
        var to = snapshot(List.of(recorded("a", "a-2.jar", "2", true), recorded("c", "c.jar", "1", false),
                recorded("d", "d.jar", "1", true), recorded("e", "e.jar", "1", true), kept("own.jar", "y")));

        var log = HistoryDiff.between(from, to);

        assertEquals(List.of("E"), log.added());
        assertEquals(List.of("B"), log.removed());
        assertEquals(List.of(new HistoryDiff.Update("A", "a-1.jar", "a-2.jar"),
                new HistoryDiff.Update("own.jar", "own.jar", "own.jar")), log.updated());
        assertEquals(List.of("D"), log.enabled());
        assertEquals(List.of("C"), log.disabled());
        assertEquals(List.of(), log.files());
        assertEquals(Optional.empty(), log.platform());
    }

    @Test
    void aFileNamedOnOnlyOneSideIsStillTheSameOne() {
        var log = HistoryDiff.between(snapshot(List.of(kept("a.jar", "x"))),
                snapshot(List.of(recorded("a", "a.jar", "1", true))));

        assertTrue(log.isEmpty());
    }

    @Test
    void tellsWhichFilesAndWhichPlatformChanged() {
        var from = new History.Snapshot("1.20.1", "FORGE", "47", List.of(),
                Map.of("config/a.toml", "1", "config/gone.toml", "1", "options.txt", "1", History.ORGANIZE, "1"));
        var to = new History.Snapshot("1.21", "FABRIC", "0.16", List.of(),
                Map.of("config/a.toml", "2", "config/new.toml", "1", "options.txt", "1", History.ORGANIZE, "2"));

        var log = HistoryDiff.between(from, to);

        assertEquals(List.of("config/a.toml", "config/gone.toml", "config/new.toml", "crows-organize.json"),
                log.files());
        assertEquals(Optional.of(new HistoryDiff.Update("", "1.20.1 Forge 47", "1.21 Fabric 0.16")),
                log.platform());
        assertTrue(HistoryDiff.between(from, from).isEmpty());
    }

    @Test
    void tellsWhichUpdateLocksChanged() {
        var open = recorded("a", "a.jar", "1", true);
        var shut = new History.Item(ContentKind.MOD, "a.jar", true,
                "x-prismlauncher-lock-update = true\n" + open.record(), "a", null, 1);

        assertEquals(List.of("A"), HistoryDiff.between(snapshot(List.of(open)), snapshot(List.of(shut))).locked());
        assertEquals(List.of("A"), HistoryDiff.between(snapshot(List.of(shut)), snapshot(List.of(open))).unlocked());
    }
}
