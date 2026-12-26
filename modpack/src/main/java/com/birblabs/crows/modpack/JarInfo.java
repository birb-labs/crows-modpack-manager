package com.birblabs.crows.modpack;

import com.electronwill.nightconfig.core.UnmodifiableConfig;
import com.electronwill.nightconfig.toml.TomlParser;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.jar.Manifest;
import java.util.stream.Collectors;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;

/** What a mod file says about itself, for every loader it describes itself to. */
public record JarInfo(Map<JarInfo.Format, List<JarInfo.Mod>> mods, List<JarInfo> nested) {
    public enum Format { FABRIC, QUILT, FORGE, NEOFORGE, MCMOD }

    public enum Kind { REQUIRED, BREAKS, CONFLICTS }

    public record Dep(String id, Kind kind, Ranges.Range range) {}

    public record Mod(String id, String name, String version, List<Dep> depends, List<String> provides,
            String license) {}

    private static final int TEXT_LIMIT = 1 << 20;
    private static final int NESTED_LIMIT = 64 << 20;
    private static final int DEPTH = 3;
    private static final String FABRIC = "fabric.mod.json";
    private static final String QUILT = "quilt.mod.json";
    private static final String FORGE = "META-INF/mods.toml";
    private static final String NEOFORGE = "META-INF/neoforge.mods.toml";
    private static final String MCMOD = "mcmod.info";
    private static final String JARJAR = "META-INF/jarjar/metadata.json";
    private static final String MANIFEST = "META-INF/MANIFEST.MF";

    private interface Entries {
        byte[] get(String name, int limit) throws IOException;
    }

    public static JarInfo read(Path file) {
        try (var zip = new ZipFile(file.toFile())) {
            return read((name, limit) -> {
                var entry = zip.getEntry(name);
                if (entry == null || entry.getSize() > limit) {
                    return null;
                }
                try (var input = zip.getInputStream(entry)) {
                    var bytes = input.readNBytes(limit + 1);
                    return bytes.length > limit ? null : bytes;
                }
            }, 0, new long[] {4L * NESTED_LIMIT});
        } catch (IOException | RuntimeException e) {
            throw new ModrinthException("broken_jar", e);
        }
    }

    private static JarInfo read(Entries entries, int depth, long[] budget) throws IOException {
        var mods = new EnumMap<Format, List<Mod>>(Format.class);
        var inner = new ArrayList<String>();
        var fabric = entries.get(FABRIC, TEXT_LIMIT);
        if (fabric != null) {
            json(fabric, root -> fabric(root.getAsJsonObject(), mods, inner));
        }
        var quilt = entries.get(QUILT, TEXT_LIMIT);
        if (quilt != null) {
            json(quilt, root -> quilt(root.getAsJsonObject(), mods, inner));
        }
        var manifest = entries.get(MANIFEST, TEXT_LIMIT);
        var embedded = attribute(manifest, "Embedded-Dependencies-Mod");
        add(inner, embedded);
        for (var format : List.of(Format.FORGE, Format.NEOFORGE)) {
            var toml = entries.get(format == Format.FORGE ? FORGE : NEOFORGE, TEXT_LIMIT);
            if (toml != null) {
                toml(text(toml), manifest, format, mods);
            }
        }
        var old = entries.get(MCMOD, TEXT_LIMIT);
        if (old != null) {
            json(old, root -> mcmod(root, mods));
        }
        var jarJar = entries.get(JARJAR, TEXT_LIMIT);
        if (jarJar != null) {
            json(jarJar, root -> array(root.getAsJsonObject().get("jars"))
                    .forEach(jar -> add(inner, string(jar, "path"))));
        }
        var nested = new ArrayList<JarInfo>();
        for (var name : inner) {
            var bytes = depth < DEPTH && budget[0] > 0 ? entries.get(name, NESTED_LIMIT) : null;
            if (bytes == null) {
                continue;
            }
            budget[0] -= bytes.length;
            try {
                var found = unpack(bytes);
                if (!found.isEmpty()) {
                    nested.add(read((entry, limit) -> {
                        var data = found.get(entry);
                        return data == null || data.length > limit ? null : data;
                    }, depth + 1, budget));
                }
            } catch (IOException | RuntimeException e) {
                // The loader reports its own nested files; here they only add what they provide.
            }
        }
        return new JarInfo(mods, nested);
    }

