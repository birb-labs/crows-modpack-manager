package com.birblabs.crows.modpack;

import com.birblabs.crows.modpack.Checkup.Finding;
import com.birblabs.crows.modpack.Checkup.Level;
import com.birblabs.crows.modpack.Crashes.Evidence;
import com.birblabs.crows.modpack.Crashes.Source;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;

/** Why a run failed, as far as what it left behind says. A mod is only named when the error points at it. */
public final class CrashAnalyzer {
    public record Diagnosis(List<Finding> causes, String excerpt) {}

    private static final int EXCERPT_LINES = 50;
    // A broken log can hold a line of megabytes, which would stall the patterns and the screen.
    private static final int READ = 2000;
    private static final int SHOWN = 500;
    private static final Set<String> PLATFORM =
            Set.of("minecraft", "java", "fabricloader", "quilt_loader", "forge", "neoforge");
    private static final Pattern CLASS_VERSION = Pattern.compile("class file version (\\d{1,4})(?:\\.\\d+)?\\), this "
            + "version of the Java Runtime only recognizes class file versions up to (\\d{1,4})");
    private static final Pattern FORGE_NEEDS = Pattern.compile("Mod ID: '([^'\n]+)', Requested by: '([^'\n]+)', "
            + "Expected range: '([^'\n]*)', Actual version: '([^'\n]*)'");
    private static final Pattern FABRIC_NEEDS = Pattern.compile("Mod '[^'\n]*' \\(([\\w.-]+)\\) \\S+ requires "
            + "([^\n]+?) of (?:(?:mod )?'[^'\n]*' \\(([\\w.-]+)\\)|([\\w.-]+)), "
            + "(?:which is missing|but only the wrong versions? (?:is|are) present: ([^!\n]+))");
    private static final Pattern NEOFORGE_NEEDS =
            Pattern.compile("Mod ([\\w.-]+) requires ([\\w.-]+) ([^\n]*)\n\\s*Currently, \\2 is ([^\n]+)");
    private static final Pattern INCOMPATIBLE =
            Pattern.compile("Mod '?([\\w.-]+)'? is incompatible with '?([\\w.-]+)'?");
    private static final Pattern NOT_CREATED =
            Pattern.compile("Failed to create mod instance\\. ModID: ([\\w.-]+)[^\n]*\n([^\n]+)");
    private static final Pattern ENTRYPOINT = Pattern.compile("due to errors, provided by '([\\w.-]+)'");
    private static final Pattern CAUSE = Pattern.compile("(?m)^Caused by: (.+)$");
    private static final Pattern NUMBER = Pattern.compile("\\d+");
    private static final Pattern MOD_SECTION =
            Pattern.compile("(?s)\n-- (?:MOD (\\S+)|Mod loading issue for: (\\S+)) --\n(.*?)(?=\n-- |\\z)");
    private static final Pattern MOD_FILE = Pattern.compile("Mod [Ff]ile: (.+)");
    private static final Pattern FAILURE_MESSAGE = Pattern.compile("Failure message: (.+)");
    private static final Pattern NATIVE_FRAME = Pattern.compile("(?m)^# C\\s+\\[([^+\\]\n]+)\\+0x");
    private static final Pattern DRIVER = Pattern.compile("(?i)(nvoglv|nvwgf2um|nvd3dum|atio6axx|atiglpxx|atig6pxx"
            + "|amdxc|amdvlk|ig\\w*icd|igd\\w*um|libnvidia|libGL(X\\w*|dispatch)?\\.so|libEGL|libLLVM|libvulkan_"
            + "|libgallium|opengl32|AppleMetal|\\w+_dri\\.so).*");
    private static final Pattern THROWN = Pattern.compile("(?m)^(?:Caused by: )?[\\w.$]+(?:Exception|Error)\\b.*$");
    private static final Pattern MIXIN_WORD = Pattern.compile("(?i)mixin");
    private static final Pattern TROUBLE = Pattern.compile("(?i)fail|error|exception");
    private static final Pattern MIXIN = Pattern.compile("(?<![\\w.-])([\\w.-]+\\.json):[\\w.$]+(?: from mod ([\\w-]+))?");
    private static final Pattern SYSTEM_LIBRARY = Pattern.compile("(?i)(libjvm|jvm|libjava|java|libc|libm|libpthread"
            + "|ld-linux[\\w-]*|libstdc\\+\\+|libgcc_s|ntdll|kernel32|kernelbase|msvcr\\w*|ucrtbase|vcruntime\\w*"
            + "|libnet|net|libzip|zip|lib\\w*lwjgl\\w*|lwjgl\\w*|libglfw|glfw|libopenal|openal|user32|gdi32"
            + "|libX(11|ext|randr|i|cursor|xf86vm)|libxcb[\\w-]*|libwayland[\\w-]*)([.-].*)?");
    private static final Pattern STACK_FRAME =
            Pattern.compile("^\\s+at (?:[^/\\s]*/{1,2})*([\\w$.]+)\\.[\\w$<>-]+\\(");
    private static final Pattern JAVA_FRAME =
            Pattern.compile("^[Jj]\\s+(?:\\d+%?\\s+)?(?:c[12]\\s+)?([\\w$.]+)\\.[\\w$<>-]+\\(");
    private static final Pattern TRANSFORMED = Pattern.compile("TRANSFORMER/([a-z][a-z0-9_.-]*)@");
    private static final Pattern FRAME_MOD = Pattern.compile("\\)\\S* ([a-z][a-z0-9_.-]*)@");
    private static final Pattern HANDLER = Pattern.compile("\\$[a-z]{3}\\d{3}\\$([a-z][a-z0-9_-]*)\\$");
    private static final Pattern JAR = Pattern.compile("\\[([^\\[\\]\n%!]+?\\.jar)");
    private static final Pattern GAME = Pattern.compile("(java|javax|jdk|sun|com\\.sun|net\\.minecraft|com\\.mojang"
            + "|net\\.minecraftforge|net\\.neoforged|cpw\\.mods|net\\.fabricmc|org\\.quiltmc|org\\.spongepowered"
            + "|org\\.lwjgl|org\\.objectweb|org\\.apache|org\\.slf4j|io\\.netty|it\\.unimi|com\\.google|oshi|kotlin"
            + "|scala|org\\.prismlauncher|io\\.github\\.zekerzhayard|com\\.electronwill|com\\.llamalad7\\.mixinextras"
            + "|org\\.joml|org\\.ow2|org\\.yaml|org\\.antlr|org\\.jetbrains|com\\.typesafe|blue\\.endless"
            + "|com\\.moandjiezana|com\\.github\\.benmanes)\\.");
    // How the frames of a Java error mark a method implemented in native code.
    private static final Pattern NATIVE_METHOD = Pattern.compile("\\+0(?![\\dx])|\\(0 bytes\\)");
    private static final int FRAMES = 200;
    private static final int SUSPECTS = 3;
    private static final long PACKED_LIMIT = 64 << 20;

