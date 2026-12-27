package com.birblabs.crows.modpack;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.birblabs.crows.core.Os;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class InstancesTest {
    static final String FORGE_PACK = """
            {"components": [
              {"cachedName": "LWJGL 3", "dependencyOnly": true, "uid": "org.lwjgl3", "version": "3.3.1"},
              {"cachedName": "Minecraft", "important": true, "uid": "net.minecraft", "version": "1.20.1"},
              {"cachedName": "Forge", "uid": "net.minecraftforge", "version": "47.4.10"}
            ], "formatVersion": 1}""";

    @TempDir
    Path dir;

    private Path instance(String folder, String name, String pack) throws IOException {
        var root = Files.createDirectories(dir.resolve("instances").resolve(folder));
        Files.writeString(root.resolve("instance.cfg"), "[General]\nInstanceType=OneSix\nname=" + name + "\niconKey=crow\n");
        Files.writeString(root.resolve("mmc-pack.json"), pack);
        return root;
    }

    private Instances instances() {
        return new Instances(dir.resolve("instances"), dir.resolve("instances/manager"));
    }

    @Test
    void listsInstancesWithVersionAndLoader() throws IOException {
        var root = instance("b", "Zeta", FORGE_PACK);
        instance("a", "Alpha", "{\"components\":[{\"uid\":\"net.minecraft\",\"version\":\"1.21.1\"}]}");

        var list = instances().list();

        assertEquals(List.of("Alpha", "Zeta"), list.stream().map(Instance::name).toList());
        assertEquals(new Instance(root, "Zeta", "crow", "1.20.1", Optional.of(Loader.FORGE), "47.4.10"), list.get(1));
        assertEquals(Optional.empty(), list.get(0).loader());
    }

    @Test
    void leavesOutItsOwnInstanceAndFoldersWithoutConfig() throws IOException {
        instance("manager", "Crow", FORGE_PACK);
        Files.createDirectories(dir.resolve("instances/_LAUNCHER_TEMP"));
        Files.writeString(dir.resolve("instances/instgroups.json"), "{}");

        assertEquals(List.of(), instances().list());
        assertEquals(List.of(), new Instances(dir.resolve("missing"), dir).list());
    }

    @Test
    void leavesOutAFolderThatWasNeverFinished() throws IOException {
        instance(".new-0f0e", "Half", FORGE_PACK);

        assertEquals(List.of(), instances().list());
    }

    @Test
    void aBrokenInstanceDoesNotHideTheOthers() throws IOException {
        instance("broken", "Broken", "{not json");
        instance("odd", "Odd", "{\"components\":7}");
        instance("good", "Good", FORGE_PACK);

        var list = instances().list();

        assertEquals(List.of("Broken", "Good", "Odd"), list.stream().map(Instance::name).toList());
        assertEquals("", list.get(0).minecraft());
        assertEquals("", list.get(2).minecraft());
        assertEquals("1.20.1", list.get(1).minecraft());
    }

    @Test
    void usesDotMinecraftOnlyWhenAlone() throws IOException {
        var root = instance("a", "A", FORGE_PACK);
        var game = instances().list().getFirst();
        assertEquals(root.resolve("minecraft"), game.gameDir());

        Files.createDirectories(root.resolve(".minecraft"));
        assertEquals(root.resolve(".minecraft"), game.gameDir());
        assertEquals(root.resolve(".minecraft/shaderpacks"), game.folder(ContentKind.SHADER));

        Files.createDirectories(root.resolve("minecraft"));
        assertEquals(root.resolve("minecraft"), game.gameDir());
    }

    @Test
    void findsTheIconNextToTheInstances() throws IOException {
        instance("a", "A", FORGE_PACK);
        var icon = Files.writeString(Files.createDirectories(dir.resolve("icons")).resolve("crow.webp"), "x");

        var instances = instances();

        assertEquals(Optional.of(icon), instances.icon(instances.list().getFirst()));
    }

    @Test
    void findsADrawnIcon() throws IOException {
        instance("a", "A", FORGE_PACK);
        var icon = Files.writeString(Files.createDirectories(dir.resolve("icons")).resolve("crow.svg"), "<svg/>");

        var instances = instances();

        assertEquals(Optional.of(icon), instances.icon(instances.list().getFirst()));
    }

    @Test
    void locatesFromInstDirAndFallsBack() throws IOException {
        var own = dir.resolve("custom/manager");
        assertEquals(dir.resolve("custom"), Instances.locate(Map.of("INST_DIR", own.toString()), Os.LINUX, dir));
        assertEquals(dir.resolve(".local/share/PrismLauncher/instances"), Instances.locate(Map.of(), Os.LINUX, dir));
        assertEquals(dir.resolve("data/PrismLauncher/instances"),
                Instances.locate(Map.of("XDG_DATA_HOME", dir.resolve("data").toString()), Os.LINUX, dir));
        assertEquals(dir.resolve("AppData/Roaming/PrismLauncher/instances"),
                Instances.locate(Map.of(), Os.WINDOWS, dir));

        var flatpak = Files.createDirectories(
                dir.resolve(".var/app/org.prismlauncher.PrismLauncher/data/PrismLauncher/instances"));
        assertEquals(flatpak, Instances.locate(Map.of(), Os.LINUX, dir));
    }
}
