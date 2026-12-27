package com.birblabs.crows.app.view;

import static com.birblabs.crows.modpack.ModRecord.Source.CURSEFORGE;
import static com.birblabs.crows.modpack.ModRecord.Source.MODRINTH;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.birblabs.crows.core.Language;
import com.birblabs.crows.core.Messages;
import com.birblabs.crows.modpack.ContentKind;
import com.birblabs.crows.modpack.Discovery;
import com.birblabs.crows.modpack.FileRef;
import com.birblabs.crows.modpack.InstallPlan;
import com.birblabs.crows.modpack.ModRecord;
import com.birblabs.crows.modpack.Project;
import com.birblabs.crows.modpack.ProjectRef;
import com.birblabs.crows.modpack.ProjectVersion;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import javafx.scene.control.Button;
import org.junit.jupiter.api.Test;

class ModpacksViewTest {
    private final Messages messages = Messages.load(Language.EN_US);

    private static Project project(ModRecord.Source source, String website) {
        return new Project(source, "5", "jade", "Jade", "Snownee", "", "", "", 10, 3, "MIT", List.of(), List.of(),
                website == null ? Map.of() : Map.of("website", website), "", "");
    }

    @Test
    void aNoticeAboutOneSiteNamesIt() {
        assertEquals(SearchPane.notice(messages, "curseforge", "offline"),
                ModpacksView.noticeText(messages, "error.offline", CURSEFORGE, null));
        assertEquals(messages.get("error.offline"), ModpacksView.noticeText(messages, "error.offline", null, null));
    }

    @Test
    void curseForgePagesLeaveOutWhatItDoesNotTell() {
        var forge = String.join("\n", ModPage.facts(messages, Locale.US, project(CURSEFORGE, null)));
        var modrinth = String.join("\n", ModPage.facts(messages, Locale.US, project(MODRINTH, null)));

        assertTrue(modrinth.contains("followers") && modrinth.contains("MIT"), modrinth);
        assertFalse(forge.contains("followers"), forge);
        assertFalse(forge.contains("MIT"), forge);
        assertTrue(forge.contains("Snownee"), forge);
    }

    @Test
    void eachPageOpensOnItsOwnSite() {
        assertEquals("https://modrinth.com/shader/jade",
                ModPage.address(project(MODRINTH, null), ContentKind.SHADER));
        assertEquals("https://www.curseforge.com/minecraft/mc-mods/jade", ModPage.address(
                project(CURSEFORGE, "https://www.curseforge.com/minecraft/mc-mods/jade"), ContentKind.MOD));
        assertEquals("", ModPage.address(project(CURSEFORGE, null), ContentKind.MOD));
    }

    @Test
    void aBlockedFileOpensItsOwnDownloadPage() {
        var version = new ProjectVersion(CURSEFORGE, "77", "5", "f", "f", "release", "2026-01-01T00:00:00Z", "",
                List.of(), List.of(), List.of(), new FileRef("", "jade.jar", "sha1", "ab", 1));
        var item = new InstallPlan.Item(InstallPlan.Action.INSTALL,
                project(CURSEFORGE, "https://www.curseforge.com/minecraft/mc-mods/jade/"), version, Optional.empty());

        assertEquals(Optional.of("https://www.curseforge.com/minecraft/mc-mods/jade/download/77"),
                BlockedDialog.address(new ModpacksState.Waiting(item, Optional.empty())));
    }

    @Test
    void aMissingSiteSaysWhy() {
        assertEquals(messages.get("modpacks.missing.curseforge"),
                SearchPane.notice(messages, "curseforge", "unauthorized"));
        assertEquals(messages.get("error.curseforge_unavailable"),
                SearchPane.notice(messages, "curseforge", "curseforge_unavailable"));
        assertEquals(messages.get("error.curseforge_off"),
                SearchPane.notice(messages, "curseforge", "curseforge_off"));
        assertEquals("CurseForge did not answer. " + messages.get("error.rate_limited"),
                SearchPane.notice(messages, "curseforge", "rate_limited"));
        assertEquals("Modrinth did not answer. " + messages.get("error.offline"),
                SearchPane.notice(messages, "modrinth", "offline"));
    }

