package com.birblabs.crows.modpack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;

/** Mods that belong together by their names, such as an addon and what it extends. */
public final class Families {
    public record Member(String key, String title, List<String> creators) {}

    private static final Pattern SEPARATOR = Pattern.compile("[^\\p{L}\\p{Nd}'\u2019]+");
    private static final Set<String> ARTICLES = Set.of("a", "an", "the");

    private record Named(Member member, List<String> words, List<String> plain) {}

    private Families() {
    }

    /** The family of each key that has one. */
    public static Map<String, String> of(List<Member> members) {
        var named = members.stream().map(Families::named).filter(item -> !item.plain().isEmpty()).toList();
        var root = new int[named.size()];
        for (var i = 0; i < root.length; i++) {
            root[i] = i;
        }
        for (var i = 0; i < named.size(); i++) {
            for (var j = i + 1; j < named.size(); j++) {
                if (related(named.get(i), named.get(j))) {
                    root[find(root, i)] = find(root, j);
                }
            }
        }
        var groups = new LinkedHashMap<Integer, List<Named>>();
        for (var i = 0; i < named.size(); i++) {
            groups.computeIfAbsent(find(root, i), ignored -> new ArrayList<>()).add(named.get(i));
        }
        var found = groups.values().stream().filter(group -> group.size() > 1).toList();
        var shared = new TreeMap<String, Integer>(String.CASE_INSENSITIVE_ORDER);
        found.forEach(group -> shared.merge(name(group), 1, Integer::sum));
        var families = new LinkedHashMap<String, String>();
        var taken = new TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
        for (var group : found) {
            var name = name(group);
            var label = name;
            if (shared.get(name) > 1) {
                label = maker(group).map(maker -> name + " (" + maker + ")").orElse(name);
            }
            var free = label;
            for (var number = 2; !taken.add(free); number++) {
                free = label + " " + number;
            }
            for (var item : group) {
                families.put(item.member().key(), free);
            }
        }
        return families;
    }

    // Someone all of them have in common, or else who made the first.
    private static Optional<String> maker(List<Named> group) {
        var common = new TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
        common.addAll(group.getFirst().member().creators());
        group.forEach(item -> common.retainAll(item.member().creators()));
        return common.stream().findFirst()
                .or(() -> group.stream().flatMap(item -> item.member().creators().stream()).findFirst());
    }

    private static Named named(Member member) {
        var words = SEPARATOR.splitAsStream(member.title()).filter(word -> !word.isEmpty()).toList();
        return new Named(member, words, words.stream().map(word -> word.toLowerCase(Locale.ROOT)).toList());
    }

    private static boolean related(Named first, Named second) {
        var shared = shared(first.plain(), second.plain());
        if (shared == Math.min(first.plain().size(), second.plain().size())) {
            return true;
        }
        return shared > 0 && !ARTICLES.contains(first.plain().getFirst())
                && !Collections.disjoint(first.member().creators(), second.member().creators());
    }

    private static int shared(List<String> first, List<String> second) {
        var length = 0;
        while (length < first.size() && length < second.size() && first.get(length).equals(second.get(length))) {
            length++;
        }
        return length;
    }

    private static String name(List<Named> group) {
        var shortest = group.stream()
                .min(Comparator.comparingInt((Named item) -> item.words().size())
                        .thenComparing(item -> item.member().title(), String.CASE_INSENSITIVE_ORDER))
                .orElseThrow();
        var length = group.stream().mapToInt(item -> shared(shortest.plain(), item.plain())).min().orElse(0);
        return String.join(" ", shortest.words().subList(0, Math.max(1, length)));
    }

    private static int find(int[] root, int item) {
        while (root[item] != item) {
            item = root[item] = root[root[item]];
        }
        return item;
    }
}
