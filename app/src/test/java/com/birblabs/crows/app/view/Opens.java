package com.birblabs.crows.app.view;

import com.birblabs.crows.modpack.ContentKind;
import com.birblabs.crows.modpack.Insight;
import com.birblabs.crows.modpack.Installed;
import com.birblabs.crows.modpack.Instance;
import com.birblabs.crows.modpack.Loader;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** An open Forge 1.20.1 instance, with only what a test cares about filled in. */
final class Opens {
    private List<Installed> installed = List.of();
    private Map<Path, Insight.Facts> facts = Map.of();
    private ModpacksState.Page page;
    private ModpacksState.Panel panel;
    private ModpacksState.Chooser chooser;

    static Opens of() {
        return new Opens();
    }

    Opens installed(Installed... items) {
        installed = List.of(items);
        return this;
    }

    Opens facts(Map<Path, Insight.Facts> value) {
        facts = value;
        return this;
    }

    Opens page(ModpacksState.Page value) {
        page = value;
        return this;
    }

    Opens panel(ModpacksState.Panel value) {
        panel = value;
        return this;
    }

    Opens chooser(ModpacksState.Chooser value) {
        chooser = value;
        return this;
    }

    ModpacksState.Open build() {
        var instance = new Instance(Path.of("alpha"), "Alpha", "", "1.20.1", Optional.of(Loader.FORGE), "47.4.10");
        return new ModpacksState.Open(instance, ContentKind.MOD, false, "", installed, Map.of(), List.of(), false,
                Map.of(), page, null, List.of(), null, Map.of(), List.of(), facts, Map.of(), Map.of(), panel, chooser);
    }
}
