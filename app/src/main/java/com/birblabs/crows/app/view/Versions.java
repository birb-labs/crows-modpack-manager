package com.birblabs.crows.app.view;

import java.math.BigInteger;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Orders version numbers as people read them: 11.12 comes after 11.8, and a beta before its release. */
final class Versions {
    private static final Pattern PART = Pattern.compile("\\d+|\\p{L}+");
    private static final Set<String> EARLY = Set.of("alpha", "beta", "pre", "rc", "snapshot");

    private static final int END = 1;
    private static final int NUMBER = 3;

    private Versions() {
    }

    // Both are read part by part, one that ran out counting as a part of its own: after the early words, before
    // everything else. Anything less regular goes round in circles, and sorting then fails.
    static int compare(String first, String second) {
        var a = parts(first);
        var b = parts(second);
        for (var i = 0; i < Math.max(a.size(), b.size()); i++) {
            var left = i < a.size() ? a.get(i) : "";
            var right = i < b.size() ? b.get(i) : "";
            var order = Integer.compare(rank(left), rank(right));
            if (order == 0) {
                order = rank(left) == NUMBER
                        ? new BigInteger(left).compareTo(new BigInteger(right))
                        : left.compareTo(right);
            }
            if (order != 0) {
                return order;
            }
        }
        return 0;
    }

    private static int rank(String part) {
        if (part.isEmpty()) {
            return END;
        }
        if (Character.isDigit(part.charAt(0))) {
            return NUMBER;
        }
        return EARLY.contains(part) ? END - 1 : END + 1;
    }

    private static List<String> parts(String version) {
        return PART.matcher(version.toLowerCase(Locale.ROOT)).results().map(found -> found.group()).toList();
    }
}
