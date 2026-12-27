package com.birblabs.crows.modpack;

import static com.birblabs.crows.modpack.Insight.State.DISABLED;
import static com.birblabs.crows.modpack.Insight.State.INSTALLED;
import static com.birblabs.crows.modpack.Insight.State.MISSING;
import static com.birblabs.crows.modpack.ModRecord.Source.CURSEFORGE;
import static com.birblabs.crows.modpack.ModRecord.Source.MODRINTH;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class InsightTest {
    @TempDir
    Path dir;

    private static ProjectRef ref(String id) {
        return new ProjectRef(MODRINTH, id);
    }

    private static ProjectVersion.Dependency needs(String id) {
        return new ProjectVersion.Dependency(id, null, "required");
    }

    private Installed mod(String id, boolean enabled, String... recordedRequirements) {
        return mod(MODRINTH, id, enabled, recordedRequirements);
    }

    private Installed mod(ModRecord.Source source, String id, boolean enabled, String... recordedRequirements) {
        var project = new Project(source, id, id, "Mod " + id, "", "", "", "", 0, 0, "", List.of(), List.of(),
                Map.of(), "", "both");
        var version = new ProjectVersion(source, source == CURSEFORGE ? id : "v" + id, id, id, "1", "release",
                "2026-01-01T00:00:00Z", "", List.of("forge"), List.of("1.20.1"),
                Arrays.stream(recordedRequirements).map(InsightTest::needs).toList(),
                new FileRef("https://example/x.jar", id + ".jar", "sha512", "ab", 1));
        try {
            var record = Files.writeString(dir.resolve(id + ".pw.toml"),
                    ModRecord.of(project, version, id + ".jar").toToml());
            return new Installed(dir.resolve(id + ".jar"), enabled, false, ModRecord.read(record), Optional.of(record));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static Map<ProjectRef, Catalog.About> libraries(String... ids) {
        return Arrays.stream(ids).collect(Collectors.toMap(InsightTest::ref,
                id -> new Catalog.About("Mod " + id, "", List.of(), true, List.of())));
    }

    @Test
    void a_required_mod_that_is_absent_or_off_is_missing() {
        var app = mod("app", true);
        var off = mod("off", false);
        var here = mod("here", true);

        var facts = Insight.of(List.of(app, off, here),
                Map.of(ref("app"), List.of(needs("gone"), needs("off"), needs("here"),
                        new ProjectVersion.Dependency("extra", null, "optional"))),
                Map.of(ref("gone"), new Catalog.About("Gone Lib", "", List.of(), false, List.of())), Map.of()).get(app.file());

        assertEquals(List.of(MISSING, DISABLED, INSTALLED), facts.required().stream().map(Insight.Link::state).toList());
        assertEquals("Gone Lib", facts.required().getFirst().title());
        assertEquals(List.of("gone", "off"), facts.missing().stream().map(link -> link.project().id()).toList());
        assertEquals(MISSING, facts.optional().getFirst().state());
    }

    @Test
    void the_files_that_depend_or_clash_are_named() {
        var app = mod("app", true, "lib");
        var lib = mod("lib", true);

        var facts = Insight.of(List.of(app, lib), Map.of(), Map.of(), Map.of());

        assertEquals("Mod app", facts.get(lib.file()).names().get(app.file()));
    }

    @Test
    void what_is_there_under_the_other_sites_name_is_not_missing() {
        var app = mod(CURSEFORGE, "99", true);
        var twin = mod("lib-mr", true);
        var titled = mod("cloth", true);

        var facts = Insight.of(List.of(app, twin, titled),
                Map.of(new ProjectRef(CURSEFORGE, "99"), List.of(needs("55"), needs("77"))),
                Map.of(new ProjectRef(CURSEFORGE, "77"),
                        new Catalog.About("Mod cloth (Fabric/Forge)", "", List.of(), false, List.of())),
                Map.of(twin.file(), new ProjectRef(CURSEFORGE, "55"))).get(app.file());

        assertTrue(facts.missing().isEmpty(), facts.missing().toString());
    }

    @Test
    void a_library_nobody_asks_for_is_unused_but_not_when_a_disabled_mod_does() {
        var app = mod("app", false);
        var used = mod("used", true);
        var alone = mod("alone", true);
        var plain = mod("plain", true);

        var facts = Insight.of(List.of(app, used, alone, plain), Map.of(ref("app"), List.of(needs("used"))),
                libraries("used", "alone"), Map.of());

        assertFalse(facts.get(used.file()).unusedLibrary());
        assertEquals(List.of(app.file()), facts.get(used.file()).dependents());
        assertTrue(facts.get(alone.file()).unusedLibrary());
        assertFalse(facts.get(plain.file()).unusedLibrary());
    }

    @Test
    void a_declared_incompatibility_shows_on_both_sides_while_both_are_on() {
        var first = mod("first", true);
        var second = mod("second", true);
        var clash = Map.of(ref("first"), List.of(new ProjectVersion.Dependency("second", null, "incompatible")));

        var facts = Insight.of(List.of(first, second), clash, Map.of(), Map.of());

        assertEquals(List.of(second.file()), facts.get(first.file()).conflicts());
        assertEquals(List.of(first.file()), facts.get(second.file()).conflicts());

        var off = mod("second", false);
        assertTrue(Insight.of(List.of(first, off), clash, Map.of(), Map.of()).get(first.file()).conflicts().isEmpty());
    }

    @Test
    void without_an_answer_from_the_sites_the_record_still_counts() {
        var app = mod("app", true, "lib");
        var folder = new Installed(dir.resolve("pack"), true, true, Optional.empty(), Optional.empty());

        var facts = Insight.of(List.of(app, folder), Map.of(), Map.of(), Map.of());

        assertEquals(List.of("lib"), facts.get(app.file()).missing().stream().map(link -> link.project().id()).toList());
        assertFalse(facts.containsKey(folder.file()));
    }

    @Test
    void the_record_tells_its_loaders_game_versions_and_side() {
        var record = mod("app", true).record().orElseThrow();

        assertEquals(List.of("forge"), record.loaders());
        assertEquals(List.of("1.20.1"), record.gameVersions());
        assertEquals("both", record.side());
    }

    @Test
    void the_enabled_copy_answers_for_a_dependency() {
        var app = mod("app", true);
        var current = mod("lib", true);
        var old = new Installed(dir.resolve("lib-old.jar.disabled"), false, false, current.record(),
                current.recordFile());

        var facts = Insight.of(List.of(app, old, current), Map.of(ref("app"), List.of(needs("lib"),
                new ProjectVersion.Dependency("lib", null, "incompatible"))), Map.of(), Map.of()).get(app.file());

        assertTrue(facts.missing().isEmpty(), facts.missing().toString());
        assertEquals(List.of(current.file()), facts.conflicts());
    }

    @Test
    void what_could_be_a_file_without_a_record_is_not_called_missing() {
        var app = mod("app", true, "lib");
        var unknown = new Installed(dir.resolve("lib.jar"), true, false, Optional.empty(), Optional.empty());

        var link = Insight.of(List.of(app, unknown), Map.of(), Map.of(), Map.of()).get(app.file()).required()
                .getFirst();
        var named = Insight.of(List.of(app, unknown), Map.of(),
                Map.of(ref("lib"), new Catalog.About("Lib", "", List.of(), false, List.of())), Map.of()).get(app.file());

        assertEquals(Insight.State.UNKNOWN, link.state());
        assertTrue(Insight.of(List.of(app, unknown), Map.of(), Map.of(), Map.of()).get(app.file()).missing().isEmpty());
        assertEquals(List.of("lib"), named.missing().stream().map(found -> found.project().id()).toList());
    }

    @Test
    void a_site_that_does_not_answer_raises_no_warning() {
        var forge = mod(CURSEFORGE, "99", true, "306612");
        var fabric = mod("fabric", true);

        var facts = Insight.of(List.of(forge, fabric), Map.of(ref("fabric"), List.of()), libraries("fabric"), Map.of());

        assertTrue(facts.get(forge.file()).missing().isEmpty());
        assertFalse(facts.get(fabric.file()).unusedLibrary());

        var silent = mod(CURSEFORGE, "88", true);
        assertFalse(Insight.of(List.of(silent, fabric), Map.of(ref("fabric"), List.of()), libraries("fabric"),
                Map.of()).get(fabric.file()).unusedLibrary());
    }
}
