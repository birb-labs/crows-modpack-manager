package com.birblabs.crows.app.view;

import static com.birblabs.crows.app.view.Views.MESSAGES;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.birblabs.crows.modpack.FileRef;
import com.birblabs.crows.modpack.InstallPlan;
import com.birblabs.crows.modpack.Loader;
import com.birblabs.crows.modpack.ModRecord;
import com.birblabs.crows.modpack.Project;
import com.birblabs.crows.modpack.ProjectVersion;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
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
                    List.of(), List.of(), List.of("x.jar"), List.of("Forged")), Optional.empty(), false);

            var shown = texts(dialog);
            assertTrue(shown.contains(MESSAGES.get("modpacks.unavailable", "Old")), shown);
            assertTrue(shown.contains(MESSAGES.get("modpacks.unrecognised", "x.jar")), shown);
            assertTrue(shown.contains(MESSAGES.get("modpacks.unchecked", "Forged")), shown);
        });
    }

    private static InstallPlan.Item item(String title, String loader) {
        var project = new Project(ModRecord.Source.MODRINTH, title, title, title, "", "", "", "", 0, 0, "", List.of(),
                List.of(), Map.of(), "", "", "");
        var version = new ProjectVersion(ModRecord.Source.MODRINTH, "1", title, "1", "1", "release",
                "2026-01-01T00:00:00Z", "", List.of(loader), List.of("1.20.1"), List.of(),
                new FileRef("", title + ".jar", "sha1", "", 1));
        return new InstallPlan.Item(InstallPlan.Action.INSTALL, project, version, Optional.empty());
    }

    @Test
    void aModMadeForAnotherLoaderIsWarnedAbout() {
        FxToolkit.run(() -> {
            var dialog = new InstallDialog(new Views().record(ModpackActions.class));
            var plan = new InstallPlan(List.of(item("Sodium", "fabric"), item("Jade", "forge")), List.of(), List.of(),
                    List.of(), List.of(), List.of(), List.of(), List.of());

            dialog.update(MESSAGES, Locale.US, plan, Optional.of(Loader.FORGE), false);

            var shown = texts(dialog);
            assertTrue(shown.contains(MESSAGES.get("modpacks.foreign_loader", "Sodium (Fabric)")), shown);
        });
    }
}
