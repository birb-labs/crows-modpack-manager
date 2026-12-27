package com.birblabs.crows.app.view;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.birblabs.crows.modpack.InstanceGroups;
import com.birblabs.crows.modpack.Instance;
import com.birblabs.crows.modpack.UserLibrary;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.MenuButton;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.layout.VBox;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class InstanceListTest {
    private static final InstanceGroups.View SERVERS =
            new InstanceGroups.View("Servers", "", "", List.of("beta"), List.of(), "s1");
    private static final InstanceGroups.View MINE =
            new InstanceGroups.View("Mine", "#ff0000", "line.house", List.of("alpha"), List.of(SERVERS), "");
    private static final InstanceGroups.View LOOSE =
            new InstanceGroups.View("", "", "", List.of("gamma"), List.of(), "");

    private final Views views = new Views();

    @BeforeAll
    static void toolkit() {
        FxToolkit.require();
    }

    private static Instance instance(String folder) {
        return new Instance(Path.of(folder), folder.toUpperCase(), "", "1.20.1", Optional.empty(), "");
    }

    private static ModpacksState state(InstanceGroups.View... groups) {
        var summaries = List.of("alpha", "beta", "gamma").stream()
                .map(folder -> new ModpacksState.Summary(instance(folder), Optional.empty(), 1))
                .toList();
        return new ModpacksState(summaries, null, null, false, null, null, UserLibrary.empty(), null, Map.of(),
                List.of(groups));
    }

    private ModpacksView shown(ModpacksState state) {
        var view = new ModpacksView(views.record(ModpackActions.class), uri -> {}, prefs -> {});
        view.update(views.view(Tab.MODPACKS, Views.state(Views.signedIn())), state);
        return view;
    }

    @Test
    void instancesAreListedByGroupAndSubgroup() {
        FxToolkit.run(() -> {
            var view = shown(state(MINE, LOOSE));
            var mine = FxToolkit.find(view, VBox.class, "group-Mine");

            FxToolkit.find(mine, Button.class, "instance-alpha");
            FxToolkit.find(FxToolkit.find(mine, VBox.class, "subgroup-s1"), Button.class, "instance-beta");
            FxToolkit.find(FxToolkit.find(view, VBox.class, "group-"), Button.class, "instance-gamma");
            assertThrows(AssertionError.class, () -> FxToolkit.find(mine, Button.class, "instance-gamma"));
            FxToolkit.find(view, Button.class, "group-edit-Mine");
            FxToolkit.find(view, Button.class, "subgroup-new-Mine");
            FxToolkit.find(view, Button.class, "subgroup-edit-s1");
            assertThrows(AssertionError.class, () -> FxToolkit.find(view, Button.class, "group-edit-"));
        });
    }

    @Test
    void aCardCanBeMovedToAnyGroupOrSubgroup() {
        FxToolkit.run(() -> {
            var menu = FxToolkit.find(shown(state(MINE, LOOSE)), MenuButton.class, "move-gamma");

            assertEquals(List.of("to-Mine", "to-sub-s1", "to-"),
                    menu.getItems().stream().map(item -> item.getId()).toList());
            menu.getItems().get(1).fire();

            assertEquals("moveInstance " + instance("gamma") + " Mine s1", views.calls.getFirst());
        });
    }

    @Test
    void aSectionCloses() {
        FxToolkit.run(() -> {
            var view = shown(state(MINE, LOOSE));

            FxToolkit.find(view, ToggleButton.class, "group-toggle-Mine").fire();

            assertThrows(AssertionError.class, () -> FxToolkit.find(view, Button.class, "instance-alpha"));
            FxToolkit.find(view, Button.class, "instance-gamma");
        });
    }

    @Test
    void theFilterHidesWhatHasNothingLeft() {
        FxToolkit.run(() -> {
            var view = shown(state(MINE, LOOSE));

            FxToolkit.find(view, TextField.class, "instance-filter").setText("gam");

            assertThrows(AssertionError.class, () -> FxToolkit.find(view, VBox.class, "group-Mine"));
            FxToolkit.find(view, Button.class, "instance-gamma");
        });
    }

    @Test
    void withoutGroupsTheListIsFlat() {
        FxToolkit.run(() -> {
            var view = shown(state(new InstanceGroups.View("", "", "", List.of("alpha", "beta", "gamma"), List.of(), "")));

            FxToolkit.find(view, Button.class, "instance-beta");
            assertThrows(AssertionError.class, () -> FxToolkit.find(view, Node.class, "group-"));
            assertThrows(AssertionError.class, () -> FxToolkit.find(view, MenuButton.class, "move-beta"));
            FxToolkit.find(view, Button.class, "instance-group-new");
        });
    }

    @Test
    void aGroupIsMadeChangedAndDeletedInItsDialog() {
        FxToolkit.run(() -> {
            var view = shown(state(MINE, LOOSE));

            FxToolkit.find(view, Button.class, "group-edit-Mine").fire();
            var name = FxToolkit.find(view, TextField.class, "group-dialog-name");
            assertEquals("Mine", name.getText());
            name.setText("Ours");
            FxToolkit.find(view, Button.class, "group-dialog-save").fire();
            assertEquals("saveInstanceGroup Mine Ours #ff0000 line.house", views.calls.getLast());
            assertThrows(AssertionError.class, () -> FxToolkit.find(view, Button.class, "group-dialog-save"));

            FxToolkit.find(view, Button.class, "instance-group-new").fire();
            assertTrue(FxToolkit.find(view, Button.class, "group-dialog-save").isDisabled());
            FxToolkit.find(view, TextField.class, "group-dialog-name").setText("New");
            FxToolkit.find(view, Button.class, "group-dialog-save").fire();
            assertEquals("saveInstanceGroup  New  ", views.calls.getLast());

            FxToolkit.find(view, Button.class, "subgroup-new-Mine").fire();
            FxToolkit.find(view, TextField.class, "group-dialog-name").setText("Inner");
            FxToolkit.find(view, Button.class, "group-dialog-save").fire();
            assertEquals("saveSubgroup " + new InstanceGroups.Sub("", "Mine", "Inner", "", ""), views.calls.getLast());

            FxToolkit.find(view, Button.class, "subgroup-edit-s1").fire();
            var calls = views.calls.size();
            FxToolkit.find(view, Button.class, "group-dialog-delete").fire();
            assertEquals(calls, views.calls.size());
            FxToolkit.find(view, Button.class, "group-dialog-delete").fire();
            assertEquals("deleteSubgroup s1", views.calls.getLast());

            FxToolkit.find(view, Button.class, "group-edit-Mine").fire();
            FxToolkit.find(view, Button.class, "group-dialog-delete").fire();
            FxToolkit.find(view, Button.class, "group-dialog-delete").fire();
            assertEquals("deleteInstanceGroup Mine", views.calls.getLast());

            FxToolkit.find(view, Button.class, "instance-group-new").fire();
            FxToolkit.find(view, TextField.class, "group-dialog-name").setText(" mine ");
            assertTrue(FxToolkit.find(view, Button.class, "group-dialog-save").isDisabled());
        });
    }
}
