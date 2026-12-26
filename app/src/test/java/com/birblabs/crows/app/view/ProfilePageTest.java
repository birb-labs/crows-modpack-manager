package com.birblabs.crows.app.view;

import static com.birblabs.crows.account.ProfileField.BIO;
import static com.birblabs.crows.account.ProfileField.FIRST_NAME;
import static com.birblabs.crows.app.view.ProfilePage.Audience.FRIEND;
import static com.birblabs.crows.app.view.ProfilePage.Audience.PUBLIC;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.Map;
import javafx.scene.control.Button;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class ProfilePageTest {
    private static final String[] PUBLIC_BIO = {"\"avatar\":\"all\"", "\"avatar\":\"all\",\"bio\":\"all\""};

    private final Views views = new Views();

    @BeforeAll
    static void toolkit() {
        FxToolkit.require();
    }

    private ProfilePage page() {
        return new ProfilePage(views.view(Tab.PROFILE, Views.state(Views.signedIn(PUBLIC_BIO))),
                views.record(AccountActions.class));
    }

    @Test
    void others_only_get_what_was_shared_with_them() {
        var account = Views.account(PUBLIC_BIO);

        assertEquals(Map.of(BIO, "hi", FIRST_NAME, "Ana"), ProfilePage.shownTo(account, FRIEND));
        assertEquals(Map.of(BIO, "hi"), ProfilePage.shownTo(account, PUBLIC));
    }

    @Test
    void the_profile_is_only_shown_until_the_pencil_is_pressed() {
        FxToolkit.run(() -> {
            var page = page();
            assertThrows(AssertionError.class, () -> FxToolkit.find(page, TextField.class, "profile.pronouns"));

            FxToolkit.find(page, Button.class, "edit-profile").fire();

            FxToolkit.find(page, TextField.class, "profile.pronouns");
            for (var tab : List.of("DATA", "LOOKS", "PRIVACY", "SECURITY")) {
                FxToolkit.find(page, ToggleButton.class, "profile-tab-" + tab);
            }
            FxToolkit.find(page, Button.class, "save-profile").fire();
            assertEquals(List.of("saveProfile"), views.calls);
            assertEquals("true", views.drafts.get("profile.editing"));
        });
    }

    @Test
    void who_sees_each_field_and_the_security_have_their_own_tabs() {
        FxToolkit.run(() -> {
            views.drafts.set("profile.editing", "true");
            var page = page();

            FxToolkit.find(page, ToggleButton.class, "profile-tab-PRIVACY").fire();
            var everyone = FxToolkit.find(page, ToggleButton.class, "visibility-pronouns-ALL");
            assertEquals("", everyone.getText());
            assertEquals(Views.MESSAGES.get("visibility.all"), everyone.getAccessibleText());
            everyone.fire();
            assertEquals(List.of("setVisibility PRONOUNS ALL"), views.calls);

            FxToolkit.find(page, ToggleButton.class, "profile-tab-SECURITY").fire();
            assertEquals("", FxToolkit.find(page, Button.class, "sign-out").getText());

            FxToolkit.find(page, Button.class, "close-edit").fire();
            FxToolkit.find(page, Button.class, "edit-profile");
        });
    }
}