    private final Evidence evidence;
    private final List<Installed> installed;
    private final String text;
    // The part of the text that tells what happened; system details and event histories mislead.
    private final String body;
    private final Set<Finding> causes = new LinkedHashSet<>();
    private Map<String, Path> ids;

    private CrashAnalyzer(Evidence evidence, List<Installed> installed) {
        this.evidence = evidence;
        // Lookups take the first file that fits, so the ones in use come first.
        this.installed = installed.stream().sorted(Comparator.comparing(item -> !item.enabled())).toList();
        this.text = evidence.text().lines()
                .filter(line -> evidence.source() != Source.LOG || !line.contains("[CHAT]"))
                .map(line -> cut(line, READ))
                .collect(Collectors.joining("\n"));
        this.body = switch (evidence.source()) {
            case REPORT -> until(text, "-- System Details --");
            case JVM -> header() + "\n" + javaFrames();
            case LOG -> text;
        };
    }

    public static Diagnosis analyze(Evidence evidence, List<Installed> installed) {
        var analyzer = new CrashAnalyzer(evidence, installed);
        analyzer.memory();
        analyzer.java();
        analyzer.forgeNeeds();
        analyzer.fabricNeeds();
        analyzer.neoForgeNeeds();
        analyzer.incompatible();
        analyzer.notStarted();
        analyzer.modSections();
        analyzer.driver();
        analyzer.mixin();
        analyzer.nativeLibrary();
        if (analyzer.causes.isEmpty()) {
            analyzer.suspects();
        }
        if (analyzer.causes.isEmpty()) {
            analyzer.add("crash_unknown", List.of(), "", analyzer.error());
        }
        return new Diagnosis(List.copyOf(analyzer.causes), analyzer.excerpt());
    }

