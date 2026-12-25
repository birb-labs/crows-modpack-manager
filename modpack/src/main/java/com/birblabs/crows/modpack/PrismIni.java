package com.birblabs.crows.modpack;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

// The dialect Qt writes: values with ; , = or edge spaces are quoted and a leading @ is doubled.
public final class PrismIni {
    private PrismIni() {
    }

    public static Map<String, String> read(Path file) throws IOException {
        var values = new LinkedHashMap<String, String>();
        var general = true;
        try {
            for (var line : Files.readString(file, StandardCharsets.UTF_8).split("\\R")) {
                if (line.startsWith("[")) {
                    general = line.strip().equals("[General]");
                } else if (general && line.indexOf('=') > 0) {
                    var split = line.indexOf('=');
                    values.put(line.substring(0, split), decode(line.substring(split + 1)));
                }
            }
        } catch (NoSuchFileException e) {
            return Map.of();
        }
        return values;
    }

    public static String write(Map<String, String> values) {
        var text = new StringBuilder("[General]\n");
        values.forEach((key, value) -> text.append(key).append('=').append(encode(value)).append('\n'));
        return text.toString();
    }

    private static String encode(String value) {
        var escaped = value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n");
        if (escaped.startsWith("@")) {
            escaped = "@" + escaped;
        }
        var quoted = value.matches("(?s).*[;,=].*") || !value.equals(value.strip());
        return quoted ? "\"" + escaped + "\"" : escaped;
    }

    private static String decode(String raw) {
        var value = raw.length() > 1 && raw.startsWith("\"") && raw.endsWith("\"")
                ? raw.substring(1, raw.length() - 1)
                : raw;
        var out = new StringBuilder();
        for (var i = 0; i < value.length(); i++) {
            var current = value.charAt(i);
            if (current != '\\' || i + 1 == value.length()) {
                out.append(current);
                continue;
            }
            var next = value.charAt(++i);
            switch (next) {
                case 'n' -> out.append('\n');
                case 't' -> out.append('\t');
                case 'x' -> {
                    var end = i + 1;
                    while (end < value.length() && end < i + 5 && Character.digit(value.charAt(end), 16) >= 0) {
                        end++;
                    }
                    if (end > i + 1) {
                        out.append((char) Integer.parseInt(value.substring(i + 1, end), 16));
                        i = end - 1;
                    } else {
                        out.append(next);
                    }
                }
                default -> out.append(next);
            }
        }
        return out.toString().startsWith("@@") ? out.substring(1) : out.toString();
    }
}
