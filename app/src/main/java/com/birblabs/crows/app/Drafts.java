package com.birblabs.crows.app;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class Drafts {
    private final Map<String, String> values = new HashMap<>();

    public String get(String id) {
        return values.getOrDefault(id, "");
    }

    public String get(String id, String fallback) {
        return values.getOrDefault(id, fallback);
    }

    public void set(String id, String value) {
        values.put(id, value);
    }

    public void clearAll() {
        values.clear();
    }

    public void clear(String... ids) {
        values.keySet().removeAll(List.of(ids));
    }
}
