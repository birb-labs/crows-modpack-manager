package com.birblabs.crows.app.view;

import static com.birblabs.crows.modpack.ModRecord.Source.CURSEFORGE;
import static com.birblabs.crows.modpack.ModRecord.Source.MODRINTH;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.birblabs.crows.core.Language;
import com.birblabs.crows.core.Messages;
import com.birblabs.crows.modpack.ContentKind;
import com.birblabs.crows.modpack.FileRef;
import com.birblabs.crows.modpack.Instance;
import com.birblabs.crows.modpack.Project;
import com.birblabs.crows.modpack.ProjectRef;
import com.birblabs.crows.modpack.ProjectVersion;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import javafx.scene.control.ListView;
import javafx.scene.control.TextArea;
import javafx.scene.control.ToggleButton;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class ModPageTest {
    // The controller hands the same list back when only a changelog arrives.
    private static final List<ProjectVersion> VERSIONS = List.of(new ProjectVersion(CURSEFORGE, "7", "5", "Jade 7",
            "Jade 7", "release", "2026-01-01T00:00:00Z", "", List.of("forge"), List.of("1.20.1"), List.of(),
            new FileRef("", "jade.jar", "sha1", "", 1)));

    private final Messages messages = Messages.load(Language.EN_US);
    private final List<String> calls = new ArrayList<>();
    private final ModpackActions actions = (ModpackActions) Proxy.newProxyInstance(
            ModpackActions.class.getClassLoader(), new Class<?>[] {ModpackActions.class}, (proxy, method, args) -> {
                calls.add(method.getName());
                return null;
            });

    @BeforeAll
    static void display() {
        FxToolkit.require();
    }

    private static ModpacksState.Open open(Map<String, Optional<String>> changelogs) {
        var project = new Project(CURSEFORGE, "5", "jade", "Jade", "Snownee", "Short", "", "", 10, 0, "", List.of(),
                List.of(), Map.of(), "", "");
        var page = new ModpacksState.Page(project, VERSIONS,
                Optional.of(new ProjectRef(MODRINTH, "jade")), changelogs);
        var instance = new Instance(Path.of("alpha"), "Alpha", "", "1.20.1", Optional.empty(), "");
        return new ModpacksState.Open(instance, ContentKind.MOD, true, "", List.of(), Map.of(), List.of(), false,
                Map.of(), page, null, List.of(), null, Map.of(), List.of(), Map.of(), Map.of(), Map.of());
    }

    private ModPage page(Map<String, Optional<String>> changelogs) {
        var page = new ModPage(actions, uri -> {}, new RemoteImages(Runnable::run, () -> {}));
        page.update(messages, Locale.US, open(changelogs), false, true, true);
        return page;
    }

    private void showVersions(ModPage page) {
        FxToolkit.find(page, ToggleButton.class, "page-VERSIONS").fire();
        FxToolkit.find(page, ListView.class, null).getSelectionModel().select(0);
    }

    @Test
    void theSiteSwitchAsksForTheOtherSide() {
        FxToolkit.run(() -> {
            var page = page(Map.of());

            FxToolkit.find(page, ToggleButton.class, "provider-side-CURSEFORGE").fire();
            assertEquals(List.of(), calls);

            FxToolkit.find(page, ToggleButton.class, "provider-side-MODRINTH").fire();
            assertEquals(List.of("viewOther"), calls);
        });
    }

    @Test
    void aChangelogThatCouldNotBeReadSaysSo() {
        FxToolkit.run(() -> {
            var page = page(Map.of());
            showVersions(page);
            var text = FxToolkit.find(page, TextArea.class, "page-changelog");
            assertEquals(messages.get("modpacks.loading"), text.getText());

            page.update(messages, Locale.US, open(Map.of("7", Optional.empty())), false, true, true);

            assertEquals(messages.get("modpacks.changelog_failed"), text.getText());
            assertEquals(List.of("selectVersion"), calls);
        });
    }
}
