package com.birblabs.crows.app.view;

import static com.birblabs.crows.app.view.Tab.FRIENDS;
import static com.birblabs.crows.app.view.Tab.HOME;
import static com.birblabs.crows.app.view.Tab.MODPACKS;
import static com.birblabs.crows.app.view.Tab.PROFILE;
import static com.birblabs.crows.app.view.Tab.SETTINGS;
import static com.birblabs.crows.app.view.Tab.USERS;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.birblabs.crows.account.Session;
import com.birblabs.crows.app.UiPrefs;
import java.util.List;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class SidebarTest {
    private final Views views = new Views();

    @BeforeAll
    static void toolkit() {
        FxToolkit.require();
    }

    private Sidebar sidebar(Session session, UiPrefs prefs) {
        return new Sidebar(views.view(HOME, Views.state(session), prefs), views.record(ViewActions.class),
                views.record(AccountActions.class));
    }

    @Test
    void profile_and_settings_sit_at_the_bottom() {
        var all = List.of(HOME, MODPACKS, FRIENDS, PROFILE, USERS, SETTINGS);

        assertEquals(List.of(HOME, MODPACKS, FRIENDS, USERS), Sidebar.top(all));
        assertEquals(List.of(PROFILE, SETTINGS), Sidebar.bottom(all));
    }

    @Test
    void the_toggle_hands_over_the_opposite_preference() {
        FxToolkit.run(() -> {
            var menu = sidebar(Views.signedIn(), UiPrefs.defaults());

            FxToolkit.find(menu, Button.class, "nav-toggle").fire();

            assertEquals("prefs " + UiPrefs.defaults().withSidebar(false), views.calls.getFirst());
        });
    }

    @Test
    void the_open_menu_names_its_items_and_the_closed_one_only_on_hover() {
        FxToolkit.run(() -> {
            var open = FxToolkit.find(sidebar(Views.signedIn(), UiPrefs.defaults()), Button.class, "nav-MODPACKS");
            var closed = FxToolkit.find(sidebar(Views.signedIn(), UiPrefs.defaults().withSidebar(false)),
                    Button.class, "nav-MODPACKS");

            assertEquals("Modpacks", open.getText());
            assertEquals("", closed.getText());
            assertEquals("Modpacks", closed.getTooltip().getText());
            assertEquals("Modpacks", closed.getAccessibleText());
        });
    }

    @Test
    void pending_requests_are_counted_on_friends() {
        FxToolkit.run(() -> {
            var menu = sidebar(Views.signedIn(), UiPrefs.defaults());

            var count = FxToolkit.find(FxToolkit.find(menu, Button.class, "nav-FRIENDS").getGraphic(), Label.class,
                    "nav-pending");

            assertEquals("2", count.getText());
        });
    }

    @Test
    void a_guest_can_sign_in_from_the_menu() {
        FxToolkit.run(() -> {
            var menu = sidebar(new Session.Guest(), UiPrefs.defaults());

            FxToolkit.find(menu, Button.class, "header-sign-in").fire();

            assertTrue(views.calls.getFirst().startsWith("signIn "));
        });
    }
}
