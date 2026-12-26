package com.birblabs.crows.app.view;

import static org.junit.jupiter.api.Assertions.assertSame;
import java.lang.reflect.Proxy;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.birblabs.crows.modpack.Tag;
import com.birblabs.crows.modpack.UserLibrary;
import javafx.scene.Scene;
import javafx.scene.control.Button;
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
        var dialog = new TagsDialog(views.record(ModpackActions.class), () -> views.calls.add("closed"));
        dialog.update(Views.MESSAGES, library);
        new Scene(dialog, 600, 500);
        dialog.applyCss();
        dialog.layout();
        return dialog;
    }

    @Test
    void a_new_tag_is_asked_for_and_deleting_takes_two_clicks() {
        FxToolkit.run(() -> {
            var library = UserLibrary.empty().saveTag(new Tag("", "Perf", 0, ""));
            var id = library.tags().getFirst().id();
            var dialog = shown(library);

            FxToolkit.find(dialog, TextField.class, "tag-new-name").setText("Visual");
            FxToolkit.find(dialog, TextField.class, "tag-new-group").setText("Kind");
            FxToolkit.find(dialog, Button.class, "tag-add").fire();
            assertEquals("saveTag Tag[id=, name=Visual, color=1, group=Kind, hex=]", views.calls.getLast());

            var delete = FxToolkit.find(dialog, Button.class, "tag-delete-" + id);
            var before = views.calls.size();
            delete.fire();
            assertEquals(before, views.calls.size());
            delete.fire();
            assertEquals("deleteTag " + id, views.calls.getLast());
        });
    }

    @Test
    void the_fields_for_a_new_tag_stay_put_when_the_list_changes() {
        FxToolkit.run(() -> {
            var dialog = shown(UserLibrary.empty());
            var before = FxToolkit.find(dialog, TextField.class, "tag-new-name").getParent();
            var children = java.util.List.copyOf(dialog.getChildren());

            dialog.update(Views.MESSAGES, UserLibrary.empty().saveTag(new Tag("", "Perf", 0, "")));

            assertEquals(children, dialog.getChildren());
            assertEquals(before, FxToolkit.find(dialog, TextField.class, "tag-new-name").getParent());
        });
    }

    @Test
    void renaming_keeps_the_color_and_group() {
        FxToolkit.run(() -> {
            var library = UserLibrary.empty().saveTag(new Tag("", "Perf", 3, "Kind"));
            var id = library.tags().getFirst().id();
            var dialog = shown(library);

            var name = FxToolkit.find(dialog, TextField.class, "tag-name-" + id);
            name.setText("Speed");
            name.fireEvent(new javafx.event.ActionEvent());

            assertTrue(views.calls.getLast().equals("editTag " + id + " Speed null null"),
                    views.calls.toString());
        });
    }

    @Test
    void a_rename_keeps_the_place_of_whoever_moved_on() {
        FxToolkit.run(() -> {
            var library = new UserLibrary[] {
                    UserLibrary.empty().saveTag(new Tag("", "Alpha", 0, "")).saveTag(new Tag("", "Beta", 0, ""))};
            var id = library[0].tags().getFirst().id();
            var dialog = new TagsDialog[1];
            var actions = (ModpackActions) Proxy.newProxyInstance(ModpackActions.class.getClassLoader(),
                    new Class<?>[] {ModpackActions.class}, (proxy, method, args) -> {
                        if (method.getName().equals("editTag")) {
                            library[0] = library[0].editTag((String) args[0], (String) args[1], (Integer) args[2],
                                    (String) args[3]);
                            dialog[0].update(Views.MESSAGES, library[0]);
                        }
                        return null;
                    });
            dialog[0] = new TagsDialog(actions, () -> {});
            dialog[0].update(Views.MESSAGES, library[0]);
            new Scene(dialog[0], 600, 500);
            dialog[0].applyCss();
            dialog[0].layout();
            var name = FxToolkit.find(dialog[0], TextField.class, "tag-name-" + id);
            var group = FxToolkit.find(dialog[0], TextField.class, "tag-group-" + id);
            group.setText("half typed");
            group.requestFocus();

            name.setText("Zed");
            name.fireEvent(new javafx.event.ActionEvent());

            assertSame(group, FxToolkit.find(dialog[0], TextField.class, "tag-group-" + id));
            assertSame(group, dialog[0].getScene().getFocusOwner());
            assertEquals("half typed", group.getText());
            assertEquals("Zed", name.getText());
        });
    }

    @Test
    void a_taken_name_stays_to_be_corrected() {
        FxToolkit.run(() -> {
            var dialog = shown(UserLibrary.empty().saveTag(new Tag("", "Perf", 0, "")));
            var name = FxToolkit.find(dialog, TextField.class, "tag-new-name");
            name.setText("perf");

            FxToolkit.find(dialog, Button.class, "tag-add").fire();

            assertEquals("perf", name.getText());
        });
    }
}
