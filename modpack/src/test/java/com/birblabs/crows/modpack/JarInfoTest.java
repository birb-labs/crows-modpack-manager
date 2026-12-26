package com.birblabs.crows.modpack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.birblabs.crows.modpack.JarInfo.Format;
import com.birblabs.crows.modpack.JarInfo.Kind;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class JarInfoTest {
    @TempDir
    Path dir;

    private JarInfo read(Object... entries) {
        return JarInfo.read(Jars.jar(dir.resolve("mod.jar"), entries));
    }

    private static JarInfo.Mod only(JarInfo info, Format format) {
        assertEquals(1, info.mods().get(format).size());
        return info.mods().get(format).getFirst();
    }

    private static JarInfo.Dep dep(JarInfo.Mod mod, String id) {
        return mod.depends().stream().filter(dep -> dep.id().equals(id)).findFirst().orElseThrow();
    }

    @Test
    void fabric() {
        var mod = only(read("fabric.mod.json", """
                {"schemaVersion":1,"id":"sodium","name":"Sodium","version":"0.5.8+mc1.20.1","license":["MIT","ARR"],
                 "provides":["indium"],
                 "depends":{"minecraft":["1.20","1.20.1"],"fabricloader":">=0.15"},
                 "breaks":{"optifabric":"*"},"conflicts":{"iris":"<1.7"}}
                """), Format.FABRIC);
        assertEquals("sodium", mod.id());
        assertEquals("Sodium", mod.name());
        assertEquals("0.5.8+mc1.20.1", mod.version());
        assertEquals("MIT, ARR", mod.license());
        assertEquals(Map.of("indium", "0.5.8+mc1.20.1"), mod.provides());
        assertEquals(Kind.REQUIRED, dep(mod, "minecraft").kind());
        assertEquals(Optional.of(true), dep(mod, "minecraft").range().accepts("1.20.1"));
        assertEquals(Kind.BREAKS, dep(mod, "optifabric").kind());
        assertEquals(Kind.CONFLICTS, dep(mod, "iris").kind());
    }

    @Test
    void aServerOnlyFabricModAsksForNothingInAClient() {
        var mod = only(read("fabric.mod.json",
                "{\"id\":\"a\",\"version\":\"1\",\"environment\":\"server\",\"depends\":{\"b\":\"*\"}}"), Format.FABRIC);
        assertTrue(mod.depends().isEmpty());
    }

    @Test
    void quilt() {
        var mod = only(read("quilt.mod.json", """
                {"quilt_loader":{"id":"q","version":"2.0","provides":[{"id":"old-q"},"older-q"],
                 "depends":["minecraft",{"id":"org.quiltmc:qsl","versions":">=6"},
                            {"id":"modmenu","optional":true},{"id":"x","unless":"y"},[{"id":"a"},{"id":"b"}]],
                 "breaks":[{"id":"bad","versions":"*"}]},
                 "metadata":{"name":"Q","license":"MPL-2.0"}}
                """), Format.QUILT);
        assertEquals(List.of("minecraft", "qsl", "bad"), mod.depends().stream().map(JarInfo.Dep::id).toList());
        assertEquals(Map.of("old-q", "2.0", "older-q", "2.0"), mod.provides());
        assertEquals("Q", mod.name());
        assertEquals("MPL-2.0", mod.license());
    }

    @Test
    void forgeAndItsManifestVersion() {
        var info = read("META-INF/mods.toml", """
                modLoader="javafml"
                license="All Rights Reserved"
                [[mods]]
                modId="create"
                version="${file.jarVersion}"
                displayName="Create"
                [[dependencies.create]]
                modId="forge"
                mandatory=true
                versionRange="[47,)"
                [[dependencies.create]]
                modId="jei"
                mandatory=false
                versionRange="[15,)"
                [[dependencies.create]]
                modId="servermod"
                mandatory=true
                side="SERVER"
                """, "META-INF/MANIFEST.MF", "Manifest-Version: 1.0\r\nImplementation-Version: 0.5.1\r\n");
        var mod = only(info, Format.FORGE);
        assertEquals("0.5.1", mod.version());
        assertEquals("All Rights Reserved", mod.license());
        assertEquals(List.of("forge"), mod.depends().stream().map(JarInfo.Dep::id).toList());
    }

    @Test
    void neoForge() {
        var mod = only(read("META-INF/neoforge.mods.toml", """
                license="MIT"
                [[mods]]
                modId="a"
                version="1.0"
                [[dependencies.a]]
                modId="b"
                versionRange="[2,)"
                [[dependencies.a]]
                modId="c"
                type="incompatible"
                [[dependencies.a]]
                modId="d"
                type="discouraged"
                [[dependencies.a]]
                modId="e"
                type="optional"
                """), Format.NEOFORGE);
        assertEquals(Kind.REQUIRED, dep(mod, "b").kind());
        assertEquals(Kind.BREAKS, dep(mod, "c").kind());
        assertEquals(Kind.CONFLICTS, dep(mod, "d").kind());
        assertEquals(3, mod.depends().size());
    }

    @Test
    void oldForge() {
        assertEquals("jei", only(read("mcmod.info", "[{\"modid\":\"jei\",\"version\":\"4.16\"}]"), Format.MCMOD).id());
        assertEquals("ic2", only(read("mcmod.info",
                "{\"modListVersion\":2,\"modList\":[{\"modid\":\"ic2\"},{\"modid\":\"examplemod\"}]}"),
                Format.MCMOD).id());
    }

    @Test
    void nestedJarsOfFabricAndJarJar() {
        var inner = Jars.bytes("fabric.mod.json", "{\"id\":\"inner\",\"version\":\"3\"}",
                "META-INF/jars/deeper.jar", Jars.bytes("fabric.mod.json", "{\"id\":\"deeper\",\"version\":\"4\"}"));
        var deeperListed = Jars.bytes(
                "fabric.mod.json",
                "{\"id\":\"inner\",\"version\":\"3\",\"jars\":[{\"file\":\"META-INF/jars/deeper.jar\"}]}",
                "META-INF/jars/deeper.jar", Jars.bytes("fabric.mod.json", "{\"id\":\"deeper\",\"version\":\"4\"}"));
        var outer = read("fabric.mod.json",
                "{\"id\":\"outer\",\"version\":\"1\",\"jars\":[{\"file\":\"META-INF/jars/inner.jar\"}]}",
                "META-INF/jars/inner.jar", deeperListed);
        assertEquals("inner", only(outer.nested().getFirst(), Format.FABRIC).id());
        assertEquals("deeper", only(outer.nested().getFirst().nested().getFirst(), Format.FABRIC).id());

        var forge = read("META-INF/jarjar/metadata.json", "{\"jars\":[{\"path\":\"META-INF/jarjar/i.jar\"}]}",
                "META-INF/jarjar/i.jar", inner);
        assertEquals("inner", only(forge.nested().getFirst(), Format.FABRIC).id());
    }

    @Test
    void badMetadataDeclaresNothingAndBadNestedJarsAreSkipped() {
        assertTrue(read("fabric.mod.json", "{not json").mods().getOrDefault(Format.FABRIC, List.of()).isEmpty());
        assertTrue(read("META-INF/mods.toml", "[[mods").mods().getOrDefault(Format.FORGE, List.of()).isEmpty());
        var info = read("fabric.mod.json", "{\"id\":\"a\",\"version\":\"1\",\"jars\":[{\"file\":\"x.jar\"},{}]}",
                "x.jar", "not a zip");
        assertEquals("a", only(info, Format.FABRIC).id());
    }

    @Test
    void aFileThatIsNotAZipIsBroken() throws IOException {
        var empty = Files.createFile(dir.resolve("empty.jar"));
        var page = Files.writeString(dir.resolve("page.jar"), "<html>not found</html>");
        var whole = Jars.bytes("fabric.mod.json", "{\"id\":\"a\",\"version\":\"1\"}");
        var cut = Files.write(dir.resolve("cut.jar"), java.util.Arrays.copyOf(whole, whole.length / 2));
        for (var file : List.of(empty, page, cut)) {
            assertEquals("broken_jar", assertThrows(ModrinthException.class, () -> JarInfo.read(file)).code());
        }
    }

    @Test
    void aNestedJarThatInflatesWithoutEndIsGivenUp() throws IOException {
        var inner = new java.io.ByteArrayOutputStream();
        try (var zip = new java.util.zip.ZipOutputStream(inner)) {
            zip.putNextEntry(new java.util.zip.ZipEntry("filler.bin"));
            var zeros = new byte[1 << 20];
            for (var i = 0; i < 300; i++) {
                zip.write(zeros);
            }
            zip.putNextEntry(new java.util.zip.ZipEntry("fabric.mod.json"));
            zip.write("{\"id\":\"inner\",\"version\":\"1\"}".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }

        var info = read("fabric.mod.json", "{\"id\":\"a\",\"version\":\"1\",\"jars\":[{\"file\":\"i.jar\"}]}",
                "i.jar", inner.toByteArray());

        assertTrue(info.nested().isEmpty());
    }

    @Test
    void librariesNestedAsDeepAsRealOnesAreReadWhole() {
        var jar = Jars.bytes("fabric.mod.json", "{\"id\":\"j5\",\"version\":\"1\"}");
        for (var level = 4; level > 0; level--) {
            jar = Jars.bytes("fabric.mod.json",
                    "{\"id\":\"j" + level + "\",\"version\":\"1\",\"jars\":[{\"file\":\"i.jar\"}]}", "i.jar", jar);
        }

        var info = read("fabric.mod.json", "{\"id\":\"a\",\"version\":\"1\",\"jars\":[{\"file\":\"i.jar\"}]}",
                "i.jar", jar);

        assertTrue(info.complete());
    }
}
