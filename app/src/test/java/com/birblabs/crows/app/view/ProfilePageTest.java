package com.birblabs.crows.app.view;

import static com.birblabs.crows.account.ProfileField.BIO;
import static com.birblabs.crows.account.ProfileField.FIRST_NAME;
import static com.birblabs.crows.app.view.ProfilePage.Audience.FRIEND;
import static com.birblabs.crows.app.view.ProfilePage.Audience.PUBLIC;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.image.ImageView;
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
            assertThrows(AssertionError.class, () -> FxToolkit.find(page, ComboBox.class, "profile.pronouns"));

            FxToolkit.find(page, Button.class, "edit-profile").fire();

            FxToolkit.find(page, ComboBox.class, "profile.pronouns");
            for (var tab : List.of("DATA", "PRIVACY", "SECURITY")) {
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

    private static final String[] FULL = {
        "\"bio\":\"hi\",\"gender\":\"\",\"pronouns\":\"\",\"phone\":\"\"",
        "\"bio\":\"**hi**\",\"gender\":\"Xenogender: Catgender\",\"pronouns\":\"They/Them\",\"phone\":\"+55 11 91234-5678\"",
        "\"country\":\"BR\",\"state\":\"\"", "\"country\":\"BR\",\"state\":\"BR-SP\"",
        "\"avatar\":\"all\"", "\"avatar\":\"all\",\"bio\":\"all\",\"pronouns\":\"all\",\"gender\":\"all\","
                + "\"country\":\"all\",\"state\":\"all\",\"phone\":\"all\""};

    private ProfilePage full() {
        return new ProfilePage(views.view(Tab.PROFILE, Views.state(Views.signedIn(FULL))),
                views.record(AccountActions.class));
    }

    private ProfilePage editing() {
        views.drafts.set("profile.editing", "true");
        return full();
    }

    private static <T extends Node> T find(Node root, Class<T> type, String id) {
        return FxToolkit.find(root, type, id);
    }

    private static List<String> texts(Node root) {
        var found = new ArrayList<String>();
        if (root instanceof Label label) {
            found.add(label.getText());
        }
        if (root instanceof Parent parent) {
            parent.getChildrenUnmodifiable().forEach(child -> found.addAll(texts(child)));
        }
        return found;
    }

    @Test
    void the_photo_is_changed_by_clicking_it() {
        FxToolkit.run(() -> {
            var page = page();
            assertEquals(Views.MESSAGES.get("profile.photo.choose"),
                    find(page, Button.class, "change-photo").getAccessibleText());
            assertThrows(AssertionError.class, () -> find(page, Button.class, "remove-photo"));
        });
    }

    @Test
    void the_profile_is_grouped_by_category_with_the_location_beside_the_photo() {
        FxToolkit.run(() -> {
            var page = full();

            var location = find(page, Node.class, "profile-location");
            assertTrue(texts(location).containsAll(List.of("Brazil", "São Paulo")), texts(location).toString());
            assertNotNull(find(page, ImageView.class, "flag").getImage());
            assertSame(find(page, Button.class, "change-photo").getParent().getParent(), location.getParent());
            find(page, Node.class, "card-about");
            find(page, HtmlPane.class, "bio-view");
            var identity = texts(find(page, Node.class, "card-identity"));
            assertTrue(identity.containsAll(List.of("They/Them", "Xenogender: Catgender", "Ana")),
                    identity.toString());
            assertTrue(texts(find(page, Node.class, "card-contact")).contains("+55 11 91234-5678"));
        });
    }

    @Test
    void a_preset_is_kept_in_english_and_free_text_as_written() {
        FxToolkit.run(() -> {
            var pronouns = find(editing(), ComboBox.class, "profile.pronouns");
            assertTrue(pronouns.getItems().containsAll(List.of("He/Him", "Any/All", "None", "Xe/Xem")));

            pronouns.getEditor().setText("she/her");
            assertEquals("She/Her", views.drafts.get("profile.pronouns"));

            pronouns.getEditor().setText("qualquer");
            assertEquals("qualquer", views.drafts.get("profile.pronouns"));
        });
    }

    @Test
    void a_xenogender_can_be_named() {
        FxToolkit.run(() -> {
            var page = editing();
            var gender = find(page, ComboBox.class, "profile.gender");
            var named = find(page, ComboBox.class, "profile.xenogender");
            assertEquals("Catgender", named.getEditor().getText());
            assertTrue(named.getParent().isVisible());

            named.getEditor().setText("Voidgender");
            assertEquals("Xenogender: Voidgender", views.drafts.get("profile.gender"));

            gender.getEditor().setText("Woman");
            assertEquals("Woman", views.drafts.get("profile.gender"));
            assertFalse(named.getParent().isVisible());

            gender.getEditor().setText("Xenogender");
            assertEquals("Xenogender: Voidgender", views.drafts.get("profile.gender"));
        });
    }

    @Test
    @SuppressWarnings("unchecked")
    void the_state_and_the_phone_follow_the_country() {
        FxToolkit.run(() -> {
            var page = editing();
            var country = (ComboBox<String>) find(page, ComboBox.class, "profile.country");
            var states = (ComboBox<String>) find(page, ComboBox.class, "profile.state");
            assertEquals("BR-SP", states.getValue());

            country.setValue("PT");

            assertEquals("", views.drafts.get("profile.state", "BR-SP"));
            assertTrue(((ComboBox<String>) find(page, ComboBox.class, "profile.state")).getItems().contains("PT-11"));
            assertTrue(find(page, TextField.class, "profile.phone").getText().startsWith("+351"));

            country.setValue("VA");
            find(page, TextField.class, "profile.state");

            country.setValue("BR");
            assertEquals("BR-SP", find(page, ComboBox.class, "profile.state").getValue());
        });
    }

    @Test
    void the_phone_is_shaped_as_it_is_typed() {
        FxToolkit.run(() -> {
            var phone = find(editing(), TextField.class, "profile.phone");

            phone.clear();
            for (var digit : "11987654321".split("")) {
                phone.appendText(digit);
            }
            assertEquals("+55 11 98765-4321", phone.getText());
            assertEquals("+55 11 98765-4321", views.drafts.get("profile.phone"));

            phone.appendText("x");
            assertEquals("+55 11 98765-4321", phone.getText());

            phone.setText("+55 ");
            assertEquals("", views.drafts.get("profile.phone", "unset"));
        });
    }

    @Test
    void the_bio_is_previewed_while_it_is_written() {
        FxToolkit.run(() -> {
            var page = editing();
            var bio = find(page, TextArea.class, "profile.bio");
            find(page, HtmlPane.class, "bio-preview");

            bio.setText("x".repeat(4001));

            assertEquals("**hi**", bio.getText());
        });
    }
}
