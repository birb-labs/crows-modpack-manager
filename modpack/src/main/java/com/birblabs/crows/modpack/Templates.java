package com.birblabs.crows.modpack;

import static com.birblabs.crows.modpack.ModRecord.Source.CURSEFORGE;
import static com.birblabs.crows.modpack.ModRecord.Source.MODRINTH;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** Mods for comfort and speed worth starting a version with; none of them adds content. */
public final class Templates {
    public record Template(List<ModCollection.Entry> mods) {}

    private static final Pattern RELEASE = Pattern.compile("\\d{1,4}(\\.\\d{1,4})+");

    private static final ModCollection.Entry JEI = modrinth("u6dRKJwZ", "Just Enough Items");
    private static final ModCollection.Entry APPLESKIN = modrinth("EsAfCjCV", "AppleSkin");
    private static final ModCollection.Entry JOURNEYMAP = modrinth("lfHFW1mp", "JourneyMap");
    private static final ModCollection.Entry CONTROLLING = modrinth("xv94TkTM", "Controlling");
    private static final ModCollection.Entry MOUSE_TWEAKS = modrinth("aC3cM3Vq", "Mouse Tweaks");
    private static final ModCollection.Entry MOUSE_TWEAKS_OLD = curseforge("60089", "Mouse Tweaks");
    private static final ModCollection.Entry WAILA = curseforge("73488", "Waila");
    private static final ModCollection.Entry ENTITY_CULLING = modrinth("NNAgCjsB", "Entity Culling");
    private static final ModCollection.Entry FERRITE_CORE = modrinth("uXXizFIs", "FerriteCore");
    private static final ModCollection.Entry IMMEDIATELY_FAST = modrinth("5ZwdcRci", "ImmediatelyFast");
    private static final ModCollection.Entry MODERNFIX = modrinth("nmDcB62a", "ModernFix");
    private static final ModCollection.Entry DYNAMIC_FPS = modrinth("LQ3K71Q1", "Dynamic FPS");
    private static final ModCollection.Entry JADE = modrinth("nvQzSEkH", "Jade");
    private static final ModCollection.Entry XAERO = modrinth("1bokaNcj", "Xaero's Minimap");
    private static final ModCollection.Entry SODIUM = modrinth("AANobbMI", "Sodium");
    private static final ModCollection.Entry IRIS = modrinth("YL57xq9U", "Iris Shaders");
    private static final ModCollection.Entry LITHIUM = modrinth("gvQqBUqZ", "Lithium");

    private static final Template FORGE_1_5 = template(curseforge("32274", "JourneyMap"), WAILA);
    private static final Template FORGE_1_7 = template(curseforge("222211", "NotEnoughItems"),
            curseforge("222213", "CodeChickenCore"), WAILA, MOUSE_TWEAKS_OLD, JOURNEYMAP, CONTROLLING,
            curseforge("229876", "BetterFps"), curseforge("278494", "FoamFix"));
    private static final Template FORGE_1_12 = template(JEI, MOUSE_TWEAKS_OLD, APPLESKIN, JOURNEYMAP,
            modrinth("kr1RaEqy", "Hwyla"), CONTROLLING, curseforge("223094", "Inventory Tweaks"),
            modrinth("eQQWhoFq", "VanillaFix"), modrinth("jupr7Bf5", "FoamFix"),
            modrinth("DSVgwcji", "AI Improvements"), ENTITY_CULLING);
    private static final Template FORGE_1_20 = template(modrinth("sk9rgfiA", "Embeddium"),
            modrinth("GchcoXML", "Oculus"), FERRITE_CORE, IMMEDIATELY_FAST, ENTITY_CULLING, MODERNFIX, DYNAMIC_FPS,
            JEI, JADE, APPLESKIN, MOUSE_TWEAKS, CONTROLLING, XAERO);
    private static final Template FABRIC = template(modrinth("P7dR8mSH", "Fabric API"), SODIUM, LITHIUM,
            FERRITE_CORE, IMMEDIATELY_FAST, ENTITY_CULLING, MODERNFIX, DYNAMIC_FPS, IRIS,
            modrinth("mOgUt4GM", "Mod Menu"), JEI, JADE, APPLESKIN, MOUSE_TWEAKS, CONTROLLING,
            modrinth("w7ThoJFB", "Zoomify"), XAERO);
    private static final Template NEOFORGE = template(SODIUM, IRIS, LITHIUM, FERRITE_CORE, IMMEDIATELY_FAST,
            ENTITY_CULLING, MODERNFIX, DYNAMIC_FPS, JEI, JADE, APPLESKIN, MOUSE_TWEAKS, CONTROLLING, XAERO);

    private Templates() {
    }

    public static Optional<Template> find(String minecraft, Optional<Loader> loader) {
        if (loader.isEmpty() || !RELEASE.matcher(minecraft).matches()) {
            return Optional.empty();
        }
        return Optional.ofNullable(switch (loader.get()) {
            case FABRIC -> from(minecraft, "1.20.1") ? FABRIC : null;
            case NEOFORGE -> from(minecraft, "1.20.4") ? NEOFORGE : null;
            case FORGE -> switch (minecraft) {
                case "1.5.2" -> FORGE_1_5;
                case "1.7.10" -> FORGE_1_7;
                case "1.12.1", "1.12.2" -> FORGE_1_12;
                case "1.20.1" -> FORGE_1_20;
                default -> null;
            };
            default -> null;
        });
    }

    private static boolean from(String minecraft, String first) {
        return Arrays.compare(numbers(minecraft), numbers(first)) >= 0;
    }

    private static int[] numbers(String version) {
        return Stream.of(version.split("\\.")).mapToInt(Integer::parseInt).toArray();
    }

    private static Template template(ModCollection.Entry... mods) {
        return new Template(List.of(mods));
    }

    private static ModCollection.Entry modrinth(String id, String name) {
        return new ModCollection.Entry(ContentKind.MOD, MODRINTH, id, name);
    }

    private static ModCollection.Entry curseforge(String id, String name) {
        return new ModCollection.Entry(ContentKind.MOD, CURSEFORGE, id, name);
    }
}
