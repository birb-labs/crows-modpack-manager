package com.birblabs.crows.modpack;

import java.util.Locale;

public enum Loader {
    FABRIC("net.fabricmc.fabric-loader"),
    FORGE("net.minecraftforge"),
    NEOFORGE("net.neoforged"),
    QUILT("org.quiltmc.quilt-loader");

    private final String uid;

    Loader(String uid) {
        this.uid = uid;
    }

    public String uid() {
        return uid;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }
}
