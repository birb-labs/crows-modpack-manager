package com.birblabs.crows.app.view;

import static com.birblabs.crows.account.Role.ADMIN;
import static com.birblabs.crows.account.Role.EDITOR;
import static com.birblabs.crows.account.Role.MEMBER;
import static com.birblabs.crows.account.Role.ROOT;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.birblabs.crows.account.AdminUser;
import com.birblabs.crows.account.AdminUsers;
import com.birblabs.crows.account.Friends;
import com.birblabs.crows.account.Person;
import com.birblabs.crows.account.Role;
import com.birblabs.crows.account.Session;
import java.util.ArrayList;
import java.util.List;
import javafx.scene.control.Label;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class AccountScreensTest {
    private final Views views = new Views();

    @BeforeAll
    static void toolkit() {
        FxToolkit.require();
    }

    private static AdminUser user(String id, String name, Role role) {
        return new AdminUser(id, name, name + "@example.com", role, false, false, null);
    }

    private AccountState with(Friends friends, AdminUsers users) {
        var base = Views.state(Views.signedIn());
        return new AccountState(base.session(), base.server(), false, null, false, null, friends, null, null, users,
                null, null, List.of(), List.of(), null, java.util.Map.of(), false);
    }

    private static List<String> ids(Node root) {
        var found = new ArrayList<String>();
        collect(root, found);
        return found;
    }

    private static void collect(Node node, List<String> into) {
        if (node.getId() != null) {
            into.add(node.getId());
        }
        if (node instanceof Parent parent) {
            parent.getChildrenUnmodifiable().forEach(child -> collect(child, into));
        }
    }

    @Test
    void the_session_user_comes_first_then_by_role_and_name() {
        var users = List.of(user("1", "zed", MEMBER), user("2", "Bia", MEMBER), user("3", "edu", EDITOR),
                user("4", "ana", ADMIN), user("5", "root", ROOT), user("6", "me", MEMBER), user("7", "carl", MEMBER));

        var names = UsersPage.ordered(users, "6").stream().map(AdminUser::username).toList();

        assertEquals(List.of("me", "root", "ana", "edu", "Bia", "carl", "zed"), names);
    }

    @Test
    void users_has_registration_and_people_apart() {
        FxToolkit.run(() -> {
            var account = with(null, new AdminUsers(List.of(user("9", "bia", MEMBER)), true, false));
            var page = new UsersPage(views.view(Tab.USERS, account), views.record(AccountActions.class));
            assertTrue(ids(page).contains("registration"));
            assertThrows(AssertionError.class, () -> FxToolkit.find(page, Button.class, "delete-9"));

            FxToolkit.find(page, ToggleButton.class, "users-tab-PEOPLE").fire();

            assertEquals("", FxToolkit.find(page, Button.class, "delete-9").getText());
            assertTrue(ids(page).contains("create-user"));
            assertEquals("PEOPLE", views.drafts.get("users-tab"));
        });
    }

    @Test
    void the_chosen_tab_survives_a_redraw() {
        FxToolkit.run(() -> {
            views.drafts.set("users-tab", "PEOPLE");

            var page = new UsersPage(views.view(Tab.USERS, with(null, new AdminUsers(List.of(), false, false))),
                    views.record(AccountActions.class));

            assertTrue(ids(page).contains("create-user"));
            assertTrue(FxToolkit.find(page, ToggleButton.class, "users-tab-PEOPLE").isSelected());
        });
    }

    @Test
    void adding_friends_comes_before_the_requests_and_buttons_are_icons() {
        FxToolkit.run(() -> {
            var friends = new Friends(List.of(new Person("f", "fred", MEMBER, null)), List.of(),
                    List.of(new Person("o", "olga", MEMBER, null)));

            var side = FriendsPage.side(views.view(Tab.FRIENDS, with(friends, null)),
                    views.record(AccountActions.class));
            var list = new FriendsPage(views.view(Tab.FRIENDS, with(friends, null)),
                    views.record(AccountActions.class));

            var ids = ids(side);
            assertTrue(ids.indexOf("friends.search") < ids.indexOf("cancel-o"), ids.toString());
            var cancel = FxToolkit.find(side, Button.class, "cancel-o");
            assertEquals("", cancel.getText());
            assertEquals(Views.MESSAGES.get("friends.cancel"), cancel.getAccessibleText());

            var remove = FxToolkit.find(list, Button.class, "remove-f");
            remove.fire();
            assertEquals(List.of(), views.calls);
            remove.fire();
            assertEquals(List.of("removeFriend f"), views.calls);
        });
    }

    @Test
    void settings_are_split_by_subject() {
        FxToolkit.run(() -> {
            var page = new SettingsPage(views.view(Tab.SETTINGS, Views.state(Views.signedIn())),
                    views.record(ViewActions.class), views.record(AccountActions.class));

            var light = FxToolkit.find(page, ToggleButton.class, "theme-LIGHT");
            assertEquals("", light.getText());
            assertEquals(Views.MESSAGES.get("theme.light"), light.getAccessibleText());
            assertTrue(ids(page).contains("language-EN_US"));
            assertTrue(!ids(page).contains("notifications"));

            FxToolkit.find(page, ToggleButton.class, "settings-tab-GENERAL").fire();
            assertTrue(ids(page).contains("notifications") && ids(page).contains("server"));
            FxToolkit.find(page, ToggleButton.class, "settings-tab-UPDATES").fire();
            assertTrue(ids(page).contains("channel-STABLE") && ids(page).contains("check-now"));
            FxToolkit.find(page, ToggleButton.class, "settings-tab-CONTENT").fire();
            var curseforge = FxToolkit.find(page, ToggleButton.class, "provider-CURSEFORGE");
            assertEquals("", curseforge.getText());
            assertEquals("CurseForge", curseforge.getAccessibleText());
        });
    }

    private static final String[] UNSECURED = {
        "\"totp\":true", "\"totp\":false,\"mfaRequired\":true",
        "{\"id\":\"p1\",\"name\":\"Laptop\",\"createdAt\":1,\"lastUsedAt\":null}", ""};

    @Test
    void only_play_and_settings_stay_open_until_two_steps_are_set_up() {
        var held = Views.state(Views.signedIn(UNSECURED));
        for (var tab : Tab.values()) {
            assertEquals(tab != Tab.HOME && tab != Tab.SETTINGS, MainView.gated(held, tab), tab.name());
            assertTrue(!MainView.gated(Views.state(Views.signedIn()), tab));
            assertTrue(!MainView.gated(Views.state(new Session.Guest()), tab));
        }
    }

    @Test
    void the_setup_screen_offers_only_what_the_server_still_allows() {
        FxToolkit.run(() -> {
            var page = new EnrollPage(views.view(Tab.FRIENDS, Views.state(Views.signedIn(UNSECURED))),
                    views.record(AccountActions.class));

            var ids = ids(page);
            assertTrue(ids.containsAll(List.of("open-mfa", "open-passkeys", "sign-out", "delete")), ids.toString());
            assertTrue(!ids.contains("open-username") && !ids.contains("open-sessions"), ids.toString());
        });
    }

    @Test
    void requiring_two_steps_is_offered_only_to_whoever_has_it() {
        FxToolkit.run(() -> {
            var users = new AdminUsers(List.of(), false, false);
            var secured = new UsersPage(views.view(Tab.USERS, with(null, users)), views.record(AccountActions.class));
            assertTrue(!FxToolkit.find(secured, ToggleSwitch.class, "require-mfa").isDisabled());

            var base = Views.state(Views.signedIn(UNSECURED));
            var bare = new AccountState(base.session(), base.server(), false, null, false, null, null, null, null,
                    users, null, null, List.of(), List.of(), null, java.util.Map.of(), true);
            var page = new UsersPage(views.view(Tab.USERS, bare), views.record(AccountActions.class));
            assertTrue(FxToolkit.find(page, ToggleSwitch.class, "require-mfa").isDisabled());
        });
    }

    @Test
    void the_setup_screen_says_why_it_is_off_without_internet() {
        FxToolkit.run(() -> {
            var offline = Views.state(new Session.SignedIn(Views.account(UNSECURED), true));
            var page = new EnrollPage(views.view(Tab.FRIENDS, offline), views.record(AccountActions.class));

            assertEquals(Views.MESSAGES.get("enroll.offline"),
                    FxToolkit.find(page, Label.class, "enroll-offline").getText());
        });
    }
}
