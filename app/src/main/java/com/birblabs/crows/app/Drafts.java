package com.birblabs.crows.app;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class Drafts {
    private final Map<String, String> values = new HashMap<>();

    public String get(String id) {
        return values.getOrDefault(id, "");
    }

    public void set(String id, String value) {
        values.put(id, value);
    }

    public void clear(String... ids) {
        values.keySet().removeAll(List.of(ids));
    }
}
