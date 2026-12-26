package com.birblabs.crows.app.view;

import com.birblabs.crows.modpack.ModRecord;

/** The names of the sites a mod comes from. */
final class Badges {
    private Badges() {
    }

    static String name(ModRecord.Source source) {
        return source == ModRecord.Source.CURSEFORGE ? "CurseForge" : "Modrinth";
    }
}
