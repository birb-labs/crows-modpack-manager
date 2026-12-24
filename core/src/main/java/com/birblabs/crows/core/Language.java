package com.birblabs.crows.core;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

public enum Language {
    PT_BR("pt-BR"), EN_US("en-US"), ES("es");

    private final String tag;

    Language(String tag) {
        this.tag = tag;
    }

    public String tag() {
        return tag;
    }

    public Locale locale() {
        return Locale.forLanguageTag(tag);
    }

    public static Optional<Language> fromTag(String tag) {
        return Arrays.stream(values()).filter(language -> language.tag.equals(tag)).findFirst();
    }

    public static Language fromLocale(Locale locale) {
        return switch (locale.getLanguage()) {
            case "pt" -> PT_BR;
            case "es" -> ES;
            default -> EN_US;
        };
    }
}
