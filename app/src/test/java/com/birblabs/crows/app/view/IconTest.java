package com.birblabs.crows.app.view;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.atomic.AtomicInteger;
import javafx.scene.control.Button;
import javafx.scene.layout.Region;
import javafx.util.Duration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class IconTest {
    @BeforeAll
    static void toolkit() {
        FxToolkit.require();
    }

    @Test
    void every_icon_is_drawn_inside_its_box() {
        FxToolkit.run(() -> {
            for (var icon : Icon.values()) {
                var box = (Region) icon.node(18);
                box.autosize();
                box.layout();
                assertEquals(18, box.getWidth(), icon.name());
                var drawing = box.getChildrenUnmodifiable().getFirst().getBoundsInParent();
                assertTrue(drawing.getWidth() > 6, icon.name() + " is empty");
                assertTrue(drawing.getMinX() >= -1 && drawing.getMaxX() <= 19, icon.name() + " " + drawing);
                assertTrue(drawing.getMinY() >= -1 && drawing.getMaxY() <= 19, icon.name() + " " + drawing);
            }
        });
    }

    @Test
    void an_icon_button_names_itself_in_a_late_tooltip() {
        FxToolkit.run(() -> {
            var button = Ui.icon("remove", Icon.TRASH, "Remover", "ghost", false, () -> {});
            assertEquals("remove", button.getId());
            assertEquals("Remover", button.getAccessibleText());
            assertEquals("Remover", button.getTooltip().getText());
            assertEquals(Duration.seconds(1.5), button.getTooltip().getShowDelay());
            assertEquals("", button.getText());
        });
    }

    @Test
    void a_destructive_icon_acts_only_on_the_second_click() {
        FxToolkit.run(() -> {
            var runs = new AtomicInteger();
            Button button = Ui.confirmedIcon("remove", Icon.TRASH, "Remover", "Confirmar", false,
                    runs::incrementAndGet);
            button.fire();
            assertEquals(0, runs.get());
            assertEquals("Confirmar", button.getText());
            assertTrue(button.getStyleClass().contains("confirming"));
            button.fire();
            assertEquals(1, runs.get());
        });
    }
}
