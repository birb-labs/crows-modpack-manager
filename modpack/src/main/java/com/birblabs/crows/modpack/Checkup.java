package com.birblabs.crows.modpack;

import com.birblabs.crows.modpack.JarInfo.Format;
import com.birblabs.crows.modpack.JarInfo.Kind;
import com.electronwill.nightconfig.core.UnmodifiableConfig;
import com.electronwill.nightconfig.toml.TomlParser;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** What would keep an instance from starting or running well, judged without starting it. */
public final class Checkup {
    public enum Level { PROBLEM, WARNING, NOTE }

    /** Missing is a mod id worth searching for and setting a file to open; both are empty when not wanted. */
    public record Finding(Level level, String key, List<String> args, List<Path> files, String missing,
            String setting) {}

    private static final Set<String> BUILT_IN = Set.of("mixinextras", "javafml", "lowcodefml", "fml", "mcp");
    private static final int KEY_NOTES = 30;

    private record Jar(Installed item, List<JarInfo.Mod> mods, JarInfo info) {}

    private record Provided(String version, Path file) {}

    private final Instance instance;
    private final PrismSetup.Setup setup;
    private final List<Integer> majors;
    private final List<Finding> findings = new ArrayList<>();

    private Checkup(Instance instance, PrismSetup.Setup setup, List<Integer> majors) {
        this.instance = instance;
        this.setup = setup;
        this.majors = majors;
    }

    public static List<Finding> run(Instance instance, List<Installed> installed, PrismSetup.Setup setup,
            List<Integer> majors, Sums sums) {
        var check = new Checkup(instance, setup, majors);
        var enabled = installed.stream().filter(item -> item.enabled() && !item.directory()).toList();
        check.java();
        check.memory(instance.loader().isPresent() ? enabled.size() : 0);
        if (instance.loader().isPresent()) {
            check.changed(enabled, sums);
            check.mods(installed);
        }
        check.settings();
        check.keys();
        check.findings.sort(Comparator.comparing(Finding::level));
        return List.copyOf(check.findings);
    }

    private void add(Level level, String key, List<Path> files, Object... args) {
        offer(level, key, files, "", "", args);
    }

    private void offer(Level level, String key, List<Path> files, String missing, String setting, Object... args) {
        findings.add(new Finding(level, key, Stream.of(args).map(String::valueOf).toList(), files, missing, setting));
    }

    private Optional<Integer> java() {
        var version = setup.javaMajor();
        if (version.isPresent() && !majors.isEmpty() && !majors.contains(version.get())) {
            add(setup.ignoresJava() ? Level.WARNING : Level.PROBLEM, "java", List.of(), version.get(),
                    instance.minecraft(), majors.stream().map(String::valueOf).collect(Collectors.joining(", ")));
        }
        var used = version.or(() -> automaticMajors().stream().findFirst());
        if (used.isPresent() && !setup.args().contains("-XX:+IgnoreUnrecognizedVMOptions")) {
            setup.args().stream()
                    .filter(argument -> refused(argument, used.get()))
                    .forEach(argument -> add(Level.PROBLEM, "java_argument", List.of(), argument, used.get()));
        }
        return version;
    }

    // What Prism may pick by itself; nothing is assumed about a chosen Java that cannot be read.
    private List<Integer> automaticMajors() {
        return setup.unknownJava() ? List.of() : majors;
    }

    // Tried against real runtimes: these make the JVM stop before the game starts.
    private static boolean refused(String argument, int java) {
        if (argument.equals("-d32")) {
            return true;
        }
        if (argument.equals("-Xincgc") || argument.matches("-XX:[+-]?(CMS.*|UseConcMarkSweepGC|UseParNewGC"
                + "|AggressiveOpts|(Max)?PermSize=.*)")) {
            return java >= 17;
        }
        if (argument.matches("-XX:[+-]ZGenerational")) {
            return java < 21 || java >= 27;
        }
        if (argument.equals("-XX:+UseCompactObjectHeaders")) {
            return java < 24;
        }
        return java == 8 && (argument.equals("-XX:+UseZGC") || argument.startsWith("--add-opens")
                || argument.startsWith("--add-exports") || argument.startsWith("--add-modules"));
    }

