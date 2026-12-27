package com.birblabs.crows.app.view;

import com.birblabs.crows.modpack.ContentKind;
import com.birblabs.crows.modpack.Insight;
import com.birblabs.crows.modpack.InstallPlan;
import com.birblabs.crows.modpack.Installed;
import com.birblabs.crows.modpack.Instance;
import com.birblabs.crows.modpack.Loader;
import com.birblabs.crows.modpack.SearchFilters;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;

final class Opens {
    private List<Installed> installed = List.of();
    private Map<Path, Insight.Facts> facts = Map.of();
    private Map<Path, InstallPlan.Item> updates = Map.of();
    private ModpacksState.Page page;
    private ModpacksState.Panel panel;
    private ModpacksState.Chooser chooser;
    private ModpacksState.Past past;
    private ModpacksState.Editor editor;
    private ModpacksState.Check check;
    private com.birblabs.crows.modpack.Shelf shelf = com.birblabs.crows.modpack.Shelf.EMPTY;
    private ContentKind kind = ContentKind.MOD;
    private SearchFilters filters = SearchFilters.of("1.20.1", Optional.of(Loader.FORGE));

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

    Opens updates(Map<Path, InstallPlan.Item> value) {
        updates = value;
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

    Opens past(ModpacksState.Past value) {
        past = value;
        return this;
    }

    Opens editor(ModpacksState.Editor value) {
        editor = value;
        return this;
    }

    Opens check(ModpacksState.Check value) {
        check = value;
        return this;
    }

    Opens filters(SearchFilters value) {
        filters = value;
        return this;
    }

    Opens shelf(com.birblabs.crows.modpack.Shelf value) {
        shelf = value;
        return this;
    }

    Opens kind(ContentKind value) {
        kind = value;
        return this;
    }

    ModpacksState.Open build() {
        var instance = new Instance(Path.of("alpha"), "Alpha", "", "1.20.1", Optional.of(Loader.FORGE), "47.4.10");
        return new ModpacksState.Open(instance, kind, false, "", installed, updates, List.of(), false,
                Map.of(), page, null, List.of(), null, Map.of(), List.of(), facts, Map.of(), Map.of(), panel, chooser,
                shelf, past, editor,
                new ModpacksState.Searching(filters, List.of(), List.of()), check);
    }
}
