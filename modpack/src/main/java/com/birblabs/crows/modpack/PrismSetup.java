package com.birblabs.crows.modpack;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** What Prism will start an instance with, as far as its files tell. */
public final class PrismSetup {
    private static final Pattern RELEASE = Pattern.compile("(?m)^JAVA_VERSION=\"(?:1\\.)?(\\d+)");

    /**
     * Memory is in megabytes and zero when unknown. The Java version is absent when Prism picks it itself, or,
     * with unknownJava set, when the chosen one cannot be read.
     */
    public record Setup(Optional<Integer> javaMajor, int maxMemory, int minMemory, List<String> args,
            long totalMemory, boolean ignoresJava, boolean unknownJava) {}

    private PrismSetup() {
    }

    public static Setup read(Instance instance, Path prismRoot, long totalBytes) {
        var global = config(prismRoot.resolve("prismlauncher.cfg"));
        var own = config(instance.root().resolve("instance.cfg"));
        var memory = "true".equals(own.get("OverrideMemory")) ? own : global;
        var arguments = "true".equals(own.get("OverrideJavaArgs")) ? own : global;
        var override = "true".equals(own.get("OverrideJavaLocation"));
        var automatic = !"false".equals(global.get("AutomaticJavaSwitch"));
        var path = override ? own.getOrDefault("JavaPath", "")
                : automatic ? "" : global.getOrDefault("JavaPath", "");
        var major = major(path, prismRoot);
        return new Setup(major, number(memory.get("MaxMemAlloc")), number(memory.get("MinMemAlloc")),
                Stream.of(arguments.getOrDefault("JvmArgs", "").split("\\s+"))
                        .filter(word -> !word.isEmpty())
                        .toList(),
                totalBytes >> 20,
                "true".equals(global.get("IgnoreJavaCompatibility"))
                        || "true".equals(own.get("IgnoreJavaCompatibility")),
                major.isEmpty() && !path.isBlank());
    }

    public static long totalMemory() {
        return ManagementFactory.getOperatingSystemMXBean() instanceof com.sun.management.OperatingSystemMXBean system
                ? system.getTotalMemorySize() : 0;
    }

    /** Java versions this Minecraft runs on, or none when neither Prism's copy nor its site can say. */
    public static List<Integer> majors(String minecraft, Path prismRoot, MetaClient meta) {
        if (!minecraft.matches("[0-9A-Za-z][0-9A-Za-z._-]*")) {
            return List.of();
        }
        try {
            var local = prismRoot.resolve("meta/net.minecraft/" + minecraft + ".json");
            if (Files.isRegularFile(local)) {
                var list = JsonParser.parseString(Files.readString(local)).getAsJsonObject()
                        .getAsJsonArray("compatibleJavaMajors");
                if (list != null) {
                    return list.asList().stream().map(element -> element.getAsInt()).toList();
                }
            }
        } catch (IOException | RuntimeException e) {
            // Asked from the site below.
        }
        try {
            return meta.javaMajors(minecraft);
        } catch (ModrinthException e) {
            return List.of();
        }
    }

    private static Map<String, String> config(Path file) {
        try {
            return PrismIni.read(file);
        } catch (IOException e) {
            return Map.of();
        }
    }

    private static int number(String value) {
        try {
            return value == null ? 0 : Integer.parseInt(value.strip());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static Optional<Integer> major(String java, Path prismRoot) {
        if (java.isBlank()) {
            return Optional.empty();
        }
        try {
            var binary = prismRoot.resolve(java).toRealPath();
            var home = binary.getParent() == null ? null : binary.getParent().getParent();
            if (home == null) {
                return Optional.empty();
            }
            var match = RELEASE.matcher(Files.readString(home.resolve("release")));
            return match.find() ? Optional.of(Integer.parseInt(match.group(1))) : Optional.empty();
        } catch (IOException | InvalidPathException | NumberFormatException e) {
            return Optional.empty();
        }
    }
}