    private void memory(int mods) {
        var max = setup.maxMemory();
        if (max > 0) {
            if (setup.totalMemory() > 0 && max > setup.totalMemory() * 3 / 4) {
                add(Level.WARNING, "memory_high", List.of(), max, setup.totalMemory());
            }
            if (max < 2048 && mods >= 50) {
                add(Level.WARNING, "memory_low", List.of(), max, mods);
            }
            if (setup.minMemory() > max) {
                add(Level.WARNING, "memory_min", List.of(), setup.minMemory(), max);
            }
        }
        setup.args().stream().filter(argument -> argument.startsWith("-Xmx")).findFirst()
                .ifPresent(argument -> add(Level.WARNING, "xmx", List.of(), argument, max));
    }

    private void changed(List<Installed> enabled, Sums sums) {
        for (var item : enabled) {
            var record = item.record().orElse(null);
            if (record == null || record.hash().isEmpty()
                    || !List.of("sha1", "sha512", "md5").contains(record.hashFormat())) {
                continue;
            }
            try {
                if (!sums.cached(item.file(), record.hashFormat()).equalsIgnoreCase(record.hash())) {
                    add(Level.WARNING, "modified", List.of(item.file()), item.title());
                }
            } catch (IOException e) {
                // Removed while being read; the next check sees it.
            }
        }
    }

    private Set<Format> readable(Loader loader) {
        return switch (loader) {
            case FABRIC -> EnumSet.of(Format.FABRIC);
            case QUILT -> EnumSet.of(Format.QUILT, Format.FABRIC);
            case FORGE -> older("1.13") ? EnumSet.of(Format.MCMOD) : EnumSet.of(Format.FORGE);
            case NEOFORGE -> older("1.20.5") ? EnumSet.of(Format.NEOFORGE, Format.FORGE)
                    : EnumSet.of(Format.NEOFORGE);
        };
    }

    private boolean older(String version) {
        return Ranges.fabric(List.of("<" + version)).accepts(instance.minecraft()).orElse(false);
    }

    private void mods(List<Installed> installed) {
        var loader = instance.loader().orElseThrow();
        var formats = readable(loader);
        var read = new ArrayList<Map.Entry<Installed, JarInfo>>();
        for (var item : installed) {
            if (item.directory()) {
                continue;
            }
            try {
                read.add(Map.entry(item, JarInfo.read(item.file())));
            } catch (ModrinthException e) {
                if (item.enabled()) {
                    add(Level.PROBLEM, "broken", List.of(item.file()), item.title());
                }
            }
        }
        // Sinytra Connector loads Fabric mods on Forge and NeoForge, translating what they ask for.
        var connector = (loader == Loader.FORGE || loader == Loader.NEOFORGE) && read.stream()
                .anyMatch(entry -> entry.getKey().enabled()
                        && declares(entry.getValue(), Set.of("connector", "connectormod")));
        var translated = new HashSet<Path>();
        var jars = new ArrayList<Jar>();
        for (var entry : read) {
            var item = entry.getKey();
            var info = entry.getValue();
            var mods = mods(info, formats);
            if (mods.isEmpty() && connector) {
                mods = info.mods().getOrDefault(Format.FABRIC, List.of());
                if (!mods.isEmpty()) {
                    translated.add(item.file());
                }
            }
            var foreign = info.mods().entrySet().stream()
                    .anyMatch(format -> format.getKey() != Format.MCMOD && !format.getValue().isEmpty());
            if (!mods.isEmpty() || !info.nested().isEmpty()
                    || info.mods().keySet().stream().anyMatch(formats::contains)) {
                jars.add(new Jar(item, mods, info));
            } else if (foreign && item.enabled()) {
                add(Level.WARNING, "loader", List.of(item.file()), item.title(), title(loader));
            }
        }
        var present = new LinkedHashMap<String, List<Provided>>();
        var disabled = new LinkedHashMap<String, Path>();
        for (var jar : jars) {
            if (jar.item().enabled()) {
                provide(present, jar.mods(), jar.item().file());
                jar.info().nested().forEach(inner -> nested(present, inner, formats, jar.item().file()));
            } else {
                var provided = new LinkedHashMap<String, List<Provided>>();
                provide(provided, jar.mods(), jar.item().file());
                jar.info().nested().forEach(inner -> nested(provided, inner, formats, jar.item().file()));
                provided.keySet().forEach(id -> disabled.putIfAbsent(id, jar.item().file()));
            }
        }
        duplicates(jars.stream().filter(jar -> jar.item().enabled()).toList(), loader);
        var reported = new HashSet<Set<Object>>();
        var overridden = overridden();
        // What could not be read may hold what seems to be missing.
        var unread = read.stream().anyMatch(entry -> entry.getKey().enabled() && !entry.getValue().complete());
        for (var jar : jars) {
            if (!jar.item().enabled() || translated.contains(jar.item().file())) {
                continue;
            }
            for (var mod : jar.mods()) {
                if (overridden.contains(mod.id())) {
                    continue;
                }
                for (var dependency : mod.depends()) {
                    if (!dependency.id().equals(mod.id())) {
                        depend(jar, mod, dependency, present, disabled, reported, unread);
                    }
                }
            }
        }
        license(jars);
    }

