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

    private Versions() {
    }

    static int compare(String first, String second) {
        var a = parts(first);
        var b = parts(second);
        for (var i = 0; i < Math.min(a.size(), b.size()); i++) {
            var left = a.get(i);
            var right = b.get(i);
            var order = numeric(left) && numeric(right)
                    ? new BigInteger(left).compareTo(new BigInteger(right))
                    : left.compareTo(right);
            if (order != 0) {
                return order;
            }
        }
        if (a.size() == b.size()) {
            return 0;
        }
        var longer = a.size() > b.size() ? a : b;
        var order = EARLY.contains(longer.get(Math.min(a.size(), b.size()))) ? -1 : 1;
        return a.size() > b.size() ? order : -order;
    }

    private static boolean numeric(String part) {
        return Character.isDigit(part.charAt(0));
    }

    private static List<String> parts(String version) {
        return PART.matcher(version.toLowerCase(Locale.ROOT)).results().map(found -> found.group()).toList();
    }
}