    private void add(String key, List<Path> files, String missing, String... args) {
        causes.add(new Finding(Level.PROBLEM, key, Stream.of(args).map(arg -> cut(arg, SHOWN)).toList(), files, missing,
                ""));
    }

    private void memory() {
        if (evidence.source() == Source.JVM) {
            if (body.contains("insufficient memory for the Java Runtime") || body.contains("Native memory allocation (")) {
                add("crash_system_memory", List.of(), "");
            }
        } else if (body.contains("java.lang.OutOfMemoryError: unable to create")) {
            add("crash_system_memory", List.of(), "");
        } else if (body.contains("java.lang.OutOfMemoryError")) {
            add("crash_memory", List.of(), "");
        }
    }

    private void java() {
        each(CLASS_VERSION, found -> add("crash_java", List.of(), "",
                Integer.toString(Integer.parseInt(found[1]) - 44), Integer.toString(Integer.parseInt(found[2]) - 44)));
    }

    private void forgeNeeds() {
        each(FORGE_NEEDS, found ->
                needs(found[1], found[2], found[3], found[4].equals("[MISSING]") ? null : found[4]));
    }

    private void fabricNeeds() {
        each(FABRIC_NEEDS, found ->
                needs(found[3] != null ? found[3] : found[4], found[1], found[2], found[5]));
    }

    private void neoForgeNeeds() {
        each(NEOFORGE_NEEDS, found -> needs(found[2], found[1], found[3],
                found[4].strip().equals("not installed") ? null : found[4]));
    }

    private void incompatible() {
        each(INCOMPATIBLE, found -> add("crash_incompatible",
                Stream.of(found[1], found[2]).map(ids()::get).filter(Objects::nonNull).distinct().toList(), "",
                found[1], found[2]));
    }

    // The loader saying which mod failed to start is worth more than any stack.
    private void notStarted() {
        each(NOT_CREATED, found -> loader(found[1], found[2].strip()));
        var entrypoint = ENTRYPOINT.matcher(body);
        if (entrypoint.find()) {
            var told = CAUSE.matcher(body).results()
                    .map(result -> result.group(1))
                    .reduce((first, second) -> second)
                    .orElse(entrypoint.group());
            loader(entrypoint.group(1), told);
        }
    }

    private void loader(String id, String told) {
        add("crash_loader", Optional.ofNullable(ids().get(id)).map(List::of).orElse(List.of()), "", id, told);
    }

    private void needs(String wanted, String requester, String range, String present) {
        if (wanted.equals("java")) {
            var needed = NUMBER.matcher(range);
            if (needed.find() && present != null) {
                add("crash_java", List.of(), "", needed.group(), present.strip());
                return;
            }
        }
        var absent = present == null && !PLATFORM.contains(wanted) && !ids().containsKey(wanted);
        var files = Stream.of(ids().get(requester), ids().get(wanted)).filter(Objects::nonNull).distinct().toList();
        add("crash_missing", files, absent ? wanted : "", wanted, requester);
    }

