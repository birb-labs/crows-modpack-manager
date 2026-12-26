package com.birblabs.crows.account;

import com.birblabs.crows.core.Language;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.text.Collator;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The first level of states, provinces and regions of each country, by ISO 3166-2 code (Unicode CLDR). */
public final class Subdivisions {
    public record Subdivision(String code, String name) {}

    // Read on first use: code to names in English, Portuguese and Spanish.
    private static final class Table {
        private static final Map<String, String[]> BY_CODE = read();

        private static Map<String, String[]> read() {
            var found = new LinkedHashMap<String, String[]>();
            try (var reader = new BufferedReader(new InputStreamReader(
                    Subdivisions.class.getResourceAsStream("subdivisions.tsv"), StandardCharsets.UTF_8))) {
                reader.lines().map(line -> line.split("\t")).forEach(parts -> found.put(parts[0], parts));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            return found;
        }
    }

    private Subdivisions() {
    }

    public static List<Subdivision> of(String country, Language language) {
        if (country.length() != 2) {
            return List.of();
        }
        var order = Collator.getInstance(language.locale());
        return Table.BY_CODE.keySet().stream()
                .filter(code -> code.startsWith(country + "-"))
                .map(code -> new Subdivision(code, name(code, language)))
                .sorted(Comparator.comparing(Subdivision::name, order))
                .toList();
    }

    /** The name behind a stored code; text written before states were listed is shown as is. */
    public static String name(String code, Language language) {
        var parts = Table.BY_CODE.get(code);
        if (parts == null) {
            return code;
        }
        return parts[switch (language) {
            case EN_US -> 1;
            case PT_BR -> 2;
            case ES -> 3;
        }];
    }
}
