package com.birblabs.crows.core;

import java.util.ResourceBundle;

public final class Messages {
    private final Language language;
    private final ResourceBundle bundle;

    private Messages(Language language) {
        this.language = language;
        this.bundle = ResourceBundle.getBundle("com.birblabs.crows.core.messages", language.locale());
    }

    public static Messages load(Language language) {
        return new Messages(language);
    }

    public boolean has(String key) {
        return bundle.containsKey(key);
    }

    public String get(String key, Object... args) {
        return String.format(language.locale(), bundle.getString(key), args);
    }

    public String count(String key, int amount) {
        return get(amount == 1 && has(key + ".one") ? key + ".one" : key, amount);
    }
}
