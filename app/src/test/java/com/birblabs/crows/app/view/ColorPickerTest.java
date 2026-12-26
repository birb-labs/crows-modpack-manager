package com.birblabs.crows.app.view;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import javafx.event.EventType;
import javafx.geometry.Point2D;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.input.Clipboard;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.Pane;
import javafx.scene.layout.VBox;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class ColorPickerTest {
    private final ColorStore store = ColorStore.inMemory();
    private final List<String> calls = new ArrayList<>();

    @BeforeAll
    static void toolkit() {
        FxToolkit.require();
    }

    private ColorPicker picker(String initial) {
        var picker = new ColorPicker(Views.MESSAGES, initial, store, calls::add, () -> calls.add("cancelled"));
        new Scene(new VBox(picker), 1000, 600);
        picker.getScene().getRoot().applyCss();
        picker.getScene().getRoot().layout();
        return picker;
    }

    private static TextField field(ColorPicker picker, String id) {
        return FxToolkit.find(picker, TextField.class, id);
    }

    private static void type(ColorPicker picker, String id, String text) {
        var field = field(picker, id);
        field.setText(text);
        field.fireEvent(new javafx.event.ActionEvent());
    }

    private static void press(ColorPicker picker, String id) {
        FxToolkit.find(picker, javafx.scene.control.ButtonBase.class, id).fire();
    }

    @Test
    void opensOnTheColorItWasGivenAndAppliesIt() {
        FxToolkit.run(() -> {
            var picker = picker("#246C60");

            assertEquals("#246C60", field(picker, "color-hex").getText());
            press(picker, "color-apply");

            assertEquals(List.of("#246C60"), calls);
            assertEquals(List.of("#246C60"), store.load().recent());
        });
    }

    @Test
    void aTypedColorBecomesTheOneAppliedAndWrongOnesAreRefused() {
        FxToolkit.run(() -> {
            var picker = picker("#246C60");

            type(picker, "color-hex", "nonsense");
            assertEquals("#246C60", field(picker, "color-hex").getText());
            type(picker, "color-hex", "a33643");
            press(picker, "color-apply");

            assertEquals(List.of("#A33643"), calls);
        });
    }

    @Test
    void theChannelsShowAndChangeTheColor() {
        FxToolkit.run(() -> {
            var picker = picker("#FF0000");

            assertEquals("255", field(picker, "color-field-0").getText());
            type(picker, "color-field-1", "128");
            assertEquals("#FF8000", field(picker, "color-hex").getText());

            press(picker, "color-tab-CMYK");
            assertEquals("50%", field(picker, "color-field-1").getText());
            assertTrue(field(picker, "color-field-3").isManaged());
            press(picker, "color-copy");
            assertEquals("0%, 50%, 100%, 0%", Clipboard.getSystemClipboard().getString());

            press(picker, "color-tab-HSL");
            assertEquals("30°", field(picker, "color-field-0").getText());
            assertTrue(!field(picker, "color-field-3").isManaged());

            press(picker, "color-fine");
            assertTrue(!field(picker, "color-hex").getParent().isManaged());
        });
    }

    @Test
    void aModeAddsColorsAndAnyOfThemCanBeApplied() {
        FxToolkit.run(() -> {
            var picker = picker("#FF0000");
            assertThrows(AssertionError.class, () -> FxToolkit.find(picker, Button.class, "color-swatch-palette-1-0"));

            press(picker, "color-mode-TETRAD");
            picker.getScene().getRoot().applyCss();
            var second = FxToolkit.find(picker, Button.class, "color-swatch-palette-1-0");
            var hex = second.getAccessibleText();
            second.fire();
            press(picker, "color-apply");

            assertEquals(List.of(hex), calls);
            assertTrue(FxToolkit.find(picker, ToggleButton.class, "color-mode-TETRAD").isSelected());
        });
    }

    @Test
    void aHandleCanBeDraggedAroundTheWheel() {
        FxToolkit.run(() -> {
            var picker = picker("#FF0000");
            var wheel = (Pane) picker.lookup("#color-wheel");
            var center = wheel.getWidth() / 2;
            var from = wheel.localToScene(center, center - 129);
            var to = wheel.localToScene(center + 129, center);
            // As with a real pointer, the drag goes on reaching whatever was pressed.
            var pressed = topAt(wheel, wheel.localToScene(center, center - 129));

            pressed.fireEvent(mouse(MouseEvent.MOUSE_PRESSED, from));
            pressed.fireEvent(mouse(MouseEvent.MOUSE_DRAGGED, to));

            assertEquals("90°", field(picker, "color-hue").getText());
        });
    }

    private static Node topAt(Parent parent, Point2D scene) {
        var children = parent.getChildrenUnmodifiable();
        for (var i = children.size() - 1; i >= 0; i--) {
            var child = children.get(i);
            if (child.isVisible() && !child.isMouseTransparent() && child.contains(child.sceneToLocal(scene))) {
                return child instanceof Parent inner ? topAt(inner, scene) : child;
            }
        }
        return parent;
    }

    private static MouseEvent mouse(EventType<MouseEvent> type, Point2D at) {
        return new MouseEvent(type, at.getX(), at.getY(), at.getX(), at.getY(), MouseButton.PRIMARY, 1, false, false,
                false, false, true, false, false, false, false, false, null);
    }

    @Test
    void distanceAndHueAreTypedAndTheOppositeTurnsHalfway() {
        FxToolkit.run(() -> {
            var picker = picker("#FF0000");
            press(picker, "color-mode-ADJACENT");

            type(picker, "color-dist", "45");
            type(picker, "color-hue", "100°");
            assertEquals("45°", field(picker, "color-dist").getText());
            assertEquals("100°", field(picker, "color-hue").getText());
            press(picker, "color-opposite");

            assertEquals("280°", field(picker, "color-hue").getText());
        });
    }

    @Test
    void passingThroughTheDistanceAndHueFieldsKeepsTheColor() {
        FxToolkit.run(() -> {
            var picker = picker("#1F66B1");

            type(picker, "color-hue", field(picker, "color-hue").getText());
            type(picker, "color-dist", field(picker, "color-dist").getText());

            assertEquals("#1F66B1", field(picker, "color-hex").getText());
        });
    }

    @Test
    void savedColorsAreAddedUsedAndRemoved() {
        FxToolkit.run(() -> {
            var picker = picker("#123456");

            press(picker, "color-save");
            var added = store.load().saved().size() - 1;
            assertEquals("#123456", store.load().saved().get(added));
            type(picker, "color-hex", "#FFFFFF");
            press(picker, "color-swatch-saved-" + added);
            assertEquals("#123456", field(picker, "color-hex").getText());

            var swatch = FxToolkit.find(picker, Button.class, "color-swatch-saved-" + added);
            swatch.getContextMenu().getItems().getFirst().fire();
            assertEquals(added, store.load().saved().size());

            press(picker, "color-cancel");
            assertEquals(List.of("cancelled"), calls);
        });
    }
}