    private static Map<String, byte[]> unpack(byte[] jar) throws IOException {
        var found = new HashMap<String, byte[]>();
        var total = 0L;
        try (var zip = new ZipInputStream(new ByteArrayInputStream(jar))) {
            for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                var name = entry.getName();
                var wanted = name.endsWith(".jar") || List.of(FABRIC, QUILT, FORGE, NEOFORGE, MCMOD, JARJAR, MANIFEST)
                        .contains(name);
                if (!wanted) {
                    continue;
                }
                var bytes = zip.readNBytes(name.endsWith(".jar") ? NESTED_LIMIT : TEXT_LIMIT);
                total += bytes.length;
                if (total > 2L * NESTED_LIMIT) {
                    break;
                }
                found.put(name, bytes);
            }
        }
        return found;
    }

    private static String text(byte[] bytes) {
        var text = new String(bytes, StandardCharsets.UTF_8);
        return text.startsWith("\uFEFF") ? text.substring(1) : text;
    }

    private interface Reader {
        void read(JsonElement root);
    }

    private static void json(byte[] bytes, Reader reader) {
        try {
            reader.read(JsonParser.parseString(text(bytes)));
        } catch (RuntimeException e) {
            // Unreadable metadata declares nothing.
        }
    }

    private static void fabric(JsonObject root, Map<Format, List<Mod>> mods, List<String> inner) {
        var id = string(root, "id");
        if (id.isEmpty()) {
            return;
        }
        var depends = new ArrayList<Dep>();
        if (!"server".equals(string(root, "environment"))) {
            dependencies(root.get("depends"), Kind.REQUIRED, depends);
            dependencies(root.get("breaks"), Kind.BREAKS, depends);
            dependencies(root.get("conflicts"), Kind.CONFLICTS, depends);
        }
        var provides = array(root.get("provides")).map(JarInfo::string).filter(name -> !name.isEmpty()).toList();
        array(root.get("jars")).forEach(jar -> add(inner, string(jar, "file")));
        mods.put(Format.FABRIC, List.of(new Mod(id, or(string(root, "name"), id), string(root, "version"), depends,
                provides, license(root.get("license")))));
    }

    private static void dependencies(JsonElement block, Kind kind, List<Dep> depends) {
        if (block == null || !block.isJsonObject()) {
            return;
        }
        block.getAsJsonObject().entrySet().forEach(entry -> depends.add(new Dep(entry.getKey(), kind,
                range(entry.getValue()))));
    }

    private static Ranges.Range range(JsonElement value) {
        if (value == null) {
            return Ranges.fabric(List.of("*"));
        }
        if (value.isJsonPrimitive()) {
            return Ranges.fabric(List.of(value.getAsString()));
        }
        if (value.isJsonArray()) {
            return Ranges.fabric(array(value).map(JarInfo::string).toList());
        }
        return new Ranges.Range(value.toString(), version -> java.util.Optional.empty());
    }

    private static void quilt(JsonObject root, Map<Format, List<Mod>> mods, List<String> inner) {
        var loader = root.getAsJsonObject("quilt_loader");
        var id = string(loader, "id");
        if (id.isEmpty()) {
            return;
        }
        var depends = new ArrayList<Dep>();
        quiltDependencies(loader.get("depends"), Kind.REQUIRED, depends);
        quiltDependencies(loader.get("breaks"), Kind.BREAKS, depends);
        var provides = array(loader.get("provides"))
                .map(entry -> entry.isJsonObject() ? string(entry, "id") : string(entry))
                .map(JarInfo::plainId)
                .filter(name -> !name.isEmpty())
                .toList();
        array(loader.get("jars")).forEach(jar -> add(inner, string(jar)));
        var metadata = root.get("metadata") instanceof JsonObject object ? object : new JsonObject();
        mods.put(Format.QUILT, List.of(new Mod(id, or(string(metadata, "name"), id), string(loader, "version"),
                depends, provides, license(metadata.get("license")))));
    }

    // Alternatives and conditions are left to the loader.
    private static void quiltDependencies(JsonElement block, Kind kind, List<Dep> depends) {
        array(block).forEach(entry -> {
            if (entry.isJsonPrimitive()) {
                depends.add(new Dep(plainId(entry.getAsString()), kind, range(null)));
            } else if (entry instanceof JsonObject object && !object.has("unless")
                    && !(object.get("optional") != null && object.get("optional").getAsBoolean())) {
                var id = plainId(string(object, "id"));
                if (!id.isEmpty()) {
                    depends.add(new Dep(id, kind, range(object.get("versions"))));
                }
            }
        });
    }

    private static String plainId(String id) {
        return id.substring(id.indexOf(':') + 1);
    }

    private static void toml(String text, byte[] manifest, Format format, Map<Format, List<Mod>> mods) {
        try {
            var config = new TomlParser().parse(text);
            var license = config.get(List.of("license")) instanceof String value ? value : "";
            var found = new ArrayList<Mod>();
            for (var mod : tables(config.get(List.of("mods")))) {
                var id = value(mod, "modId");
                if (id.isEmpty()) {
                    continue;
                }
                var version = value(mod, "version");
                if (version.startsWith("${")) {
                    version = attribute(manifest, "Implementation-Version");
                }
                var depends = new ArrayList<Dep>();
                for (var dependency : tables(config.get(List.of("dependencies", id)))) {
                    var kind = kind(dependency);
                    var side = value(dependency, "side").toUpperCase(Locale.ROOT);
                    var other = value(dependency, "modId");
                    if (kind != null && !side.equals("SERVER") && !other.isEmpty()) {
                        depends.add(new Dep(other, kind, Ranges.maven(value(dependency, "versionRange"))));
                    }
                }
                found.add(new Mod(id, or(value(mod, "displayName"), id), version, depends, List.of(), license));
            }
            mods.put(format, found);
        } catch (RuntimeException e) {
            // Unreadable metadata declares nothing.
        }
    }

    private static Kind kind(UnmodifiableConfig dependency) {
        if (dependency.get(List.of("mandatory")) instanceof Boolean mandatory) {
            return mandatory ? Kind.REQUIRED : null;
        }
        return switch (value(dependency, "type").toLowerCase(Locale.ROOT)) {
            case "", "required" -> Kind.REQUIRED;
            case "incompatible" -> Kind.BREAKS;
            case "discouraged" -> Kind.CONFLICTS;
            default -> null;
        };
    }

    private static List<UnmodifiableConfig> tables(Object value) {
        return value instanceof List<?> list
                ? list.stream().filter(UnmodifiableConfig.class::isInstance).map(UnmodifiableConfig.class::cast).toList()
                : List.of();
    }

    private static String value(UnmodifiableConfig config, String key) {
        return config.get(List.of(key)) instanceof String text ? text.strip() : "";
    }

    private static String attribute(byte[] manifest, String name) {
        if (manifest == null) {
            return "";
        }
        try {
            var value = new Manifest(new ByteArrayInputStream(manifest)).getMainAttributes().getValue(name);
            return value == null ? "" : value.strip();
        } catch (IOException e) {
            return "";
        }
    }

    private static void mcmod(JsonElement root, Map<Format, List<Mod>> mods) {
        var list = root.isJsonObject() ? root.getAsJsonObject().get("modList") : root;
        var found = array(list)
                .map(entry -> {
                    var id = string(entry, "modid");
                    return new Mod(id, or(string(entry, "name"), id), string(entry, "version"), List.of(), List.of(),
                            "");
                })
                // Left over from the template many mods are built from.
                .filter(mod -> !mod.id().isEmpty() && !mod.id().equals("examplemod"))
                .toList();
        mods.put(Format.MCMOD, found);
    }

    private static String license(JsonElement value) {
        if (value == null) {
            return "";
        }
        return value.isJsonArray()
                ? array(value).map(JarInfo::string).collect(Collectors.joining(", "))
                : string(value);
    }

    private static java.util.stream.Stream<JsonElement> array(JsonElement value) {
        return value instanceof JsonArray list ? list.asList().stream() : java.util.stream.Stream.of();
    }

    private static String string(JsonElement value) {
        return value != null && value.isJsonPrimitive() ? value.getAsString() : "";
    }

    private static String string(JsonElement object, String key) {
        return object instanceof JsonObject map ? string(map.get(key)) : "";
    }

    private static void add(List<String> names, String name) {
        if (!name.isEmpty()) {
            names.add(name);
        }
    }

    private static String or(String value, String fallback) {
        return value.isEmpty() ? fallback : value;
    }
}
