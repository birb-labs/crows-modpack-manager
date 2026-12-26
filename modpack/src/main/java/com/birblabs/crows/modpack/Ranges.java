package com.birblabs.crows.modpack;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Version ranges as the loaders write them. Unsure ones accept nothing and refuse nothing. */
public final class Ranges {
    private static final Pattern VERSION =
            Pattern.compile("(\\d+(?:\\.\\d+)*)(?:-([0-9A-Za-z.\\-]*))?(?:\\+.*)?");
    private static final Pattern PREDICATE = Pattern.compile("(>=|<=|>|<|=|~|\\^)?(.+)");
    private static final Pattern INTERVAL = Pattern.compile("\\s*([\\[(])([^\\[\\]()]*)([\\])])\\s*(,|$)");

    public record Range(String text, Function<String, Optional<Boolean>> rule) {
        public Optional<Boolean> accepts(String version) {
            return rule.apply(version);
        }
    }

    private record Version(List<BigInteger> core, String pre) {
        static Optional<Version> parse(String text) {
            var match = VERSION.matcher(text);
            if (!match.matches()) {
                return Optional.empty();
            }
            var core = new ArrayList<BigInteger>();
            for (var part : match.group(1).split("\\.")) {
                core.add(new BigInteger(part));
            }
            return Optional.of(new Version(core, match.group(2)));
        }

        BigInteger at(int index) {
            return index < core.size() ? core.get(index) : BigInteger.ZERO;
        }

        int compareCore(Version other) {
            for (var i = 0; i < Math.max(core.size(), other.core.size()); i++) {
                var result = at(i).compareTo(other.at(i));
                if (result != 0) {
                    return result;
                }
            }
            return 0;
        }

        int compare(Version other) {
            var result = compareCore(other);
            if (result != 0 || pre == null || other.pre == null) {
                return result != 0 ? result : Boolean.compare(pre == null, other.pre == null);
            }
            var mine = pre.split("\\.");
            var theirs = other.pre.split("\\.");
            for (var i = 0; i < Math.min(mine.length, theirs.length); i++) {
                var numbers = mine[i].matches("\\d+") && theirs[i].matches("\\d+");
                result = numbers ? new BigInteger(mine[i]).compareTo(new BigInteger(theirs[i]))
                        : mine[i].compareTo(theirs[i]);
                if (result != 0) {
                    return result;
                }
            }
            return pre.isEmpty() || other.pre.isEmpty() ? Boolean.compare(!pre.isEmpty(), !other.pre.isEmpty())
                    : Integer.compare(mine.length, theirs.length);
        }
    }

    private Ranges() {
    }

    /** Any of the entries is enough; inside one, every predicate separated by spaces has to hold. */
    public static Range fabric(List<String> entries) {
        return new Range(entries.stream().collect(Collectors.joining(" || ")), version -> {
            var unsure = false;
            for (var entry : entries) {
                var all = Optional.of(true);
                for (var predicate : entry.strip().split("\\s+")) {
                    var result = predicate(predicate, version);
                    if (result.isEmpty()) {
                        all = result;
                    } else if (!result.get()) {
                        all = result;
                        break;
                    }
                }
                if (all.isEmpty()) {
                    unsure = true;
                } else if (all.get()) {
                    return all;
                }
            }
            return unsure ? Optional.empty() : Optional.of(false);
        });
    }

    public static Range maven(String text) {
        var range = text.strip();
        return new Range(range, version -> {
            if (range.isEmpty() || range.equals("*") || !range.startsWith("[") && !range.startsWith("(")) {
                return Optional.of(true);
            }
            var match = INTERVAL.matcher(range);
            var at = 0;
            var unsure = false;
            var accepted = false;
            while (at < range.length()) {
                if (!match.find(at) || match.start() != at) {
                    return Optional.empty();
                }
                at = match.end();
                var inside = interval(match.group(1), match.group(2), match.group(3), version);
                unsure |= inside.isEmpty();
                accepted |= inside.orElse(false);
            }
            return accepted ? Optional.of(true) : unsure ? Optional.empty() : Optional.of(false);
        });
    }

    private static Optional<Boolean> interval(String open, String body, String close, String version) {
        var bounds = body.split(",", -1);
        if (bounds.length > 2) {
            return Optional.empty();
        }
        var low = bounds[0].strip();
        var high = bounds[bounds.length - 1].strip();
        if (!low.isEmpty()) {
            var above = side(version, low);
            if (above.isEmpty()) {
                return Optional.empty();
            }
            if (above.get() < 0 || above.get() == 0 && open.equals("(")) {
                return Optional.of(false);
            }
        }
        if (!high.isEmpty()) {
            var below = side(version, high);
            if (below.isEmpty()) {
                return Optional.empty();
            }
            if (below.get() > 0 || below.get() == 0 && close.equals(")")) {
                return Optional.of(false);
            }
        }
        return Optional.of(true);
    }

    // Maven orders qualifiers by rules of its own, so equal numbers with different qualifiers stay unsure.
    private static Optional<Integer> side(String version, String bound) {
        if (version.equals(bound)) {
            return Optional.of(0);
        }
        var mine = Version.parse(version);
        var theirs = Version.parse(bound);
        if (mine.isEmpty() || theirs.isEmpty()) {
            return Optional.empty();
        }
        var result = mine.get().compareCore(theirs.get());
        // Maven ranks a build suffix, which the numbers leave out.
        if (result == 0 && (mine.get().pre() != null || theirs.get().pre() != null
                || version.contains("+") || bound.contains("+"))) {
            return Optional.empty();
        }
        return Optional.of(Integer.signum(result));
    }

    private static Optional<Boolean> predicate(String predicate, String version) {
        if (predicate.equals("*") || predicate.isEmpty() || predicate.equals(version)) {
            return Optional.of(true);
        }
        var match = PREDICATE.matcher(predicate);
        var mine = Version.parse(version);
        if (!match.matches() || mine.isEmpty()) {
            return Optional.empty();
        }
        var operator = match.group(1) == null ? "=" : match.group(1);
        var text = match.group(2);
        if (operator.equals("=") && text.matches("\\d+(\\.\\d+)*(\\.[xX*])+")) {
            var fixed = Version.parse(text.replaceAll("(\\.[xX*])+$", "")).orElseThrow();
            var same = true;
            for (var i = 0; i < fixed.core().size(); i++) {
                same &= mine.get().at(i).equals(fixed.at(i));
            }
            return Optional.of(same);
        }
        var wanted = Version.parse(text);
        if (wanted.isEmpty()) {
            return Optional.empty();
        }
        var result = mine.get().compare(wanted.get());
        return Optional.of(switch (operator) {
            case ">=" -> result >= 0;
            case "<=" -> result <= 0;
            case ">" -> result > 0;
            case "<" -> result < 0;
            case "~" -> result >= 0 && mine.get().at(0).equals(wanted.get().at(0))
                    && mine.get().at(1).equals(wanted.get().at(1));
            case "^" -> result >= 0 && mine.get().at(0).equals(wanted.get().at(0));
            default -> result == 0;
        });
    }
}
