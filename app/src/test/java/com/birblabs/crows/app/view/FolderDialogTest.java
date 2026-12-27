package com.birblabs.crows.app.view;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.birblabs.crows.app.UserIcons;
import com.birblabs.crows.core.Messages;
import com.birblabs.crows.modpack.Shelf;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.CheckBox;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class FolderDialogTest {
    private final Views views = new Views();
    private final List<String> asked = new ArrayList<>();

    @BeforeAll
    static void toolkit() {
        FxToolkit.require();
    }

    private FolderDialog shown(Shelf.Folder folder) {
        ColorChooser colors = (Node from, Messages messages, String initial, Consumer<String> apply) -> {
            asked.add(initial);
            apply.accept("#123456");
        };
        var users = UserIcons.none();
        var dialog = new FolderDialog(views.record(ModpackActions.class), () -> views.calls.add("closed"), colors,
                new IconLibrary(users), users, Optional::empty);
        dialog.show(Views.MESSAGES, folder, List.of("Food", "Magic"), List.of("Fav"));
        new Scene(dialog, 600, 600);
        dialog.applyCss();
        dialog.layout();
        return dialog;
    }

    private static <T extends Node> T find(FolderDialog dialog, Class<T> type, String id) {
        return FxToolkit.find(dialog, type, id);
    }

    @Test
    void savesTheNameLookAndRule() {
        FxToolkit.run(() -> {
            var dialog = shown(new Shelf.Folder("f", "Old", ""));

            find(dialog, TextField.class, "folder-name").setText("New");
            find(dialog, ToggleButton.class, "icon-line.wand").fire();
            find(dialog, ButtonBase.class, "folder-color").fire();
            find(dialog, CheckBox.class, "folder-dynamic").fire();
            find(dialog, CheckBox.class, "folder-rule-category-Magic").fire();
            find(dialog, CheckBox.class, "folder-rule-tag-Fav").fire();
            find(dialog, CheckBox.class, "folder-rule-all").fire();
            find(dialog, ButtonBase.class, "folder-save").fire();

            var rule = new Shelf.Rule(List.of("Magic"), List.of("Fav"), true);
            assertEquals(List.of("styleFolder f New line.wand #123456 " + rule, "closed"), views.calls);
        });
    }

    @Test
    void staysOpenWhenTheFolderCannotBeSaved() {
        FxToolkit.run(() -> {
            var dialog = shown(new Shelf.Folder("f", "Old", ""));
            views.refusing = true;

            find(dialog, ButtonBase.class, "folder-save").fire();

            assertEquals(1, views.calls.size());
        });
    }

    @Test
    void aDynamicFolderNeedsSomethingToGather() {
        FxToolkit.run(() -> {
            var dialog = shown(new Shelf.Folder("f", "Old", ""));

            find(dialog, CheckBox.class, "folder-dynamic").fire();
            assertTrue(find(dialog, ButtonBase.class, "folder-save").isDisabled());

            find(dialog, CheckBox.class, "folder-rule-tag-Fav").fire();
            assertFalse(find(dialog, ButtonBase.class, "folder-save").isDisabled());
        });
    }

    @Test
    void showsWhatTheFolderHasAndKeepsRuleNamesNoLongerSeen() {
        FxToolkit.run(() -> {
            var rule = new Shelf.Rule(List.of("Gone"), List.of(), false);
            var dialog = shown(new Shelf.Folder("f", "Auto", "", "line.leaf", "#00FF00", rule));

            assertTrue(find(dialog, ToggleButton.class, "icon-line.leaf").isSelected());
            assertTrue(find(dialog, CheckBox.class, "folder-dynamic").isSelected());
            assertTrue(find(dialog, CheckBox.class, "folder-rule-category-Gone").isSelected());
            find(dialog, ButtonBase.class, "folder-color").fire();
            assertEquals(List.of("#00FF00"), asked);

            find(dialog, ButtonBase.class, "folder-cancel").fire();
            assertEquals(List.of("closed"), views.calls);
        });
    }

    @Test
    void anIconFromBeforeStaysUntilAnotherIsPicked() {
        FxToolkit.run(() -> {
            var dialog = shown(new Shelf.Folder("f", "Old", "", "WAND", "", Shelf.Rule.NONE));

            find(dialog, ButtonBase.class, "folder-save").fire();

            assertEquals("styleFolder f Old WAND  " + Shelf.Rule.NONE, views.calls.getFirst());
        });
    }

    @Test
    void aFolderThatStopsBeingDynamicLosesItsRule() {
        FxToolkit.run(() -> {
            var rule = new Shelf.Rule(List.of("Food"), List.of(), false);
            var dialog = shown(new Shelf.Folder("f", "Auto", "", "", "", rule));

            find(dialog, CheckBox.class, "folder-dynamic").fire();
            find(dialog, ButtonBase.class, "folder-save").fire();

            assertEquals("styleFolder f Auto   " + Shelf.Rule.NONE, views.calls.getFirst());
        });
    }

    @Test
    void theButtonsStayReachableInASmallWindow() {
        FxToolkit.run(() -> {
            var dialog = shown(new Shelf.Folder("f", "Auto", "", "", "",
                    new Shelf.Rule(List.of("Food"), List.of(), false)));

            assertTrue(dialog.minHeight(600) <= 460, () -> "min height " + dialog.minHeight(600));
        });
    }
}