    // Mods whose dependencies the pack rewrites through the loader, which then knows better than the jar.
    private Set<String> overridden() {
        var found = new HashSet<String>();
        var config = instance.gameDir().resolve("config");
        try {
            var fabric = config.resolve("fabric_loader_dependencies.json");
            if (small(fabric)) {
                found.addAll(JsonParser.parseString(Files.readString(fabric)).getAsJsonObject()
                        .getAsJsonObject("overrides").keySet());
            }
        } catch (IOException | RuntimeException e) {
            // The loader reports a file it cannot read, and the settings rule its syntax.
        }
        try {
            var forge = config.resolve("fml.toml");
            if (small(forge) && new TomlParser().parse(Files.readString(forge))
                    .get(List.of("dependencyOverrides")) instanceof UnmodifiableConfig overrides) {
                found.addAll(overrides.valueMap().keySet());
            }
        } catch (IOException | RuntimeException e) {
            // As above.
        }
        return found;
    }

    private static boolean small(Path file) throws IOException {
        return Files.isRegularFile(file) && Files.size(file) <= 1 << 20;
    }

    private static boolean declares(JarInfo info, Set<String> ids) {
        return info.mods().values().stream().flatMap(List::stream).anyMatch(mod -> ids.contains(mod.id()))
                || info.nested().stream().anyMatch(inner -> declares(inner, ids));
    }

    private static List<JarInfo.Mod> mods(JarInfo info, Set<Format> formats) {
        // Quilt prefers its own file and NeoForge its own; the other one describes the same mod.
        return formats.stream()
                .sorted(Comparator.comparing((Format format) -> format == Format.QUILT ? 0
                        : format == Format.NEOFORGE ? 1 : 2))
                .map(format -> info.mods().getOrDefault(format, List.of()))
                .filter(list -> !list.isEmpty())
                .findFirst()
                .orElse(List.of());
    }

    private static void provide(Map<String, List<Provided>> present, List<JarInfo.Mod> mods, Path file) {
        for (var mod : mods) {
            Stream.concat(Stream.of(Map.entry(mod.id(), mod.version())), mod.provides().entrySet().stream())
                    .forEach(provided -> present.computeIfAbsent(provided.getKey(), key -> new ArrayList<>())
                            .add(new Provided(provided.getValue(), file)));
        }
    }

    private static void nested(Map<String, List<Provided>> present, JarInfo info, Set<Format> formats, Path file) {
        provide(present, mods(info, formats), file);
        info.nested().forEach(inner -> nested(present, inner, formats, file));
    }

