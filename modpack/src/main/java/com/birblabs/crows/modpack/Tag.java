package com.birblabs.crows.modpack;

/** The colour is a place in the fixed palette; an empty group means none. */
public record Tag(String id, String name, int color, String group) {
    public static final int COLORS = 8;

    public Tag {
        color = Math.floorMod(color, COLORS);
        group = group == null ? "" : group.strip();
    }
}
