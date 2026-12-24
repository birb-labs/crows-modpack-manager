package com.birblabs.crows.core;

import java.util.Comparator;
import java.util.regex.Pattern;

public record Version(int major, int minor, int patch, Channel channel, int pre) implements Comparable<Version> {
    private static final Pattern FORMAT =
            Pattern.compile("(\\d{1,9})\\.(\\d{1,9})\\.(\\d{1,9})(?:-(alpha|beta)\\.(\\d{1,9}))?");
    private static final Comparator<Version> ORDER = Comparator.comparingInt(Version::major)
            .thenComparingInt(Version::minor)
            .thenComparingInt(Version::patch)
            .thenComparing(Version::channel, Comparator.reverseOrder())
            .thenComparingInt(Version::pre);

    public static Version parse(String text) {
        var match = FORMAT.matcher(text);
        if (!match.matches()) {
            throw new IllegalArgumentException("Invalid version: " + text);
        }
        var channel = match.group(4) == null ? Channel.STABLE : Channel.fromId(match.group(4)).orElseThrow();
        return new Version(
                Integer.parseInt(match.group(1)),
                Integer.parseInt(match.group(2)),
                Integer.parseInt(match.group(3)),
                channel,
                match.group(5) == null ? 0 : Integer.parseInt(match.group(5)));
    }

    @Override
    public int compareTo(Version other) {
        return ORDER.compare(this, other);
    }

    @Override
    public String toString() {
        var base = major + "." + minor + "." + patch;
        return channel == Channel.STABLE ? base : base + "-" + channel.id() + "." + pre;
    }
}
