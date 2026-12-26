package com.birblabs.crows.app.view;

import java.util.EnumSet;
import java.util.Set;

public enum Column {
    PICTURE, NAME, SOURCES, VERSION, LOADER, CREATOR, TAGS, ACTIONS, ENABLED;

    public boolean optional() {
        return this != ACTIONS && this != ENABLED;
    }

    public static Set<Column> defaults() {
        return EnumSet.of(PICTURE, NAME, VERSION);
    }
}