    private void modSections() {
        var sections = MOD_SECTION.matcher(body);
        while (sections.find()) {
            var section = sections.group(3);
            var message = FAILURE_MESSAGE.matcher(section);
            // What a section says about dependencies is already told as such.
            if (!message.find() || NEOFORGE_NEEDS.matcher(section).find() || INCOMPATIBLE.matcher(section).find()) {
                continue;
            }
            var file = MOD_FILE.matcher(section);
            var files = file.find() ? named(file.group(1).strip()) : List.<Path>of();
            var id = sections.group(1) != null ? sections.group(1) : sections.group(2);
            add("crash_loader", files, "", id, message.group(1).strip());
        }
    }

    private void driver() {
        var frame = NATIVE_FRAME.matcher(body);
        if (evidence.source() == Source.JVM && frame.find() && DRIVER.matcher(frame.group(1)).matches()) {
            add("crash_driver", List.of(), "", frame.group(1));
        }
    }

    // Frames also list the mixins applied to their class, so only the messages are read.
    private void mixin() {
        if (evidence.source() == Source.JVM) {
            return;
        }
        var told = evidence.source() == Source.LOG ? fromFailure() : body;
        var named = told.lines()
                .filter(line -> !line.stripLeading().startsWith("at ") && !line.contains("/WARN]")
                        && MIXIN_WORD.matcher(line).find() && TROUBLE.matcher(line).find())
                .map(MIXIN::matcher)
                .filter(Matcher::find)
                .findFirst();
        if (named.isEmpty()) {
            return;
        }
        var config = named.get().group(1);
        var id = named.get().group(2);
        var file = Optional.ofNullable(id == null ? null : ids().get(id))
                .or(() -> Optional.ofNullable(holders(Set.of(config), Function.identity()).get(config)));
        if (file.isPresent()) {
            add("crash_mixin", List.of(file.get()), "", title(file.get()), config);
        } else if (id != null) {
            add("crash_mixin", List.of(), "", id, config);
        }
    }

    // A library no system provides belongs to the jar bringing it, or to the mod that was calling it.
    private void nativeLibrary() {
        var frame = NATIVE_FRAME.matcher(body);
        if (evidence.source() != Source.JVM || !frame.find()) {
            return;
        }
        var library = frame.group(1);
        if (DRIVER.matcher(library).matches() || SYSTEM_LIBRARY.matcher(library).matches()) {
            return;
        }
        var file = Optional.ofNullable(holders(Set.of(library), name -> name.substring(name.lastIndexOf('/') + 1))
                        .get(library))
                .or(() -> frames().stream().limit(1).filter(Frame::nativeMethod)
                        .flatMap(first -> accused(first, Map.of(), Map.of()).stream()).findFirst());
        file.ifPresent(found -> add("crash_native", List.of(found), "", library, title(found)));
    }

    private void suspects() {
        var frames = frames();
        var unnamed = frames.stream()
                .filter(frame -> !frame.fromGame() && accused(frame, Map.of(), Map.of()).isEmpty())
                .toList();
        var entries = unnamed.stream().filter(frame -> frame.jar().isEmpty()).map(Frame::entry)
                .collect(Collectors.toSet());
        var classes = entries.isEmpty() ? Map.<String, Path>of() : holders(entries, Function.identity());
        // A jar the stack names and no file is called can only be one packed inside a mod.
        var packed = unnamed.stream().map(Frame::jar).filter(jar -> !jar.isEmpty()).collect(Collectors.toSet());
        var hosts = packed.isEmpty() ? Map.<String, Path>of() : holders(packed, CrashAnalyzer::basename);
        frames.stream()
                .flatMap(frame -> accused(frame, classes, hosts).stream())
                .distinct()
                .limit(SUSPECTS)
                .forEach(file -> add("crash_suspect", List.of(file), "", title(file)));
    }

    /** One line of a stack: the class it runs and whatever it says about who wrote it. */
    private record Frame(String entry, boolean fromGame, List<String> handlers, List<String> ids, String jar,
            boolean nativeMethod) {}

