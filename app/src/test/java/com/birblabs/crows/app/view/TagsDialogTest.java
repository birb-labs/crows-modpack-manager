package com.birblabs.crows.app.view;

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
            assertEquals("saveTag Tag[id=, name=Visual, color=1, group=Kind]", views.calls.getLast());

            var delete = FxToolkit.find(dialog, Button.class, "tag-delete-" + id);
            var before = views.calls.size();
            delete.fire();
            assertEquals(before, views.calls.size());
            delete.fire();
            assertEquals("deleteTag " + id, views.calls.getLast());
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

            assertTrue(views.calls.getLast().equals("saveTag Tag[id=" + id + ", name=Speed, color=3, group=Kind]"),
                    views.calls.toString());
        });
    }
}
