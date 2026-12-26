package com.birblabs.crows.modpack;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.birblabs.crows.modpack.Checkup.Finding;
import com.birblabs.crows.modpack.Checkup.Level;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CheckupTest {
    @TempDir
    Path dir;

    private Loader loader = Loader.FABRIC;
    private String minecraft = "1.20.1";
    private String loaderVersion = "0.15.11";
    private PrismSetup.Setup setup = setup(17, 4096, 512);
    private List<Integer> majors = List.of(17);

    private static PrismSetup.Setup setup(Integer java, int max, int min, String... args) {
        return new PrismSetup.Setup(Optional.ofNullable(java), max, min, List.of(args), 16384, false, false);
    }

    private Instance instance() {
        return new Instance(dir, "A", "default", minecraft, Optional.ofNullable(loader), loaderVersion);
    }

    private Path game(String path, String text) {
        try {
            var file = dir.resolve("minecraft").resolve(path);
            Files.createDirectories(file.getParent());
            return Files.writeString(file, text);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private Path jar(String name, Object... entries) {
        return Jars.jar(dir.resolve("minecraft/mods").resolve(name), entries);
    }

    private Path fabric(String id, String more) {
        return jar(id + ".jar", "fabric.mod.json",
                "{\"id\":\"" + id + "\",\"version\":\"1.0.0\"" + (more.isEmpty() ? "" : "," + more) + "}");
    }

    private Path forge(String id, String version, String dependencies) {
        return jar(id + ".jar", "META-INF/mods.toml", "license=\"MIT\"\n[[mods]]\nmodId=\"" + id + "\"\nversion=\""
                + version + "\"\n" + dependencies);
    }

    private static String needs(String owner, String id, String range) {
        return "[[dependencies." + owner + "]]\nmodId=\"" + id + "\"\nmandatory=true\nversionRange=\"" + range + "\"\n";
    }

    private List<Finding> run() {
        return Checkup.run(instance(), Library.list(instance(), ContentKind.MOD), setup, majors, new Sums());
    }

    private static List<String> names(Finding finding) {
        return finding.files().stream().map(file -> file.getFileName().toString()).toList();
    }

    private List<String> keys() {
        return run().stream().map(Finding::key).toList();
    }

    private Finding only() {
        var found = run();
        assertEquals(1, found.size(), found.toString());
        return found.getFirst();
    }

    @Test
    void aSoundPackSaysNothing() {
        fabric("fabric-api", "\"provides\":[\"fabric\"]");
        fabric("a", "\"depends\":{\"minecraft\":\"~1.20\",\"fabric\":\"*\",\"fabricloader\":\">=0.15\","
                + "\"java\":\">=17\",\"mixinextras\":\"*\"},\"breaks\":{\"optifabric\":\"*\"}");
        jar("library.jar", "x.class", "");
        game("config/a.json", "// a comment\n{\"a\":1}");
        game("options.txt", "key_key.forward:key.keyboard.w\nkey_key.back:key.keyboard.s\n");

        assertEquals(List.of(), run());
    }

    @Test
    void aModThatComesInsideAnotherJarCounts() {
        loader = Loader.FORGE;
        loaderVersion = "47.4.10";
        jar("kotlin.jar", "META-INF/jarjar/metadata.json", "{\"jars\":[{\"path\":\"META-INF/jarjar/k.jar\"}]}",
                "META-INF/jarjar/k.jar", Jars.bytes("META-INF/mods.toml", "[[mods]]\nmodId=\"kff\"\nversion=\"4\"\n"));
        forge("a", "1.0", needs("a", "kff", "[4,)") + needs("a", "connectormod", "*"));
        jar("connector.jar", "META-INF/MANIFEST.MF",
                "Manifest-Version: 1.0\r\nEmbedded-Dependencies-Mod: META-INF/jarjar/c.jar\r\n",
                "META-INF/jarjar/c.jar",
                Jars.bytes("META-INF/mods.toml", "[[mods]]\nmodId=\"connectormod\"\nversion=\"1\"\n"));
        fabric("f", "\"depends\":{\"fabric-api\":\"*\",\"minecraft\":\"1.21\"}");

        assertEquals(List.of(), run());
    }

    @Test
    void theExceptionsForgeAndNeoForgeMake() {
        loader = Loader.NEOFORGE;
        minecraft = "1.21.1";
        loaderVersion = "21.1.230";
        majors = List.of(21);
        setup = setup(21, 4096, 512);
        jar("a.jar", "META-INF/neoforge.mods.toml", "[[mods]]\nmodId=\"a\"\n"
                + "[[dependencies.a]]\nmodId=\"minecraft\"\nversionRange=\"[1.21, 1.21.1)\"\n"
                + "[[dependencies.a]]\nmodId=\"neoforge\"\nversionRange=\"[21.0.0,21.1)\"\n");
        assertEquals(List.of(), run());

        loader = Loader.FORGE;
        minecraft = "1.20.1";
        loaderVersion = "47.4.10";
        setup = setup(17, 4096, 512);
        majors = List.of(17);
        jar("a.jar", "META-INF/mods.toml",
                "[[mods]]\nmodId=\"a\"\n" + needs("a", "forge", "[47.1,47.2)"));
        assertEquals(List.of(), run());
    }

    @Test
    void onlyOldForgeRefusesARepeatedMod() {
        fabric("a", "");
        Jars.jar(dir.resolve("minecraft/mods/a-copy.jar"), "fabric.mod.json", "{\"id\":\"a\",\"version\":\"2\"}");
        assertEquals("duplicate_unused", only().key());
        assertEquals(Level.WARNING, only().level());

        loader = Loader.FORGE;
        minecraft = "1.12.2";
        majors = List.of(8);
        setup = setup(8, 4096, 512);
        jar("a.jar", "mcmod.info", "[{\"modid\":\"a\"}]");
        jar("a-copy.jar", "mcmod.info", "[{\"modid\":\"a\"}]");
        assertEquals("duplicate", only().key());
        assertEquals(Level.PROBLEM, only().level());
    }

    @Test
    void aRuleAboutSeveralCopiesNeedsAllOfThem() {
        fabric("a", "\"breaks\":{\"inner\":\"<2\"}");
        jar("old.jar", "fabric.mod.json", "{\"id\":\"old\",\"version\":\"1\",\"jars\":[{\"file\":\"i.jar\"}]}",
                "i.jar", Jars.bytes("fabric.mod.json", "{\"id\":\"inner\",\"version\":\"1\"}"));
        jar("new.jar", "fabric.mod.json", "{\"id\":\"inner\",\"version\":\"3\"}");

        assertEquals(List.of(), run());
    }

    @Test
    void brokenAndRepeatedJars() {
        fabric("a", "");
        Jars.jar(dir.resolve("minecraft/mods/a-copy.jar"), "fabric.mod.json", "{\"id\":\"a\",\"version\":\"2\"}");
        game("mods/cut.jar", "half a file");
        game("mods/off.jar.disabled", "half a file");

        var found = run();

        assertEquals(List.of("broken", "duplicate_unused"), found.stream().map(Finding::key).toList());
        assertEquals(List.of("cut.jar"), names(found.getFirst()));
        assertEquals(List.of("a-copy.jar", "a.jar"), names(found.getLast()));
        assertEquals(List.of("a"), found.getLast().args());
        assertEquals(Level.WARNING, found.getLast().level());
    }

    @Test
    void aJarForAnotherLoaderIsLeftOutAndAsksForNothing() {
        forge("b", "1.0", needs("b", "missing", "*"));

        var found = only();

        assertEquals("loader", found.key());
        assertEquals(Level.WARNING, found.level());
        assertEquals(List.of("b.jar", "Fabric"), found.args());
    }

    @Test
    void connectorAndQuiltReadFabricJars() {
        loader = Loader.FORGE;
        loaderVersion = "47.4.10";
        fabric("a", "");
        assertEquals(List.of("loader"), keys());
        forge("connector", "1.0", "");
        assertEquals(List.of(), keys());

        loader = Loader.QUILT;
        assertEquals(List.of("loader"), keys());
    }

    @Test
    void theGameAndLoaderVersionsAreChecked() {
        fabric("a", "\"depends\":{\"minecraft\":\"1.21.x\",\"fabricloader\":\">=0.16\"}");

        var found = run();

        assertEquals(List.of("minecraft", "loader_version"), found.stream().map(Finding::key).toList());
        assertEquals(List.of("a", "1.21.x", "1.20.1"), found.getFirst().args());
        assertEquals(List.of("a", ">=0.16", "0.15.11"), found.getLast().args());

        minecraft = "24w14a";
        loaderVersion = "";
        assertEquals(List.of(), keys());
    }

    @Test
    void aMissingDependencyCanBeSearchedAndADisabledOneTurnedOn() throws IOException {
        fabric("a", "\"depends\":{\"b\":\"*\",\"c\":\"*\"}");
        var c = fabric("c", "");
        Files.move(c, c.resolveSibling("c.jar.disabled"));

        var found = run();

        assertEquals(List.of("missing", "disabled"), found.stream().map(Finding::key).toList());
        assertEquals("b", found.getFirst().missing());
        assertEquals(List.of("a", "b"), found.getFirst().args());
        assertEquals(List.of("a.jar", "c.jar.disabled"), names(found.getLast()));
    }

    @Test
    void aNestedOrProvidedModIsPresent() {
        fabric("a", "\"depends\":{\"inner\":\"*\",\"alias\":\"*\"}");
        jar("outer.jar", "fabric.mod.json",
                "{\"id\":\"outer\",\"version\":\"1\",\"provides\":[\"alias\"],\"jars\":[{\"file\":\"i.jar\"}]}",
                "i.jar", Jars.bytes("fabric.mod.json", "{\"id\":\"inner\",\"version\":\"1\"}"));

        assertEquals(List.of(), run());
    }

    @Test
    void dependencyVersions() {
        fabric("b", "");
        fabric("a", "\"depends\":{\"b\":\">=2\"}");

        var found = only();

        assertEquals("dependency_version", found.key());
        assertEquals(List.of("a", "b", ">=2", "1.0.0"), found.args());
        assertEquals(List.of("a.jar", "b.jar"), names(found));

        fabric("a", "\"depends\":{\"b\":\">=abc\"}");
        assertEquals(List.of(), run());
    }

    @Test
    void breaksAndConflicts() {
        fabric("b", "\"breaks\":{\"a\":\"*\"}");
        fabric("a", "\"breaks\":{\"b\":\"<2\",\"a\":\"*\"},\"conflicts\":{\"c\":\"*\",\"d\":\"*\"}");
        fabric("c", "");

        var found = run();

        assertEquals(List.of("breaks", "conflicts"), found.stream().map(Finding::key).toList());
        assertEquals(List.of(Level.PROBLEM, Level.WARNING), found.stream().map(Finding::level).toList());
    }

    @Test
    void forgeRanges() {
        loader = Loader.FORGE;
        loaderVersion = "47.1.0";
        forge("b", "1.20.1-2.0", "");
        forge("a", "1.0", needs("a", "forge", "[47.2,)") + needs("a", "minecraft", "[1.20.1,1.21)")
                + needs("a", "b", "[2,)"));

        var found = run();

        assertEquals(List.of("loader_version", "dependency_version"), found.stream().map(Finding::key).toList());
    }

    @Test
    void theJavaPrismWillUse() {
        fabric("a", "\"depends\":{\"java\":\">=21\"}");

        var found = only();
        assertEquals("mod_java", found.key());
        assertEquals(List.of("a", ">=21", "17"), found.args());

        setup = setup(8, 4096, 512);
        var both = run();
        assertEquals(List.of("java", "mod_java"), both.stream().map(Finding::key).toList());
        assertEquals(List.of("8", "1.20.1", "17"), both.getFirst().args());

        setup = new PrismSetup.Setup(Optional.of(8), 4096, 512, List.of(), 16384, true, false);
        assertEquals(Level.WARNING, run().stream().filter(finding -> finding.key().equals("java")).findFirst()
                .orElseThrow().level());

        fabric("a", "\"depends\":{\"java\":\">=17\"}");
        setup = setup(null, 4096, 512);
        assertEquals(List.of(), run());
    }

    @Test
    void argumentsThatStopTheJava() {
        setup = setup(17, 4096, 512, "-XX:+UseConcMarkSweepGC", "-XX:+CMSIncrementalMode", "-XX:+ZGenerational",
                "-XX:+UseG1GC");
        assertEquals(List.of("-XX:+UseConcMarkSweepGC", "-XX:+CMSIncrementalMode", "-XX:+ZGenerational"),
                run().stream().map(finding -> finding.args().getFirst()).toList());

        setup = setup(17, 4096, 512, "-XX:+IgnoreUnrecognizedVMOptions", "-XX:+ZGenerational");
        assertEquals(List.of(), run());

        majors = List.of(8);
        minecraft = "1.12.2";
        setup = setup(null, 4096, 512, "--add-opens=java.base/java.lang=ALL-UNNAMED", "-XX:+UseZGC", "-XX:PermSize=1m");
        assertEquals(List.of("java_argument", "java_argument"), keys());
    }

    @Test
    void memory() {
        setup = setup(17, 14000, 512);
        assertEquals(List.of("memory_high"), keys());
        setup = setup(17, 1024, 2048);
        assertEquals(List.of("memory_min"), keys());
        setup = setup(17, 4096, 512, "-Xmx2G");
        assertEquals(List.of("xmx"), keys());

        for (var i = 0; i < 50; i++) {
            jar("m" + i + ".jar", "x", "");
        }
        setup = setup(17, 1536, 512);
        assertEquals(List.of("memory_low"), keys());
        assertEquals(List.of("1536", "50"), only().args());
    }

    @Test
    void aFileThatNoLongerMatchesItsRecord() {
        var file = fabric("a", "");
        game("mods/.index/a.pw.toml", "filename='a.jar'\nname='A'\n[download]\nhash-format='sha1'\nhash='00'\n");

        var found = only();

        assertEquals("modified", found.key());
        assertEquals(List.of(file), found.files());
    }

    @Test
    void settingsThatDoNotParse() {
        game("config/sub/a.json", "{\"a\":");
        game("config/b.toml", "[x");

        var found = run();

        assertEquals(List.of("config", "config"), found.stream().map(Finding::key).toList());
        assertEquals("config/b.toml", found.getFirst().setting());
        assertEquals("config/sub/a.json", found.getLast().setting());
    }

    @Test
    void oneKeyForSeveralActions() {
        game("options.txt", """
                key_key.forward:key.keyboard.w
                key_key.map:key.keyboard.m
                key_key.mute:key.keyboard.m
                key_key.other:key.keyboard.m:CONTROL
                key_key.a:key.keyboard.unknown
                key_key.b:key.keyboard.unknown
                key_key.debug.reload:key.keyboard.w
                key_key.old:0
                key_key.older:0
                lang:en_us
                """);

        var found = only();

        assertEquals("keys", found.key());
        assertEquals(Level.NOTE, found.level());
        assertEquals(List.of("M", "key.map, key.mute"), found.args());
        assertEquals("options.txt", found.setting());
    }

    @Test
    void modsThatReserveAllRights() {
        fabric("a", "\"license\":\"All-Rights-Reserved\",\"name\":\"Alpha\"");
        fabric("b", "\"license\":\"ARR\"");
        fabric("c", "\"license\":\"MIT\"");

        var found = only();

        assertEquals("license", found.key());
        assertEquals(Level.NOTE, found.level());
        assertEquals(List.of("Alpha, b"), found.args());
    }

    @Test
    void anInstanceWithoutALoaderHasNoModRules() {
        game("mods/cut.jar", "half a file");
        loader = null;

        assertEquals(List.of(), run());
    }

    @Test
    void problemsComeFirst() {
        game("options.txt", "key_key.a:key.keyboard.m\nkey_key.b:key.keyboard.m\n");
        game("config/a.json", "{");
        fabric("a", "\"depends\":{\"b\":\"*\"}");

        var levels = new ArrayList<>(run().stream().map(Finding::level).toList());

        assertEquals(List.of(Level.PROBLEM, Level.WARNING, Level.NOTE), levels);
    }

    private Path quilt(String id, String version, String more) {
        return jar(id + ".jar", "quilt.mod.json", "{\"quilt_loader\":{\"id\":\"" + id + "\",\"version\":\"" + version
                + "\"" + (more.isEmpty() ? "" : "," + more) + "}}");
    }

    @Test
    void whatTheLoaderIsToldToDropIsNotAskedFor() {
        fabric("a", "\"depends\":{\"b\":\"*\"}");
        fabric("c", "\"depends\":{\"d\":\"*\"}");
        game("config/fabric_loader_dependencies.json",
                "{\"version\":1,\"overrides\":{\"a\":{\"-depends\":{\"b\":\"\"}}}}");

        assertEquals(List.of("c", "d"), only().args());
    }

    @Test
    void neoForgeOverridesAreLeftToNeoForge() {
        loader = Loader.NEOFORGE;
        minecraft = "1.21.1";
        loaderVersion = "21.1.230";
        majors = List.of(21);
        setup = setup(21, 4096, 512);
        jar("a.jar", "META-INF/neoforge.mods.toml",
                "[[mods]]\nmodId=\"a\"\n[[dependencies.a]]\nmodId=\"b\"\n");
        game("config/fml.toml", "[dependencyOverrides]\na = [\"-b\"]\n");

        assertEquals(List.of(), run());
    }

    @Test
    void quiltVersionsAreReadTheQuiltWay() {
        loader = Loader.QUILT;
        loaderVersion = "0.26.0";
        quilt("lib", "1.4.0", "");
        quilt("qfapi", "7.5.0", "\"provides\":[{\"id\":\"fabric-api\",\"version\":\"0.92.2\"}]");
        quilt("a", "1.0.0", "\"depends\":[{\"id\":\"lib\",\"versions\":\"1.0.0\"},"
                + "{\"id\":\"fabric-api\",\"versions\":\"~0.92\"}]");

        assertEquals(List.of(), run());
    }

    @Test
    void aServerOnlyQuiltModAsksForNothingInAClient() {
        loader = Loader.QUILT;
        loaderVersion = "0.26.0";
        jar("a.jar", "quilt.mod.json", "{\"quilt_loader\":{\"id\":\"a\",\"version\":\"1\",\"depends\":[\"b\"]},"
                + "\"minecraft\":{\"environment\":\"dedicated_server\"}}");

        assertEquals(List.of(), run());
    }

    @Test
    void whatMayComeInAJarThatCannotBeReadIsNotCalledMissing() {
        var whole = Jars.bytes("fabric.mod.json", "{\"id\":\"inner\",\"version\":\"1\"}");
        jar("bundle.jar", "fabric.mod.json", "{\"id\":\"bundle\",\"version\":\"1\",\"jars\":[{\"file\":\"i.jar\"}]}",
                "i.jar", java.util.Arrays.copyOf(whole, whole.length / 2));
        fabric("a", "\"depends\":{\"inner\":\"*\"}");
        assertEquals(List.of(), run());

        jar("bundle.jar", "fabric.mod.json",
                "{\"id\":\"bundle\",\"version\":\"1\",\"jars\":[{\"file\":\"absent.jar\"}]}");
        assertEquals(List.of(), run());
    }

    @Test
    void absurdNestingInAFileDoesNotStopTheCheck() {
        loader = Loader.FORGE;
        loaderVersion = "47.4.10";
        var deep = "a=" + "[".repeat(20_000);
        jar("a.jar", "META-INF/mods.toml", deep);
        game("config/deep.toml", deep);
        forge("b", "1.0", needs("b", "gone", "*"));

        assertEquals(List.of("missing"), keys());
    }

    @Test
    void oldForgeModsThatOnlyShareAnIdAreLeftAlone() {
        loader = Loader.FORGE;
        minecraft = "1.12.2";
        majors = List.of(8);
        setup = setup(8, 4096, 512);
        jar("chisel.jar", "mcmod.info", "[{\"modid\":\"chisel\",\"name\":\"Chisel\"}]");
        jar("bits.jar", "mcmod.info", "[{\"modid\":\"chisel\",\"name\":\"Chisels and Bits\"}]");

        assertEquals(List.of(), run());
    }

    @Test
    void aJavaChosenByHandThatCannotBeReadIsNotGuessed() {
        setup = new PrismSetup.Setup(Optional.empty(), 4096, 512, List.of("-XX:+ZGenerational"), 16384, false, true);
        fabric("a", "\"depends\":{\"java\":\">=21\"}");

        assertEquals(List.of(), run());
    }
}