    private void duplicates(List<Jar> jars, Loader loader) {
        // Only Forge before 1.13 stops here; the other loaders pick one of the copies, usually the newest.
        var fatal = loader == Loader.FORGE && older("1.13");
        // Its id there often comes from a file copied from another mod, so the name has to agree as well.
        var byId = new LinkedHashMap<List<String>, Set<Path>>();
        jars.forEach(jar -> jar.mods().forEach(mod -> byId
                .computeIfAbsent(List.of(mod.id(), fatal ? mod.name() : ""), key -> new java.util.TreeSet<>())
                .add(jar.item().file())));
        byId.entrySet().stream()
                .filter(entry -> entry.getValue().size() > 1)
                .collect(Collectors.toMap(Map.Entry::getValue, entry -> entry.getKey().getFirst(),
                        (first, other) -> first, LinkedHashMap::new))
                .forEach((files, id) -> add(fatal ? Level.PROBLEM : Level.WARNING,
                        fatal ? "duplicate" : "duplicate_unused", List.copyOf(files), id));
    }

    // Forge and NeoForge also accept a range written for the version before, in these two releases.
    private List<String> platformVersions(String id) {
        var version = platformVersion(id);
        if (version.isEmpty()) {
            return List.of();
        }
        var loader = instance.loader().orElseThrow();
        var forge = loader == Loader.FORGE || loader == Loader.NEOFORGE;
        var older = !forge ? "" : switch (instance.minecraft() + " " + id) {
            case "1.20.1 forge" -> "47.1.79";
            case "1.21.1 minecraft" -> "1.21";
            case "1.21.1 neoforge" -> "21.0.166";
            default -> "";
        };
        return older.isEmpty() ? List.of(version) : List.of(version, older);
    }

    // Empty when this instance cannot be judged on it.
    private String platformVersion(String id) {
        var loader = instance.loader().orElseThrow();
        return switch (id) {
            case "minecraft" -> instance.minecraft().matches("\\d+(\\.\\d+)+") ? instance.minecraft() : "";
            case "fabricloader" -> loader == Loader.FABRIC ? instance.loaderVersion() : "";
            case "quilt_loader" -> loader == Loader.QUILT ? instance.loaderVersion() : "";
            case "forge" -> loader == Loader.FORGE || loader == Loader.NEOFORGE && older("1.20.2")
                    ? instance.loaderVersion() : "";
            case "neoforge" -> loader == Loader.NEOFORGE && !older("1.20.2") ? instance.loaderVersion() : "";
            default -> "";
        };
    }

    private boolean platform(String id) {
        var loader = instance.loader().orElseThrow();
        return switch (id) {
            case "minecraft" -> true;
            case "fabricloader" -> loader == Loader.FABRIC || loader == Loader.QUILT;
            case "quilt_loader" -> loader == Loader.QUILT;
            case "forge" -> loader == Loader.FORGE || loader == Loader.NEOFORGE && older("1.20.2");
            case "neoforge" -> loader == Loader.NEOFORGE;
            default -> false;
        };
    }

