package com.birblabs.crows.modpack;

import com.birblabs.crows.modpack.Checkup.Finding;
import com.birblabs.crows.modpack.Checkup.Level;
import com.birblabs.crows.modpack.Crashes.Evidence;
import com.birblabs.crows.modpack.Crashes.Source;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Why a run failed, as far as what it left behind says. A mod is only named when the error points at it. */
public final class CrashAnalyzer {
    public record Diagnosis(List<Finding> causes, String excerpt) {}

    private static final int EXCERPT_LINES = 50;
    private static final Set<String> PLATFORM =
            Set.of("minecraft", "java", "fabricloader", "quilt_loader", "forge", "neoforge");
    private static final Pattern CLASS_VERSION = Pattern.compile("class file version (\\d+)(?:\\.\\d+)?\\), this "
            + "version of the Java Runtime only recognizes class file versions up to (\\d+)");
    private static final Pattern FORGE_NEEDS = Pattern.compile("Mod ID: '([^'\n]+)', Requested by: '([^'\n]+)', "
            + "Expected range: '([^'\n]*)', Actual version: '([^'\n]*)'");
    private static final Pattern FABRIC_NEEDS = Pattern.compile("Mod '[^'\n]*' \\(([\\w.-]+)\\) \\S+ requires "
            + "([^\n]+?) of (?:(?:mod )?'[^'\n]*' \\(([\\w.-]+)\\)|([\\w.-]+)), "
            + "(?:which is missing|but only the wrong versions? (?:is|are) present: ([^!\n]+))");
    private static final Pattern NUMBER = Pattern.compile("\\d+");
    private static final Pattern MOD_SECTION = Pattern.compile("(?s)\n-- MOD (\\S+) --\n(.*?)(?=\n-- |\\z)");
    private static final Pattern MOD_FILE = Pattern.compile("Mod File: (.+)");
    private static final Pattern FAILURE_MESSAGE = Pattern.compile("Failure message: (.+)");
    private static final Pattern NATIVE_FRAME = Pattern.compile("(?m)^# C\\s+\\[([^+\\]\n]+)\\+0x");
    private static final Pattern DRIVER = Pattern.compile("(?i)(nvoglv|nvwgf2um|nvd3dum|atio6axx|atiglpxx|atig6pxx"
            + "|amdxc|amdvlk|ig\\w*icd|igd\\w*um|libnvidia|libGLX_nvidia|libvulkan_|libgallium|\\w+_dri\\.so).*");
    private static final Pattern THROWN = Pattern.compile("(?m)^(?:Caused by: )?[\\w.$]+(?:Exception|Error)\\b.*$");

    private final Evidence evidence;
    private final List<Installed> installed;
    // The part of the text that tells what happened; system details and event histories mislead.
    private final String body;
    private final Set<Finding> causes = new LinkedHashSet<>();
    private Map<String, Path> ids;

    private CrashAnalyzer(Evidence evidence, List<Installed> installed) {
        this.evidence = evidence;
        this.installed = installed;
        this.body = switch (evidence.source()) {
            case REPORT -> until(evidence.text(), "-- System Details --");
            case JVM -> header() + "\n" + javaFrames();
            case LOG -> evidence.text();
        };
    }

    public static Diagnosis analyze(Evidence evidence, List<Installed> installed) {
        var analyzer = new CrashAnalyzer(evidence, installed);
        analyzer.memory();
        analyzer.java();
        analyzer.forgeNeeds();
        analyzer.fabricNeeds();
        analyzer.modSections();
        analyzer.driver();
        if (analyzer.causes.isEmpty()) {
            analyzer.add("crash_unknown", List.of(), "", analyzer.error());
        }
        return new Diagnosis(List.copyOf(analyzer.causes), analyzer.excerpt());
    }

    private void add(String key, List<Path> files, String missing, String... args) {
        causes.add(new Finding(Level.PROBLEM, key, List.of(args), files, missing, ""));
    }

    private void memory() {
        if (evidence.source() == Source.JVM) {
            if (body.contains("insufficient memory for the Java Runtime") || body.contains("Native memory allocation (")) {
                add("crash_system_memory", List.of(), "");
            }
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
            var message = FAILURE_MESSAGE.matcher(sections.group(2));
            if (!message.find()) {
                continue;
            }
            var file = MOD_FILE.matcher(sections.group(2));
            var files = file.find() ? named(file.group(1).strip()) : List.<Path>of();
            add("crash_loader", files, "", sections.group(1), message.group(1).strip());
        }
    }

    private void driver() {
        var frame = NATIVE_FRAME.matcher(body);
        if (evidence.source() == Source.JVM && frame.find() && DRIVER.matcher(frame.group(1)).matches()) {
            add("crash_driver", List.of(), "", frame.group(1));
        }
    }

    // The installed file a path written by the loader ends in.
    private List<Path> named(String path) {
        var name = path.substring(Math.max(path.lastIndexOf('/'), path.lastIndexOf('\\')) + 1);
        return installed.stream()
                .filter(item -> !item.directory() && item.filename().equals(name))
                .map(Installed::file)
                .limit(1)
                .toList();
    }

    // Every mod id the files declare, their own before the ones of jars packed inside.
    private Map<String, Path> ids() {
        if (ids == null) {
            ids = new LinkedHashMap<>();
            var read = new LinkedHashMap<Path, JarInfo>();
            for (var item : installed) {
                if (!item.directory()) {
                    try {
                        read.put(item.file(), JarInfo.read(item.file()));
                    } catch (ModrinthException e) {
                        // A damaged jar names nothing.
                    }
                }
            }
            read.forEach((file, info) -> declare(info, file));
            read.forEach((file, info) -> info.nested().forEach(nested -> declareAll(nested, file)));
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
        var text = switch (evidence.source()) {
            case REPORT -> {
                var from = body.indexOf("Description: ");
                yield until(body.substring(Math.max(from, 0)), "A detailed walkthrough");
            }
            case JVM -> body;
            case LOG -> fromFailure();
        };
        return text.lines().limit(EXCERPT_LINES).collect(Collectors.joining("\n")).strip();
    }

    private String fromFailure() {
        var failure = Crashes.FAILURE.matcher(evidence.text());
        return failure.find()
                ? evidence.text().substring(evidence.text().lastIndexOf('\n', failure.start()) + 1)
                : evidence.text();
    }

    private String header() {
        return until(evidence.text(), "---------------  S U M M A R Y").strip();
    }

    private String javaFrames() {
        var from = evidence.text().indexOf("\nJava frames:");
        return from < 0 ? "" : until(evidence.text().substring(from + 1), "\n\n");
    }

    private static String until(String text, String mark) {
        var end = text.indexOf(mark);
        return end < 0 ? text : text.substring(0, end);
    }
}