    @Test
    void theNewScreensHaveTextsInEveryLanguage() {
        for (var language : Language.values()) {
            var texts = Messages.load(language);
            for (var key : List.of("modpacks.missing.curseforge", "modpacks.no_answer", "modpacks.changelog_failed",
                    "modpacks.installed_from", "modpacks.elsewhere", "modpacks.open_curseforge",
                    "modpacks.blocked.title", "modpacks.blocked.hint", "modpacks.blocked.waiting",
                    "modpacks.blocked.found", "modpacks.blocked.open", "modpacks.blocked.choose", "settings.provider",
                    "settings.provider.hint")) {
                assertTrue(texts.has(key), language + " " + key);
            }
        }
    }

    @Test
    void theHeaderSpeaksInIcons() {
        FxToolkit.require();
        var views = new Views();
        var state = new ModpacksState(List.of(), Opens.of().build(), null, false, null, null,
                com.birblabs.crows.modpack.UserLibrary.empty(), null, java.util.Map.of());
        FxToolkit.run(() -> {
            var view = new ModpacksView(views.record(ModpackActions.class), uri -> {}, prefs -> {});
            view.update(views.view(Tab.MODPACKS, Views.state(Views.signedIn())), state);

            for (var id : List.of("modpacks-back", "modpacks-updates")) {
                var button = FxToolkit.find(view, Button.class, id);
                assertEquals("", button.getText(), id);
                assertFalse(button.getAccessibleText().isBlank(), id);
            }
        });
    }

    @Test
    void theHeaderOpensTheHistoryWhichTakesTheContent() {
        var views = new Views();
        FxToolkit.run(() -> {
            var view = new ModpacksView(views.record(ModpackActions.class), uri -> {}, prefs -> {});
            var past = new ModpacksState.Past(List.of(), null, false, null, null);
            var closed = new ModpacksState(List.of(), Opens.of().build(), null, false, null, null,
                    com.birblabs.crows.modpack.UserLibrary.empty(), null, java.util.Map.of());
            view.update(views.view(Tab.MODPACKS, Views.state(Views.signedIn())), closed);
            FxToolkit.find(view, Button.class, "modpacks-history").fire();

            view.update(views.view(Tab.MODPACKS, Views.state(Views.signedIn())), new ModpacksState(List.of(),
                    Opens.of().past(past).build(), null, false, null, null, com.birblabs.crows.modpack.UserLibrary.empty(), null, java.util.Map.of()));
            FxToolkit.find(view, HistoryPane.class, null);
            FxToolkit.find(view, Button.class, "modpacks-history").fire();
        });
        assertEquals(List.of("history", "closeHistory"), views.calls);
    }

    @Test
    void theHeaderOpensTheSettingsWhichTakeTheContent() {
        var views = new Views();
        FxToolkit.run(() -> {
            var view = new ModpacksView(views.record(ModpackActions.class), uri -> {}, prefs -> {});
            var editor = new ModpacksState.Editor(List.of("options.txt"), null, null);
            view.update(views.view(Tab.MODPACKS, Views.state(Views.signedIn())), shown(Opens.of().build()));
            FxToolkit.find(view, Button.class, "modpacks-settings").fire();

            view.update(views.view(Tab.MODPACKS, Views.state(Views.signedIn())),
                    shown(Opens.of().editor(editor).build()));
            FxToolkit.find(view, ConfigPane.class, null);
            FxToolkit.find(view, Button.class, "modpacks-settings").fire();
        });
        assertEquals(List.of("settings", "closeSettings"), views.calls);
    }

    @Test
    void theHeaderOpensTheCheckWhichTakesTheContent() {
        var views = new Views();
        FxToolkit.run(() -> {
            var view = new ModpacksView(views.record(ModpackActions.class), uri -> {}, prefs -> {});
            var finding = new com.birblabs.crows.modpack.Checkup.Finding(
                    com.birblabs.crows.modpack.Checkup.Level.PROBLEM, "missing", List.of("A", "fabric-api"),
                    List.of(), "fabric-api", "");
            view.update(views.view(Tab.MODPACKS, Views.state(Views.signedIn())), shown(Opens.of().build()));
            FxToolkit.find(view, Button.class, "modpacks-check").fire();

            view.update(views.view(Tab.MODPACKS, Views.state(Views.signedIn())),
                    shown(Opens.of().check(new ModpacksState.Check(List.of(finding))).build()));
            FxToolkit.find(view, CheckPane.class, null);
            FxToolkit.find(view, Button.class, "fix-search").fire();
            FxToolkit.find(view, Button.class, "modpacks-check").fire();
        });
        assertEquals(List.of("check", "searchFor fabric-api", "closeCheck"), views.calls);
    }

