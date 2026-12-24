package com.birblabs.crows.core;

import java.util.Locale;

public enum Os {
    LINUX, WINDOWS;

    public static Os of(String osName) {
        return osName.toLowerCase(Locale.ROOT).startsWith("windows") ? WINDOWS : LINUX;
    }

    public static Os current() {
        return of(System.getProperty("os.name"));
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }
}
