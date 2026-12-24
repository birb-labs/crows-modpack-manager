package com.birblabs.crows.core;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

public enum Channel {
    STABLE, BETA, ALPHA;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Optional<Channel> fromId(String id) {
        return Arrays.stream(values()).filter(channel -> channel.id().equals(id)).findFirst();
    }

    public List<Channel> accepted() {
        return List.of(values()).subList(0, ordinal() + 1).reversed();
    }
}
