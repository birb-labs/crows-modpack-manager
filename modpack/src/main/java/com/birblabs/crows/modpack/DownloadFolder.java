package com.birblabs.crows.modpack;

import com.birblabs.crows.core.Os;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/** Where the browser saves files, and which of them are the ones being waited for. */
public final class DownloadFolder {
    private static final Pattern XDG = Pattern.compile("^\\s*XDG_DOWNLOAD_DIR=\"(.*)\"\\s*$");
    private static final Sums SUMS = new Sums();
    private static final Pattern NUMBERED = Pattern.compile(" \\(\\d+\\)(?=\\.[^.]*$|$)");

    private DownloadFolder() {}

    public static Path locate(Map<String, String> env, Os os, Path home) {
        if (os == Os.WINDOWS) {
            var profile = env.get("USERPROFILE");
            return (profile == null || profile.isBlank() ? home : Path.of(profile)).resolve("Downloads");
        }
        var config = env.get("XDG_CONFIG_HOME");
        var folders = (config == null || config.isBlank() ? home.resolve(".config") : Path.of(config))
                .resolve("user-dirs.dirs");
        return configured(folders, home).orElseGet(() -> home.resolve("Downloads"));
    }

    // A directory set to the home itself is how the desktop says there is none.
    private static Optional<Path> configured(Path folders, Path home) {
        try {
            return Files.readAllLines(folders, StandardCharsets.UTF_8).stream()
                    .map(XDG::matcher)
                    .filter(matcher -> matcher.matches())
                    .map(matcher -> matcher.group(1))
                    .map(value -> value.startsWith("$HOME")
                            ? home.resolve(value.substring("$HOME".length()).replaceFirst("^/+", ""))
                            : Path.of(value))
                    .filter(path -> path.isAbsolute() && !path.normalize().equals(home.normalize()))
                    .findFirst();
        } catch (IOException | UncheckedIOException | InvalidPathException e) {
            return Optional.empty();
        }
    }

    public static List<Path> list(Path folder) {
        try (var files = Files.list(folder)) {
            return files.filter(Files::isRegularFile).sorted().toList();
        } catch (IOException | UncheckedIOException e) {
            return List.of();
        }
    }

    /** Matches by size and sum, whatever the browser called the file. */
    public static Map<FileRef, Path> find(List<Path> files, List<FileRef> wanted) {
        var found = new LinkedHashMap<FileRef, Path>();
        for (var file : files) {
            var name = file.getFileName().toString().toLowerCase(Locale.ROOT);
            if (name.endsWith(".part") || name.endsWith(".crdownload")) {
                continue;
            }
            for (var ref : wanted) {
                if (!found.containsKey(ref) && matches(file, ref)) {
                    found.put(ref, file);
                }
            }
        }
        return found;
    }

    private static boolean matches(Path file, FileRef ref) {
        try {
            if (Files.size(file) != ref.size()) {
                return false;
            }
            return ref.hash().isEmpty()
                    ? named(file, ref.filename())
                    : SUMS.cached(file, ref.hashFormat()).equalsIgnoreCase(ref.hash());
        } catch (IOException e) {
            return false;
        }
    }

    // Browsers number a name they already have, as in "name (1).jar".
    private static boolean named(Path file, String wanted) {
        var name = file.getFileName().toString();
        return name.equalsIgnoreCase(wanted)
                || NUMBERED.matcher(name).replaceFirst("").equalsIgnoreCase(wanted);
    }
}