    private List<Frame> frames() {
        var jvm = evidence.source() == Source.JVM;
        var stack = switch (evidence.source()) {
            case REPORT -> body;
            case JVM -> javaFrames();
            case LOG -> fromFailure();
        };
        var start = jvm ? JAVA_FRAME : STACK_FRAME;
        var frames = new ArrayList<Frame>();
        for (var line : (Iterable<String>) stack.lines()::iterator) {
            var found = start.matcher(line);
            if (!found.find()) {
                continue;
            }
            var name = found.group(1);
            var jar = JAR.matcher(line);
            frames.add(new Frame(name.split("\\$", 2)[0].replace('.', '/') + ".class", GAME.matcher(name).lookingAt(),
                    groups(HANDLER, line), groups(jvm ? FRAME_MOD : TRANSFORMED, line),
                    !jvm && jar.find() ? jar.group(1) : "", jvm && NATIVE_METHOD.matcher(line).find()));
            if (frames.size() == FRAMES) {
                break;
            }
        }
        return frames;
    }

    private static List<String> groups(Pattern pattern, String line) {
        // What follows the brace is the list of transformations, not the frame.
        return pattern.matcher(until(line, " {")).results().map(result -> result.group(1)).toList();
    }

    private List<Path> accused(Frame frame, Map<String, Path> classes, Map<String, Path> hosts) {
        var found = new ArrayList<Path>();
        frame.handlers().stream().map(ids()::get).filter(Objects::nonNull).forEach(found::add);
        // The game and the loaders call every mod, so their own classes blame nobody.
        if (!frame.fromGame()) {
            var named = frame.ids().stream().map(ids()::get).filter(Objects::nonNull).toList();
            found.addAll(named);
            if (named.isEmpty()) {
                var jar = frame.jar().isEmpty() ? List.<Path>of() : named(frame.jar());
                found.addAll(jar);
                if (jar.isEmpty()) {
                    var holder = frame.jar().isEmpty() ? classes.get(frame.entry()) : hosts.get(frame.jar());
                    Optional.ofNullable(holder).ifPresent(found::add);
                }
            }
        }
        return found;
    }

    private String title(Path file) {
        return installed.stream().filter(item -> item.file().equals(file)).map(Installed::title).findFirst()
                .orElseGet(() -> file.getFileName().toString());
    }

    // The first jar with each entry wanted, looked for in the jars themselves before the ones packed in them.
    private Map<String, Path> holders(Set<String> wanted, Function<String, String> key) {
        var found = new HashMap<String, Path>();
        var jars = installed.stream().filter(item -> !item.directory()).map(Installed::file).toList();
        for (var file : jars) {
            try (var zip = new ZipFile(file.toFile())) {
                zip.stream().map(entry -> key.apply(entry.getName())).filter(wanted::contains)
                        .forEach(name -> found.putIfAbsent(name, file));
            } catch (IOException | IllegalArgumentException e) {
                // A damaged jar holds nothing.
            }
        }
        for (var file : jars) {
            if (found.size() == wanted.size()) {
                break;
            }
            try (var zip = new ZipFile(file.toFile())) {
                for (var packed : zip.stream()
                        .filter(entry -> entry.getName().endsWith(".jar") && entry.getSize() <= PACKED_LIMIT).toList()) {
                    try (var inner = new ZipInputStream(zip.getInputStream(packed))) {
                        for (var entry = inner.getNextEntry(); entry != null; entry = inner.getNextEntry()) {
                            var name = key.apply(entry.getName());
                            if (wanted.contains(name)) {
                                found.putIfAbsent(name, file);
                            }
                        }
                    }
                }
            } catch (IOException | IllegalArgumentException e) {
                // A damaged jar holds nothing.
            }
        }
        return found;
    }

    // The installed file a path written by the loader ends in.
    private List<Path> named(String path) {
        var name = basename(path);
        return installed.stream()
                .filter(item -> !item.directory() && item.filename().equals(name))
                .map(Installed::file)
                .limit(1)
                .toList();
    }

