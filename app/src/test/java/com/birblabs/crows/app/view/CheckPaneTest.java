package com.birblabs.crows.app.view;

import static com.birblabs.crows.app.view.Views.MESSAGES;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.birblabs.crows.modpack.Checkup;
import com.birblabs.crows.modpack.Checkup.Level;
import com.birblabs.crows.modpack.Installed;
import com.birblabs.crows.modpack.ModRecord;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.Labeled;
import javafx.scene.control.ScrollPane;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CheckPaneTest {
    private static final Path ON = Path.of("alpha/minecraft/mods/on.jar");
    private static final Path OFF = Path.of("alpha/minecraft/mods/off.jar.disabled");

    private final Views views = new Views();

    @BeforeAll
    static void toolkit() {
        FxToolkit.require();
    }

    private static Checkup.Finding finding(Level level, String key, List<Path> files, String missing, String setting,
            String... args) {
        return new Checkup.Finding(level, key, List.of(args), files, missing, setting);
    }

    private static Installed item(Path file, boolean enabled) {
        return new Installed(file, enabled, false, Optional.empty(), Optional.empty());
    }

    private CheckPane shown(List<Checkup.Finding> findings, boolean busy) {
        var pane = new CheckPane(views.record(ModpackActions.class), id -> views.calls.add("search " + id));
        var open = Opens.of().installed(item(ON, true), item(OFF, false))
                .check(new ModpacksState.Check(findings)).build();
        pane.update(MESSAGES, Locale.US, open, busy);
        return pane;
    }

    private static void collect(Node node, List<Node> into) {
        into.add(node);
        if (node instanceof ScrollPane scroll && scroll.getSkin() == null) {
            collect(scroll.getContent(), into);
        } else if (node instanceof Parent parent) {
            parent.getChildrenUnmodifiable().forEach(child -> collect(child, into));
        }
    }

    private static List<String> texts(Node node) {
        var all = new ArrayList<Node>();
        collect(node, all);
        return all.stream().filter(Labeled.class::isInstance).map(found -> ((Labeled) found).getText()).toList();
    }

    private static List<String> buttons(Node node) {
        var all = new ArrayList<Node>();
        collect(node, all);
        return all.stream().filter(Button.class::isInstance).map(Node::getId).toList();
    }

    @Test
    void findingsAreOrderedByHowBadTheyAre() {
        FxToolkit.run(() -> {
            var pane = shown(List.of(finding(Level.NOTE, "license", List.of(ON), "", "", "Secret Mod"),
                    finding(Level.WARNING, "modified", List.of(ON), "", "", "Edited Mod"),
                    finding(Level.PROBLEM, "broken", List.of(ON), "", "", "Broken Mod")), false);
            var text = String.join("\n", texts(pane));

            assertTrue(text.indexOf(MESSAGES.get("check.level.PROBLEM")) < text.indexOf("Broken Mod"));
            assertTrue(text.indexOf("Broken Mod") < text.indexOf(MESSAGES.get("check.level.WARNING")));
            assertTrue(text.indexOf("Edited Mod") < text.indexOf(MESSAGES.get("check.level.NOTE")));
            assertTrue(text.indexOf(MESSAGES.get("check.level.NOTE")) < text.indexOf("Secret Mod"));
        });
    }

    @Test
    void nothingIsCalledFineBeforeTheAnswer() {
        FxToolkit.run(() -> {
            assertFalse(texts(shown(null, true)).contains(MESSAGES.get("check.clean")));
            assertTrue(texts(shown(null, true)).contains(MESSAGES.get("check.loading")));
            assertTrue(texts(shown(List.of(), false)).contains(MESSAGES.get("check.clean")));
        });
    }

    @Test
    void aFileCanBeShownAndTurnedOff() {
        FxToolkit.run(() -> {
            var pane = shown(List.of(finding(Level.PROBLEM, "broken", List.of(ON), "", "", "Broken Mod")), false);
            FxToolkit.find(pane, Button.class, "fix-off").fire();
            FxToolkit.find(pane, Button.class, "fix-show").fire();
        });
        assertEquals(List.of("enable " + item(ON, true) + " false", "closeCheck", "searching false", "details " + ON),
                views.calls);
    }

    @Test
    void whatIsOffCanBeTurnedOnAndWhatIsMissingSearchedFor() {
        FxToolkit.run(() -> {
            var pane = shown(List.of(finding(Level.PROBLEM, "disabled", List.of(ON, OFF), "", "", "A", "b"),
                    finding(Level.PROBLEM, "missing", List.of(ON), "fabric-api", "", "A", "fabric-api")), false);
            FxToolkit.find(pane, Button.class, "fix-on").fire();
            FxToolkit.find(pane, Button.class, "fix-search").fire();
        });
        assertEquals(List.of("enable " + item(OFF, false) + " true", "search fabric-api"), views.calls);
    }

    @Test
    void theSettingsFileOfAFindingCanBeOpened() {
        FxToolkit.run(() -> {
            var pane = shown(List.of(finding(Level.WARNING, "config", List.of(Path.of("alpha/minecraft/config/a.json")),
                    "", "config/a.json", "config/a.json", "line 2")), false);
            assertEquals(List.of("check-again", "check-close", "fix-open"), buttons(pane));
            FxToolkit.find(pane, Button.class, "fix-open").fire();
        });
        assertEquals(List.of("openSetting config/a.json"), views.calls);
    }

    @Test
    void aFileThatIsNoLongerThereOffersNothing() {
        FxToolkit.run(() -> assertEquals(List.of("check-again", "check-close"), buttons(shown(List.of(finding(
                Level.PROBLEM, "broken", List.of(Path.of("alpha/minecraft/mods/gone.jar")), "", "", "Gone")),
                false))));
    }

    @Test
    void keysBoundTwiceShareOneCardAndALicenseNoteOffersNothingPerMod() {
        FxToolkit.run(() -> {
            var pane = shown(List.of(finding(Level.NOTE, "keys", List.of(), "", "options.txt", "R", "key.a, key.b"),
                    finding(Level.NOTE, "keys", List.of(), "", "options.txt", "G", "key.c, key.d"),
                    finding(Level.NOTE, "license", List.of(ON, ON), "", "", "Secret Mod")), false);
            var text = texts(pane);

            assertEquals(1, text.stream().filter(MESSAGES.get("check.title.keys")::equals).count());
            assertTrue(text.contains("R: key.a, key.b"));
            assertTrue(text.contains("G: key.c, key.d"));
            assertEquals(List.of("check-again", "check-close", "fix-open"), buttons(pane));
        });
    }

    @Test
    void twoCopiesOfAModAreToldApartByTheirFiles(@TempDir Path dir) throws IOException {
        var record = Files.writeString(dir.resolve("copy.pw.toml"), "filename = 'on.jar'\nname = 'Vehicles'\n");
        var named = new Installed(ON, true, false, ModRecord.read(record), Optional.of(record));
        FxToolkit.run(() -> {
            var pane = new CheckPane(views.record(ModpackActions.class), id -> {});
            var open = Opens.of().installed(named, item(OFF, false)).check(new ModpacksState.Check(List.of(
                    finding(Level.WARNING, "duplicate_unused", List.of(ON, OFF), "", "", "mts")))).build();
            pane.update(MESSAGES, Locale.US, open, false);

            assertTrue(texts(pane).containsAll(List.of("Vehicles", "on.jar", "off.jar")), texts(pane).toString());
            assertEquals(1L, texts(pane).stream().filter(text -> text.equals("off.jar")).count());
        });
    }

    @Test
    void theCheckCanBeRunAgainAndClosedEvenWhileItRuns() {
        FxToolkit.run(() -> {
            assertTrue(FxToolkit.find(shown(null, true), Button.class, "check-again").isDisabled());
            assertFalse(FxToolkit.find(shown(null, true), Button.class, "check-close").isDisabled());
            var pane = shown(List.of(), false);
            FxToolkit.find(pane, Button.class, "check-again").fire();
            FxToolkit.find(pane, Button.class, "check-close").fire();
        });
        assertEquals(List.of("check", "closeCheck"), views.calls);
    }
}