    private void depend(Jar jar, JarInfo.Mod mod, JarInfo.Dep dependency, Map<String, List<Provided>> present,
            Map<String, Path> disabled, Set<Set<Object>> reported, boolean unread) {
        var id = dependency.id();
        var range = dependency.range();
        var file = jar.item().file();
        if (BUILT_IN.contains(id)) {
            return;
        }
        if (id.equals("java")) {
            var candidates = setup.javaMajor().map(List::of).orElseGet(this::automaticMajors);
            if (dependency.kind() == Kind.REQUIRED && !candidates.isEmpty() && candidates.stream()
                    .allMatch(java -> range.accepts(String.valueOf(java)).equals(Optional.of(false)))) {
                add(Level.PROBLEM, "mod_java", List.of(file), mod.name(), range.text(),
                        candidates.stream().map(String::valueOf).collect(Collectors.joining(", ")));
            }
            return;
        }
        if (platform(id)) {
            var versions = platformVersions(id);
            if (!versions.isEmpty() && dependency.kind() == Kind.REQUIRED && versions.stream()
                    .allMatch(version -> range.accepts(version).equals(Optional.of(false)))) {
                add(Level.PROBLEM, id.equals("minecraft") ? "minecraft" : "loader_version", List.of(file), mod.name(),
                        range.text(), versions.getFirst());
            }
            return;
        }
        var found = present.getOrDefault(id, List.of());
        if (dependency.kind() != Kind.REQUIRED) {
            // With several copies the loader picks one, so all of them have to be in the range.
            found.stream()
                    .filter(other -> !other.file().equals(file))
                    .findFirst()
                    .filter(other -> found.stream()
                            .allMatch(any -> range.accepts(any.version()).equals(Optional.of(true))))
                    .filter(other -> reported.add(Set.of(dependency.kind(), file, other.file())))
                    .ifPresent(other -> add(dependency.kind() == Kind.BREAKS ? Level.PROBLEM : Level.WARNING,
                            dependency.kind() == Kind.BREAKS ? "breaks" : "conflicts", List.of(file, other.file()),
                            mod.name(), id, range.text()));
        } else if (unread) {
            return;
        } else if (found.isEmpty()) {
            var off = disabled.get(id);
            if (off != null) {
                add(Level.PROBLEM, "disabled", List.of(file, off), mod.name(), id);
            } else {
                offer(Level.PROBLEM, "missing", List.of(file), id, "", mod.name(), id);
            }
        } else if (found.stream().allMatch(other -> range.accepts(other.version()).equals(Optional.of(false)))) {
            add(Level.PROBLEM, "dependency_version", List.of(file, found.getFirst().file()), mod.name(), id,
                    range.text(), found.stream().map(Provided::version).distinct().collect(Collectors.joining(", ")));
        }
    }

    private void license(List<Jar> jars) {
        var reserved = jars.stream()
                .filter(jar -> jar.item().enabled())
                .filter(jar -> jar.mods().stream().anyMatch(mod -> mod.license().toLowerCase(Locale.ROOT)
                        .replaceAll("[^a-z]+", " ").matches(".*\\b(all rights reserved|arr)\\b.*")))
                .toList();
        if (!reserved.isEmpty()) {
            add(Level.NOTE, "license", reserved.stream().map(jar -> jar.item().file()).toList(), reserved.stream()
                    .map(jar -> jar.mods().getFirst().name())
                    .distinct()
                    .collect(Collectors.joining(", ")));
        }
    }

    private void settings() {
        for (var path : ConfigFiles.list(instance)) {
            if (path.equals("options.txt")) {
                continue;
            }
            try {
                ConfigFiles.problem(path, ConfigFiles.readListed(instance, path).text()).ifPresent(problem ->
                        offer(Level.WARNING, "config", List.of(instance.gameDir().resolve(path)), "", path, path,
                                problem));
            } catch (ModrinthException e) {
                // Not text, so not a settings file anyone edits.
            }
        }
    }

    private void keys() {
        var bound = new LinkedHashMap<String, List<String>>();
        try {
            var file = instance.gameDir().resolve("options.txt");
            if (!Files.isRegularFile(file)) {
                return;
            }
            for (var line : new String(Files.readAllBytes(file), StandardCharsets.UTF_8).split("\\R")) {
                var colon = line.indexOf(':');
                if (colon < 0 || !line.startsWith("key_") || line.startsWith("key_key.debug.")) {
                    continue;
                }
                var key = line.substring(colon + 1);
                if (!key.equals("key.keyboard.unknown") && !key.equals("0") && !key.isEmpty()) {
                    bound.computeIfAbsent(key, ignored -> new ArrayList<>()).add(line.substring(4, colon));
                }
            }
        } catch (IOException e) {
            return;
        }
        bound.entrySet().stream()
                .filter(entry -> entry.getValue().size() > 1)
                .limit(KEY_NOTES)
                .forEach(entry -> offer(Level.NOTE, "keys", List.of(), "", "options.txt", keyName(entry.getKey()),
                        String.join(", ", entry.getValue())));
    }

    private static String keyName(String key) {
        return key.replaceFirst("^key\\.(keyboard|mouse)\\.", "").replace(':', '+').toUpperCase(Locale.ROOT);
    }

    private static String title(Loader loader) {
        return switch (loader) {
            case FABRIC -> "Fabric";
            case QUILT -> "Quilt";
            case FORGE -> "Forge";
            case NEOFORGE -> "NeoForge";
        };
    }
}