    private static String basename(String path) {
        return path.substring(Math.max(path.lastIndexOf('/'), path.lastIndexOf('\\')) + 1);
    }

    // Every mod id the files declare, their own before the ones of jars packed inside.
    private Map<String, Path> ids() {
        if (ids == null) {
            ids = new LinkedHashMap<>();
            for (var enabled : new boolean[] {true, false}) {
                var read = new LinkedHashMap<Path, JarInfo>();
                for (var item : installed) {
                    if (!item.directory() && item.enabled() == enabled) {
                        try {
                            read.put(item.file(), JarInfo.read(item.file()));
                        } catch (ModrinthException | IllegalArgumentException e) {
                            // A damaged jar names nothing.
                        }
                    }
                }
                read.forEach((file, info) -> declare(info, file));
                read.forEach((file, info) -> info.nested().forEach(nested -> declareAll(nested, file)));
            }
        }
        return ids;
    }

    private void declare(JarInfo info, Path file) {
        info.mods().values().stream().flatMap(List::stream)
                .flatMap(mod -> Stream.concat(Stream.of(mod.id()), mod.provides().keySet().stream()))
                .forEach(id -> ids.putIfAbsent(id, file));
    }

    private void declareAll(JarInfo info, Path file) {
        declare(info, file);
        info.nested().forEach(nested -> declareAll(nested, file));
    }

    private void each(Pattern pattern, Consumer<String[]> found) {
        var matcher = pattern.matcher(body);
        while (matcher.find()) {
            var groups = new String[matcher.groupCount() + 1];
            for (var group = 0; group < groups.length; group++) {
                groups[group] = matcher.group(group);
            }
            found.accept(groups);
        }
    }

    private String error() {
        return switch (evidence.source()) {
            case REPORT -> {
                var from = body.indexOf("Description: ");
                if (from < 0) {
                    yield thrown(body);
                }
                var lines = body.substring(from + "Description: ".length()).lines()
                        .filter(line -> !line.isBlank()).limit(2).toList();
                yield String.join(": ", lines);
            }
            case JVM -> {
                var lines = header().lines().map(line -> line.replaceFirst("^#\\s*", "")).filter(line -> !line.isBlank())
                        .toList();
                var frame = lines.indexOf("Problematic frame:") + 1;
                yield frame > 0 && frame < lines.size() ? lines.get(frame)
                        : lines.stream().skip(1).findFirst().orElse("");
            }
            case LOG -> thrown(fromFailure());
        };
    }

    private static String thrown(String text) {
        var thrown = THROWN.matcher(text);
        return thrown.find() ? thrown.group() : text.lines().findFirst().orElse("");
    }

    private String excerpt() {
        var told = switch (evidence.source()) {
            case REPORT -> {
                var from = body.substring(Math.max(body.indexOf("Description: "), 0));
                var issues = MOD_SECTION.matcher(from);
                // What failed to load is told after the walkthrough, which otherwise only repeats the stack.
                yield issues.find()
                        ? from.lines().findFirst().orElse("") + "\n" + from.substring(issues.start() + 1)
                        : until(from, "A detailed walkthrough");
            }
            case JVM -> body;
            case LOG -> fromFailure();
        };
        return told.lines()
                .filter(line -> !line.equals("#"))
                .limit(EXCERPT_LINES)
                .map(line -> cut(line, SHOWN))
                .collect(Collectors.joining("\n"))
                .strip();
    }

    private String fromFailure() {
        var start = Crashes.failureStart(text);
        return start < 0 ? text : text.substring(start);
    }

    private String header() {
        return until(text, "---------------  S U M M A R Y").strip();
    }

    private String javaFrames() {
        var from = text.indexOf("\nJava frames:");
        return from < 0 ? "" : until(text.substring(from + 1), "\n\n");
    }

    private static String cut(String line, int length) {
        return line.length() <= length ? line : line.substring(0, length);
    }

    private static String until(String text, String mark) {
        var end = text.indexOf(mark);
        return end < 0 ? text : text.substring(0, end);
    }
}
