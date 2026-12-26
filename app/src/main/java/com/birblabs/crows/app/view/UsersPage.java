package com.birblabs.crows.app.view;

import com.birblabs.crows.account.AdminUser;
import com.birblabs.crows.account.Role;
import com.birblabs.crows.account.Session;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import javafx.scene.control.Button;
import javafx.scene.control.TextField;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

final class UsersPage extends VBox {
    private static final List<Role> ASSIGNABLE = List.of(Role.ADMIN, Role.EDITOR, Role.MEMBER);

    private final ViewState state;
    private final AccountActions actions;

    private enum Section {
        ACCOUNT_SETTINGS, PEOPLE
    }

    UsersPage(ViewState state, AccountActions actions) {
        this.state = state;
        this.actions = actions;
        getChildren().add(Ui.label(state.upper("nav.users"), "heading"));
        getChildren().add(new Tabs<>("users-tab", List.of(Section.values()), state.drafts(),
                section -> state.messages().get(section == Section.PEOPLE ? "users.tab.people" : "users.tab.account"),
                section -> section == Section.PEOPLE ? people() : registration()));
    }

    static List<AdminUser> ordered(List<AdminUser> users, String selfId) {
        return users.stream()
                .sorted(Comparator.comparing((AdminUser user) -> !user.id().equals(selfId))
                        .thenComparing(AdminUser::role)
                        .thenComparing(AdminUser::username, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    private VBox registration() {
        var box = new VBox();
        var users = state.account().users();
        if (users != null) {
            var open = new ToggleSwitch("registration", state.messages().get("users.open"), users.registrationOpen(),
                    actions::setRegistration);
            open.setDisable(state.account().busy());
            box.getChildren().add(Ui.line(
                    Ui.titled(state.messages().get("users.open"), state.messages().get("users.open.hint")), Ui.wrap(open)));
            var own = ((Session.SignedIn) state.account().session()).account();
            var secured = own.totp() || !own.passkeys().isEmpty();
            var required = new ToggleSwitch("require-mfa", state.messages().get("users.mfaRequired"),
                    users.requireMfa(), actions::setRequireMfa);
            required.setDisable(state.account().busy() || !secured && !users.requireMfa());
            box.getChildren().add(Ui.line(Ui.titled(state.messages().get("users.mfaRequired"),
                    state.messages().get("users.mfaRequired.hint")), Ui.wrap(required)));
        }
        return box;
    }

    private HBox people() {
        var list = new VBox();
        var users = state.account().users();
        if (users != null) {
            var self = ((Session.SignedIn) state.account().session()).account().id();
            ordered(users.users(), self).forEach(user -> list.getChildren().add(row(user)));
        }
        var added = newUser();
        for (var column : List.of(list, added)) {
            column.setPrefWidth(1);
            HBox.setHgrow(column, Priority.ALWAYS);
        }
        return new HBox(20, list, added);
    }

    private VBox newUser() {
        var busy = state.account().busy();
        var username = Ui.field("users.username", state.drafts(), state.messages().get("security.username"));
        var email = Ui.field("users.email", state.drafts(), state.messages().get("security.email"));
        email.setOnAction(event -> actions.createUser());
        var role = Role.valueOf(state.drafts().get("users.role", Role.MEMBER.key()).toUpperCase(Locale.ROOT));
        var box = new VBox(8, Ui.label(state.upper("users.new"), "heading"), username, email,
                roles(state, "new-role", role, chosen -> state.drafts().set("users.role", chosen.key())),
                Ui.button("create-user", state.upper("users.create"), "primary", busy, actions::createUser));
        var link = state.account().createdLink();
        if (link != null) {
            var field = new TextField(link);
            field.setId("created-link");
            field.setEditable(false);
            HBox.setHgrow(field, Priority.ALWAYS);
            var notice = Ui.notice(state.messages().get(link.contains("/invite#") ? "users.link.invite" : "users.link.reset"));
            notice.getChildren().add(new HBox(8, field, Ui.icon("copy-link", Icon.COPY,
                    state.messages().get("security.copy"), "ghost", false, () -> Ui.copy(link))));
            box.getChildren().add(notice);
        }
        return box;
    }

    private VBox row(AdminUser user) {
        var self = ((Session.SignedIn) state.account().session()).account().id().equals(user.id());
        var details = state.messages().get("role." + user.role().key()) + ", " + status(user);
        var name = self ? user.username() + " (" + state.messages().get("users.you") + ")" : user.username();
        var row = new VBox(8, Ui.titled(name, details + "\n" + user.email()));
        row.getStyleClass().add("row");
        if (self || user.role() == Role.ROOT) {
            return row;
        }
        var buttons = new FlowPane(8, 8);
        var panel = "role-" + user.id();
        if (user.pending()) {
            buttons.getChildren().add(button("link-" + user.id(), Icon.LINK, "users.newLink",
                    () -> actions.userLink(user.id())));
        } else {
            buttons.getChildren().addAll(
                    button("open-" + panel, Icon.ROLE, "users.role", () -> actions.openPanel(panel)),
                    button("link-" + user.id(), Icon.LINK, "users.reset", () -> actions.userLink(user.id())),
                    confirmed("mfa-" + user.id(), Icon.KEY, "users.mfa", () -> actions.resetMfa(user.id())),
                    button("disable-" + user.id(), user.disabled() ? Icon.CHECK : Icon.BAN,
                            user.disabled() ? "users.enable" : "users.disable",
                            () -> actions.setDisabled(user.id(), !user.disabled())));
        }
        buttons.getChildren().add(confirmed("delete-" + user.id(), Icon.TRASH, "users.delete",
                () -> actions.deleteUser(user.id())));
        row.getChildren().add(buttons);
        if (panel.equals(state.account().openPanel())) {
            row.getChildren().add(roles(state, panel, user.role(), role -> actions.setRole(user.id(), role)));
        }
        return row;
    }

    private String status(AdminUser user) {
        if (user.disabled()) {
            return state.messages().get("users.status.disabled");
        }
        if (user.pending()) {
            return state.messages().get("users.status.pending");
        }
        var active = state.messages().get("users.status.active");
        if (user.lastLoginAt() == null) {
            return active;
        }
        var date = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(state.settings().language().locale())
                .withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(user.lastLoginAt()));
        return active + ", " + state.messages().get("users.lastLogin", date);
    }

    private static SegmentedControl<Role> roles(ViewState state, String id, Role selected,
            Consumer<Role> onSelect) {
        var control = new SegmentedControl<>(id, ASSIGNABLE, selected,
                role -> state.messages().get("role." + role.key()), onSelect);
        control.setDisable(state.account().busy());
        return control;
    }

    private Button button(String id, Icon icon, String key, Runnable action) {
        return Ui.icon(id, icon, state.messages().get(key), "ghost", state.account().busy(), action);
    }

    private Button confirmed(String id, Icon icon, String key, Runnable action) {
        return Ui.confirmedIcon(id, icon, state.messages().get(key), state.upper("users.confirm"),
                state.account().busy(), action);
    }
}
