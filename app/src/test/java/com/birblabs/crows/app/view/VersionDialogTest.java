package com.birblabs.crows.app.view;

import static com.birblabs.crows.modpack.ModRecord.Source.CURSEFORGE;
import static com.birblabs.crows.modpack.ModRecord.Source.MODRINTH;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.birblabs.crows.modpack.ContentKind;
import com.birblabs.crows.modpack.FileRef;
import com.birblabs.crows.modpack.Loader;
import com.birblabs.crows.modpack.ProjectRef;
import com.birblabs.crows.modpack.ProjectVersion;
import com.birblabs.crows.modpack.SearchFilters;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ListView;
import javafx.scene.control.TextArea;
import javafx.scene.control.ToggleButton;
import javafx.scene.layout.VBox;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class VersionDialogTest {
    private final Views views = new Views();

    @BeforeAll
    static void display() {
        FxToolkit.require();
    }

    private static ProjectVersion version(String id, String minecraft, String loader) {
        return new ProjectVersion(MODRINTH, id, "j", id, id, "release", "2026-01-01T00:00:00Z", "notes of " + id,
                List.of(loader), List.of(minecraft), List.of(), new FileRef("", id + ".jar", "sha1", "", 1));
    }

    private static final List<ProjectVersion> VERSIONS = List.of(version("new", "1.21", "neoforge"),
            version("fits", "1.20.1", "forge"), version("fabric", "1.20.1", "fabric"));

    private static List<String> ids(List<ProjectVersion> versions) {
        return versions.stream().map(ProjectVersion::id).toList();
    }

    @Test
    void the_filters_narrow_by_game_version_and_loader() {
        assertEquals(List.of("fits"), ids(VersionDialog.filtered(VERSIONS, ContentKind.MOD, "1.20.1", Loader.FORGE)));
        assertEquals(List.of("fits", "fabric"),
                ids(VersionDialog.filtered(VERSIONS, ContentKind.MOD, "1.20.1", null)));
        assertEquals(List.of("fabric"), ids(VersionDialog.filtered(VERSIONS, ContentKind.MOD, "1.20.1",
                Loader.QUILT)));
        assertEquals(ids(VERSIONS), ids(VersionDialog.filtered(VERSIONS, ContentKind.MOD, "", null)));
        assertEquals(List.of("fits", "fabric"), ids(VersionDialog.filtered(VERSIONS, ContentKind.RESOURCE_PACK,
                "1.20.1", Loader.FORGE)));
    }

    @SuppressWarnings("unchecked")
    private List<String> opensWith(List<ProjectVersion> versions, SearchFilters filters) {
        var chooser = new ModpacksState.Chooser(new ProjectRef(MODRINTH, "j"), Optional.empty(), "Jade", versions,
                Map.of());
        var shown = new ArrayList<String>();
        FxToolkit.run(() -> {
            var dialog = new VersionDialog(views.record(ModpackActions.class));
            dialog.update(Views.MESSAGES, Locale.US, Opens.of().chooser(chooser).filters(filters).build(), false);
            new Scene(new VBox(dialog), 800, 600);
            shown.addAll(ids((List<ProjectVersion>) FxToolkit
                    .find(dialog, ListView.class, "chooser-versions").getItems()));
        });
        return shown;
    }

    @Test
    void it_opens_on_the_loader_the_search_asked_for() {
        assertEquals(List.of("fabric"),
                opensWith(VERSIONS, SearchFilters.of("1.20.1", Optional.of(Loader.FABRIC))));
    }

    @Test
    void it_opens_on_every_loader_when_the_instance_one_has_nothing() {
        var other = List.of(version("fabric", "1.20.1", "fabric"));

        assertEquals(List.of("fabric"),
                opensWith(other, SearchFilters.of("1.20.1", Optional.of(Loader.FORGE))));
    }

    @Test
    @SuppressWarnings("unchecked")
    void it_opens_on_what_fits_the_instance_and_installs_the_row_pressed() {
        var project = new ProjectRef(MODRINTH, "j");
        var other = new ProjectRef(CURSEFORGE, "9");
        var chooser = new ModpacksState.Chooser(project, Optional.of(other), "Jade", VERSIONS, Map.of());
        FxToolkit.run(() -> {
            var dialog = new VersionDialog(views.record(ModpackActions.class));
            dialog.update(Views.MESSAGES, Locale.US, Opens.of().chooser(chooser).build(), false);
            new Scene(new VBox(dialog), 800, 600);
            var root = dialog.getScene().getRoot();
            root.applyCss();
            root.layout();
            var list = (ListView<ProjectVersion>) FxToolkit.find(dialog, ListView.class, "chooser-versions");
            assertEquals(List.of("fits"), ids(list.getItems()));
            assertEquals("notes of fits",
                    FxToolkit.find(dialog, TextArea.class, "chooser-changelog").getText());

            FxToolkit.find(dialog, Button.class, "install-version-fits").fire();
            ((ComboBox<String>) FxToolkit.find(dialog, ComboBox.class, "chooser-minecraft")).setValue("");
            ((ComboBox<Optional<Loader>>) FxToolkit.find(dialog, ComboBox.class, "chooser-loader"))
                    .setValue(Optional.empty());
            assertEquals(ids(VERSIONS), ids(list.getItems()));
            FxToolkit.find(dialog, ToggleButton.class, "chooser-side-CURSEFORGE").fire();
            FxToolkit.find(dialog, Button.class, "chooser-close").fire();

            assertEquals(List.of("install " + project + " fits", "versions " + other + " " + Optional.of(project),
                    "cancel"), views.calls);
        });
    }
}