    private static ModpacksState shown(ModpacksState.Open open) {
        return new ModpacksState(List.of(), open, null, false, null, null,
                com.birblabs.crows.modpack.UserLibrary.empty(), null, java.util.Map.of());
    }

    @Test
    void whatIsBeingTypedIsSavedBeforeTheProgramCloses() throws java.io.IOException {
        var views = new Views();
        var jar = java.nio.file.Files.writeString(noteDir.resolve("a.jar"), "a");
        var item = new com.birblabs.crows.modpack.Installed(jar, true, false, java.util.Optional.empty(),
                java.util.Optional.empty());
        FxToolkit.run(() -> {
            var view = new ModpacksView(views.record(ModpackActions.class), uri -> {}, prefs -> {});
            view.update(views.view(Tab.MODPACKS, Views.state(Views.signedIn())), shown(Opens.of().installed(item)
                    .panel(new ModpacksState.Panel(item.file(), true, 1)).build()));
            FxToolkit.find(view, javafx.scene.control.TextArea.class, "page-note").setText("typed");

            view.flush();
        });
        assertEquals(1, views.calls.stream().filter(call -> call.startsWith("note ") && call.endsWith(" typed"))
                .count());
    }

    private static javafx.scene.input.MouseEvent mouse(
            javafx.event.EventType<javafx.scene.input.MouseEvent> type, double x) {
        return new javafx.scene.input.MouseEvent(type, 0, 0, x, 0, javafx.scene.input.MouseButton.PRIMARY, 1,
                false, false, false, false, true, false, false, false, false, false, null);
    }

    @Test
    void draggingTheHandleWidensThePanelAndRemembersIt() throws java.io.IOException {
        FxToolkit.require();
        var views = new Views();
        var jar = java.nio.file.Files.writeString(noteDir.resolve("a.jar"), "a");
        var item = new com.birblabs.crows.modpack.Installed(jar, true, false, java.util.Optional.empty(),
                java.util.Optional.empty());
        var saved = new java.util.ArrayList<com.birblabs.crows.app.UiPrefs>();
        FxToolkit.run(() -> {
            var view = new ModpacksView(views.record(ModpackActions.class), uri -> {}, saved::add);
            var scene = new javafx.scene.Scene(view, 1200, 700);
            view.update(views.view(Tab.MODPACKS, Views.state(Views.signedIn())), shown(Opens.of().installed(item)
                    .panel(new ModpacksState.Panel(item.file(), true, 1)).build()));
            view.applyCss();
            view.layout();
            var handle = FxToolkit.find(view, javafx.scene.layout.Region.class, "panel-handle");
            var page = (javafx.scene.layout.Region) handle.getParent().getChildrenUnmodifiable().getLast();
            assertEquals(340, page.getWidth(), 1);

            handle.fireEvent(mouse(javafx.scene.input.MouseEvent.MOUSE_PRESSED, 800));
            handle.fireEvent(mouse(javafx.scene.input.MouseEvent.MOUSE_DRAGGED, 700));
            view.layout();
            assertEquals(440, page.getWidth(), 1);
            assertTrue(saved.isEmpty());
            handle.fireEvent(mouse(javafx.scene.input.MouseEvent.MOUSE_RELEASED, 700));
            assertEquals(440, saved.getLast().panelWidth());

            handle.fireEvent(mouse(javafx.scene.input.MouseEvent.MOUSE_PRESSED, 800));
            handle.fireEvent(mouse(javafx.scene.input.MouseEvent.MOUSE_DRAGGED, -2000));
            view.layout();
            var list = (javafx.scene.layout.Region) handle.getParent().getChildrenUnmodifiable().getFirst();
            assertTrue(list.getWidth() >= 359, "list " + list.getWidth());
            handle.fireEvent(mouse(javafx.scene.input.MouseEvent.MOUSE_DRAGGED, 2000));
            view.layout();
            assertEquals(320, page.getWidth(), 1);
        });
    }

    @org.junit.jupiter.api.io.TempDir
    java.nio.file.Path noteDir;
}
