package com.birblabs.crows.app.view;

import static org.junit.jupiter.api.Assertions.assertSame;
import static com.birblabs.crows.modpack.ModRecord.Source.CURSEFORGE;
import static com.birblabs.crows.modpack.ModRecord.Source.MODRINTH;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.birblabs.crows.modpack.Insight;
import com.birblabs.crows.modpack.Installed;
import com.birblabs.crows.modpack.ModRecord;
import com.birblabs.crows.modpack.Project;
import com.birblabs.crows.modpack.ProjectRef;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import javafx.scene.control.Button;
import javafx.scene.control.ToggleButton;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ModPageTest {
    private final Views views = new Views();

    @TempDir
    Path dir;

    @BeforeAll
    static void display() {
        FxToolkit.require();
    }

    private ModPage page(ModpacksState.Open open) {
        var page = new ModPage(views.record(ModpackActions.class), uri -> {},
                new RemoteImages(Runnable::run, () -> {}));
        page.update(Views.MESSAGES, Locale.US, open, false, true);
        return page;
    }

    private static ModpacksState.Page project() {
        var project = new Project(CURSEFORGE, "5", "jade", "Jade", "Snownee", "Short", "", "", 10, 0, "", List.of(),
                List.of(), Map.of(), "", "");
        return new ModpacksState.Page(project, Optional.of(new ProjectRef(MODRINTH, "jade")));
    }

    private Installed installed(String record) throws IOException {
        Optional<ModRecord> read = Optional.empty();
        if (record != null) {
            read = ModRecord.read(Files.writeString(dir.resolve("jade.pw.toml"), record));
        }
        var jar = Files.writeString(dir.resolve("jade.jar"), "jade");
        return new Installed(jar, true, false, read, Optional.empty());
    }

    @Test
    void theSiteSwitchAsksForTheOtherSide() {
        var open = Opens.of().page(project()).panel(new ModpacksState.Panel(null, false, 1)).build();
        FxToolkit.run(() -> {
            var page = page(open);

            FxToolkit.find(page, ToggleButton.class, "provider-side-CURSEFORGE").fire();
            assertEquals(List.of(), views.calls);

            FxToolkit.find(page, ToggleButton.class, "provider-side-MODRINTH").fire();
            assertEquals(List.of("viewOther"), views.calls);
        });
    }

    @Test
    void aMissingDependencyCanBeInstalledFromTheDetails() throws IOException {
        var item = installed("filename = 'jade.jar'\nname = 'Jade'\n[update.modrinth]\nmod-id = 'j'\nversion = '1'\n");
        var lib = new ProjectRef(MODRINTH, "lib");
        var facts = new Insight.Facts(List.of(new Insight.Link(lib, "Some Library", Optional.empty(),
                Insight.State.MISSING)), List.of(), List.of(), List.of(), List.of(), false);
        var open = Opens.of().installed(item).facts(Map.of(item.file(), facts))
                .panel(new ModpacksState.Panel(item.file(), true, 1)).build();
        FxToolkit.run(() -> {
            var page = page(open);

            FxToolkit.find(page, Button.class, "install-dependency-lib").fire();

            assertEquals(List.of("install " + lib + " null"), views.calls);
        });
    }

    @Test
    void aFileNobodyKnowsOnlyHasItsDetails() throws IOException {
        var item = installed(null);
        var open = Opens.of().installed(item).panel(new ModpacksState.Panel(item.file(), true, 1)).build();
        FxToolkit.run(() -> {
            var page = page(open);

            FxToolkit.find(page, ToggleButton.class, "page-DETAILS");
            assertThrows(AssertionError.class, () -> FxToolkit.find(page, ToggleButton.class, "page-DESCRIPTION"));
            FxToolkit.find(page, Button.class, "page-close").fire();
            assertEquals(List.of("closePage"), views.calls);
        });
    }

    @Test
    void theOtherVersionsAreOneButtonAway() {
        var open = Opens.of().page(project()).panel(new ModpacksState.Panel(null, false, 1)).build();
        FxToolkit.run(() -> {
            var page = page(open);

            FxToolkit.find(page, Button.class, "page-versions").fire();

            assertEquals(List.of("versions " + new ProjectRef(CURSEFORGE, "5") + " "
                    + Optional.of(new ProjectRef(MODRINTH, "jade"))), views.calls);
        });
    }

    @Test
    void theTagMenuOutlivesARedraw() throws IOException {
        var item = installed("filename = 'jade.jar'\nname = 'Jade'\n[update.modrinth]\nmod-id = 'j'\nversion = '1'\n");
        var open = Opens.of().installed(item).panel(new ModpacksState.Panel(item.file(), true, 1)).build();
        FxToolkit.run(() -> {
            var page = page(open);
            var menu = FxToolkit.find(page, javafx.scene.control.MenuButton.class, "page-tags");

            page.update(Views.MESSAGES, Locale.US, open, false, true);

            assertSame(menu, FxToolkit.find(page, javafx.scene.control.MenuButton.class, "page-tags"));
        });
    }
}
