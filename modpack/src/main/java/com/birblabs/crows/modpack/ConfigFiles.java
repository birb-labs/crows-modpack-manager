package com.birblabs.crows.modpack;

import com.electronwill.nightconfig.toml.TomlParser;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The settings of an instance that can be edited as text. */
public final class ConfigFiles {
    private static final long LIMIT = 512 * 1024;
    private static final String MARK = "\uFEFF";
    // Strings and comments are matched first, so a comma inside them stays.
    private static final Pattern TRAILING_COMMA = Pattern.compile(
            "(\"[^\"\\\\\\n]*+(?:\\\\.[^\"\\\\\\n]*+)*+\"|//[^\\n]*+|/\\*.*?\\*/)"
                    + "|,(?=(?:\\s|//[^\\n]*+\\n|/\\*.*?\\*/)*+[}\\]])",
            Pattern.DOTALL);

    /** Lines end with a single break here; crlf and bom remember what the file had. */
    public record Text(String text, boolean crlf, boolean bom) {}

    private ConfigFiles() {
    }

    public static List<String> list(Instance instance) {
        var game = instance.gameDir();
        var found = new ArrayList<String>();
        var config = game.resolve("config");
        try {
            if (Files.isDirectory(config, LinkOption.NOFOLLOW_LINKS)) {
                Files.walkFileTree(config, new SimpleFileVisitor<>() {
                    @Override
                    public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
                        if (attributes.isRegularFile() && attributes.size() <= LIMIT) {
                            found.add(game.relativize(file).toString().replace('\\', '/'));
                        }
                        return FileVisitResult.CONTINUE;
                    }

                    @Override
                    public FileVisitResult visitFileFailed(Path file, IOException failure) {
                        return FileVisitResult.CONTINUE;
                    }

                    @Override
                    public FileVisitResult postVisitDirectory(Path folder, IOException failure) {
                        return FileVisitResult.CONTINUE;
                    }
                });
            }
            found.sort(String.CASE_INSENSITIVE_ORDER);
            var options = game.resolve("options.txt");
            if (Files.isRegularFile(options, LinkOption.NOFOLLOW_LINKS) && Files.size(options) <= LIMIT) {
                found.addFirst("options.txt");
            }
            return found;
        } catch (IOException e) {
            throw new ModrinthException("disk_error", e);
        }
    }

    public static Text read(Instance instance, String path) {
        // Only what is listed, so no path leads out of the instance.
        if (!list(instance).contains(path)) {
            throw new ModrinthException("not_found");
        }
        return readListed(instance, path);
    }

    // For a caller going through list() itself: asking again for each file walks the whole folder every time.
    static Text readListed(Instance instance, String path) {
        try {
            var text = StandardCharsets.UTF_8.newDecoder()
                    .decode(ByteBuffer.wrap(Files.readAllBytes(instance.gameDir().resolve(path))))
                    .toString();
            var bom = text.startsWith(MARK);
            if (bom) {
                text = text.substring(1);
            }
            // A file with both kinds of ending is saved with the one most of its lines have.
            var lines = text.split("\n", -1).length - 1;
            var breaks = text.split("\r\n", -1).length - 1;
            var crlf = breaks > 0 && breaks * 2 >= lines;
            text = text.replace("\r\n", "\n");
            // What a text field would drop on its own would be gone from the file once saved.
            if (text.chars().anyMatch(c -> c == 0x7F || c < ' ' && c != '\n' && c != '\t')) {
                throw new ModrinthException("not_text");
            }
            return new Text(text, crlf, bom);
        } catch (CharacterCodingException e) {
            throw new ModrinthException("not_text", e);
        } catch (IOException e) {
            throw new ModrinthException("disk_error", e);
        }
    }

    public static byte[] encode(Text like, String edited) {
        var text = like.crlf() ? edited.replace("\r\n", "\n").replace("\n", "\r\n") : edited;
        return (like.bom() ? MARK + text : text).getBytes(StandardCharsets.UTF_8);
    }

    /** What is wrong with the syntax, for the formats this program can check. */
    public static Optional<String> problem(String path, String text) {
        var name = path.toLowerCase(Locale.ROOT);
        try {
            if (name.endsWith(".json")) {
                json(text);
            } else if (name.endsWith(".toml")) {
                new TomlParser().parse(text);
            }
            return Optional.empty();
        } catch (JsonParseException e) {
            var cause = e.getCause() == null ? e : e.getCause();
            return Optional.of(firstLine(cause.getMessage()));
        } catch (RuntimeException e) {
            return Optional.of(firstLine(e.getMessage()));
        } catch (StackOverflowError e) {
            // Too deep to judge.
            return Optional.empty();
        }
    }

    // Many mods read these with a parser that lets a list end in a comma.
    private static void json(String text) {
        try {
            JsonParser.parseString(text);
        } catch (JsonParseException refused) {
            var without = TRAILING_COMMA.matcher(text).replaceAll(match ->
                    match.group(1) == null ? "" : Matcher.quoteReplacement(match.group(1)));
            try {
                JsonParser.parseString(without);
            } catch (JsonParseException e) {
                throw refused;
            }
        }
    }

    private static String firstLine(String message) {
        return message == null ? "" : message.lines().findFirst().orElse("");
    }
}
