package com.birblabs.crows.app.view;

import static com.birblabs.crows.app.view.Views.MESSAGES;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.birblabs.crows.modpack.InstallPlan;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Label;
import javafx.scene.control.Labeled;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class InstallDialogTest {
    @BeforeAll
    static void toolkit() {
        FxToolkit.require();
    }

    private static String texts(Node node) {
        var own = node instanceof Labeled labeled ? labeled.getText() : "";
        return node instanceof Parent parent && !(node instanceof Label)
                ? own + parent.getChildrenUnmodifiable().stream().map(InstallDialogTest::texts)
                        .collect(Collectors.joining("\n", "\n", ""))
                : own;
    }

    @Test
    void whatCouldNotBeBroughtIsToldApartFromWhatHasNoVersion() {
        FxToolkit.run(() -> {
            var dialog = new InstallDialog(new Views().record(ModpackActions.class));

            dialog.update(MESSAGES, Locale.US, new InstallPlan(List.of(), List.of(), List.of(), List.of("Old"),
                    List.of(), List.of(), List.of("x.jar"), List.of("Forged")), false);

            var shown = texts(dialog);
            assertTrue(shown.contains(MESSAGES.get("modpacks.unavailable", "Old")), shown);
            assertTrue(shown.contains(MESSAGES.get("modpacks.unrecognised", "x.jar")), shown);
            assertTrue(shown.contains(MESSAGES.get("modpacks.unchecked", "Forged")), shown);
        });
    }
}
