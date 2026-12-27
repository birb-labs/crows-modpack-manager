package com.birblabs.crows.app.view;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.birblabs.crows.app.UserIcons;
import com.birblabs.crows.core.Messages;
import com.birblabs.crows.modpack.Tag;
import com.birblabs.crows.modpack.TagGroup;
import com.birblabs.crows.modpack.UserLibrary;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import javafx.event.ActionEvent;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.ComboBox;
import javafx.scene.control.TextField;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class TagsDialogTest {
    private final Views views = new Views();

    @BeforeAll
    static void toolkit() {
        FxToolkit.require();
    }

    private TagsDialog shown(UserLibrary library) {
        ColorChooser colors = (Node from, Messages messages, String initial, Consumer<String> apply) ->
                apply.accept("#123456");
        var users = UserIcons.none();
        var dialog = new TagsDialog(views.record(ModpackActions.class), () -> views.calls.add("closed"), colors,
                new IconLibrary(users), users, Optional::empty);
        dialog.update(Views.MESSAGES, library);
        new Scene(dialog, 600, 500);
        laid(dialog);
        return dialog;
    }

    private static void laid(TagsDialog dialog) {
        dialog.applyCss();
        dialog.layout();
    }

    private static <T extends Node> T find(TagsDialog dialog, Class<T> type, String id) {
        return FxToolkit.find(dialog, type, id);
    }

    private static void press(TagsDialog dialog, String id) {
        find(dialog, ButtonBase.class, id).fire();
        laid(dialog);
    }

    @SuppressWarnings("unchecked")
    private static ComboBox<String> combo(TagsDialog dialog, String id) {
        return find(dialog, ComboBox.class, id);
    }

    private static UserLibrary grouped() {
        return UserLibrary.empty()
                .saveGroup(new TagGroup("k", "Kind", "#111111", "line.star"))
                .saveGroup(new TagGroup("m", "Mood", "#222222", "line.leaf"));
    }

    @Test
    void aNewTagGoesIntoTheGroupPickedAndDeletingTakesTwoClicks() {
        FxToolkit.run(() -> {
            var library = grouped().saveTag(new Tag("", "Perf", 0, ""));
            var id = library.tags().getFirst().id();
            var dialog = shown(library);

            assertEquals("general", combo(dialog, "tag-new-group").getValue());
            find(dialog, TextField.class, "tag-new-name").setText("Visual");
            combo(dialog, "tag-new-group").setValue("k");
            press(dialog, "tag-add");
            assertEquals("saveTag Tag[id=, name=Visual, color=1, group=k, hex=, icon=]", views.calls.getLast());

            var delete = find(dialog, Button.class, "tag-delete-" + id);
            var before = views.calls.size();
            delete.fire();
            assertEquals(before, views.calls.size());
            delete.fire();
            assertEquals("deleteTag " + id, views.calls.getLast());
        });
    }

    @Test
    void theFieldsForANewTagStayPutWhenTheListChanges() {
        FxToolkit.run(() -> {
            var dialog = shown(UserLibrary.empty());
            var before = find(dialog, TextField.class, "tag-new-name").getParent();
            var children = List.copyOf(dialog.getChildren());

            dialog.update(Views.MESSAGES, UserLibrary.empty().saveTag(new Tag("", "Perf", 0, "")));

            assertEquals(children, dialog.getChildren());
            assertEquals(before, find(dialog, TextField.class, "tag-new-name").getParent());
        });
    }

    @Test
    void aTagHasNoColorOfItsOwnAndChangesGroupFromAList() {
        FxToolkit.run(() -> {
            var library = grouped().saveTag(new Tag("", "Perf", 3, "k"));
            var id = library.tags().getFirst().id();
            var dialog = shown(library);

            assertNull(dialog.lookup("#tag-color-" + id));
            assertEquals("k", combo(dialog, "tag-group-" + id).getValue());
            var name = find(dialog, TextField.class, "tag-name-" + id);
            name.setText("Speed");
            name.fireEvent(new ActionEvent());
            assertEquals("editTag " + id + " Speed null", views.calls.getLast());

            combo(dialog, "tag-group-" + id).setValue("m");
            assertEquals("editTag " + id + " null m", views.calls.getLast());
        });
    }

    @Test
    void aRenameKeepsThePlaceOfWhoeverMovedOn() {
        FxToolkit.run(() -> {
            var library = new UserLibrary[] {
                    UserLibrary.empty().saveTag(new Tag("", "Alpha", 0, "")).saveTag(new Tag("", "Beta", 0, ""))};
            var id = library[0].tags().getFirst().id();
            var other = library[0].tags().getLast().id();
            var dialog = new TagsDialog[1];
            var actions = (ModpackActions) Proxy.newProxyInstance(ModpackActions.class.getClassLoader(),
                    new Class<?>[] {ModpackActions.class}, (proxy, method, args) -> {
                        if (method.getName().equals("editTag")) {
                            library[0] = library[0].editTag((String) args[0], (String) args[1], (String) args[2]);
                            dialog[0].update(Views.MESSAGES, library[0]);
                        }
                        return null;
                    });
            dialog[0] = new TagsDialog(actions, () -> {});
            dialog[0].update(Views.MESSAGES, library[0]);
            new Scene(dialog[0], 600, 500);
            laid(dialog[0]);
            var name = find(dialog[0], TextField.class, "tag-name-" + id);
            var next = find(dialog[0], TextField.class, "tag-name-" + other);
            next.setText("half typed");
            next.requestFocus();

            name.setText("Zed");
            name.fireEvent(new ActionEvent());

            assertSame(next, find(dialog[0], TextField.class, "tag-name-" + other));
            assertSame(next, dialog[0].getScene().getFocusOwner());
            assertEquals("half typed", next.getText());
            assertEquals("Zed", name.getText());
        });
    }

    @Test
    void aTakenNameStaysToBeCorrected() {
        FxToolkit.run(() -> {
            var dialog = shown(UserLibrary.empty().saveTag(new Tag("", "Perf", 0, "")));
            var name = find(dialog, TextField.class, "tag-new-name");
            name.setText("perf");

            press(dialog, "tag-add");

            assertEquals("perf", name.getText());
        });
    }

    @Test
    void theGroupsHaveTheirOwnTabWithAGeneralOneThatStays() {
        FxToolkit.run(() -> {
            var dialog = shown(grouped());
            press(dialog, "tags-tab-GROUPS");

            var general = find(dialog, TextField.class, "group-name-general");
            assertEquals(Views.MESSAGES.get("tags.group.general"), general.getPromptText());
            assertNull(dialog.lookup("#group-delete-general"));
            assertNull(dialog.lookup("#tag-new-name"));
            var delete = find(dialog, Button.class, "group-delete-k");
            delete.fire();
            delete.fire();
            assertEquals("deleteGroup k", views.calls.getLast());

            press(dialog, "tags-tab-TAGS");
            assertNotNull(dialog.lookup("#tag-new-name"));
        });
    }

    @Test
    void priorityChangesByButtonsOrByDragging() {
        FxToolkit.run(() -> {
            var dialog = shown(grouped());
            press(dialog, "tags-tab-GROUPS");

            assertTrue(find(dialog, Button.class, "group-up-k").isDisabled());
            assertTrue(find(dialog, Button.class, "group-down-general").isDisabled());
            press(dialog, "group-down-k");
            assertEquals("moveGroup k 1", views.calls.getLast());
            press(dialog, "group-up-m");
            assertEquals("moveGroup m 0", views.calls.getLast());

            dialog.drop("general", "k");
            assertEquals("moveGroup general 0", views.calls.getLast());
        });
    }

    @Test
    void aGroupIsMadeRenamedAndColored() {
        FxToolkit.run(() -> {
            var dialog = shown(grouped());
            press(dialog, "tags-tab-GROUPS");

            find(dialog, TextField.class, "group-new-name").setText("World");
            press(dialog, "group-add");
            assertEquals("saveGroup TagGroup[id=, name=World, hex=#2E7D32, icon=line.tag]", views.calls.getLast());

            var name = find(dialog, TextField.class, "group-name-k");
            name.setText("Kinds");
            name.fireEvent(new ActionEvent());
            assertEquals("saveGroup TagGroup[id=k, name=Kinds, hex=#111111, icon=line.star]", views.calls.getLast());

            press(dialog, "group-color-m");
            assertEquals("saveGroup TagGroup[id=m, name=Mood, hex=#123456, icon=line.leaf]", views.calls.getLast());
        });
    }

    @Test
    void aGroupTakesAnIconFromThePicker() {
        FxToolkit.run(() -> {
            var dialog = shown(grouped());
            press(dialog, "tags-tab-GROUPS");

            press(dialog, "group-icon-k");
            press(dialog, "icon-line.sword");
            assertEquals("saveGroup TagGroup[id=k, name=Kind, hex=#111111, icon=line.sword]", views.calls.getLast());

            press(dialog, "group-icon-done");
            assertNotNull(dialog.lookup("#group-name-k"));
        });
    }
}
