package com.birblabs.crows.app.view;

import com.birblabs.crows.account.Account;
import com.birblabs.crows.account.Session;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.stream.Collectors;
import javafx.scene.Node;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

final class SecurityCard extends VBox {
    private final ViewState state;
    private final AccountActions actions;
    private final Account account;
    private final boolean offline;

    SecurityCard(ViewState state, AccountActions actions) {
        this(state, actions, false);
    }

    /** While two-step verification has to be set up, the rest is refused by the server and left out. */
    SecurityCard(ViewState state, AccountActions actions, boolean enrolling) {
        var signedIn = (Session.SignedIn) state.account().session();
        this.state = state;
        this.actions = actions;
        this.account = signedIn.account();
        this.offline = signedIn.offline();
        if (!enrolling) {
            section("username", "security.username", account.username(), Icon.PENCIL, "security.change",
                    this::username);
            section("email", "security.email", account.email(), Icon.PENCIL, "security.change", this::email);
            var changed = account.passwordChangedAt() == 0 ? null
                    : text("security.password.changed", date(account.passwordChangedAt()));
            section("password", "security.password", changed, Icon.PENCIL, "security.change", this::password);
        }
        var mfa = text(mfaHint(account), account.recoveryCodesLeft());
        section("mfa", "security.mfa", mfa, Icon.GEAR, "security.manage", this::twoSteps);
        var names = account.passkeys().stream().map(Account.Passkey::name).collect(Collectors.joining(", "));
        section("passkeys", "security.passkeys", names.isEmpty() ? text("security.passkeys.none") : names, Icon.GEAR,
                "security.manage", this::passkeys);
        if (!enrolling) {
            section("sessions", "security.sessions", null, Icon.EYE, "security.sessions.view", this::sessions);
        }

        var signOut = icon("sign-out", Icon.SIGN_OUT, "security.signOut", actions::signOut);
        var row = new HBox(8, signOut);
        row.getStyleClass().add("row");
        if (!account.role().key().equals("root")) {
            var delete = Ui.icon("delete", Icon.TRASH, text("security.delete"), "danger", false,
                    () -> actions.openPanel("delete"));
            delete.setDisable(offline || state.account().busy());
            row.getChildren().add(delete);
        }
        getChildren().add(row);
        if (open("delete")) {
            getChildren().add(delete());
        }
    }

    static String mfaHint(Account account) {
        if (account.totp()) {
            return "security.mfa.on";
        }
        return account.passkeys().isEmpty() ? "security.mfa.off" : "security.mfa.passkey";
    }

    private interface Panel {
        VBox build();
    }

    private void section(String id, String title, String hint, Icon icon, String action, Panel panel) {
        var toggle = icon("open-" + id, open(id) ? Icon.X : icon, open(id) ? "security.close" : action,
                () -> actions.openPanel(id));
        toggle.setDisable(offline);
        getChildren().add(Ui.line(Ui.titled(text(title), hint), toggle));
        if (open(id)) {
            getChildren().add(panel.build());
        }
    }

    private VBox username() {
        return box(field("username.new", "security.username.new"), password("username.password"),
                save("save-username", actions::changeUsername));
    }

    private VBox email() {
        return box(field("email.new", "security.email.new"), password("email.password"), save("save-email", actions::changeEmail));
    }

    private VBox password() {
        return box(password("password.current"), secret("password.new", "security.password.new"),
                secret("password.confirm", "security.password.confirm"), save("save-password", actions::changePassword));
    }

    private VBox twoSteps() {
        var panel = box();
        var totp = state.account().totp();
        var codes = state.account().recoveryCodes();
        if (!codes.isEmpty()) {
            var list = String.join("\n", codes);
            var area = new TextArea(list);
            area.setId("recovery-codes");
            area.setEditable(false);
            area.setPrefRowCount(codes.size());
            panel.getChildren().addAll(Ui.label(text("security.mfa.saveCodes")), area,
                    icon("copy-codes", Icon.COPY, "security.copy", () -> Ui.copy(list)));
        }
        if (totp != null) {
            var secret = new TextField(totp.secret());
            secret.setId("totp-secret");
            secret.setEditable(false);
            var code = field("totp.code", "security.mfa.code");
            code.setOnAction(event -> actions.confirmTotp());
            panel.getChildren().addAll(Ui.label(text("security.mfa.scan"), "muted"), new QrCode(totp.uri(), 200), secret, code,
                    button("confirm-totp", "security.mfa.confirm", "primary", actions::confirmTotp));
            return panel;
        }
        panel.getChildren().add(password("mfa.password"));
        var buttons = new HBox(8);
        buttons.getChildren().add(account.totp()
                ? button("disable-totp", "security.mfa.disable", "ghost", actions::disableTotp)
                : button("enable-totp", "security.mfa.enable", "primary", actions::startTotp));
        if (account.totp() || !account.passkeys().isEmpty()) {
            buttons.getChildren().add(button("new-codes", "security.mfa.recovery", "ghost", actions::newRecoveryCodes));
        }
        panel.getChildren().add(buttons);
        return panel;
    }

    private VBox passkeys() {
        var panel = box(Ui.label(text("security.passkeys.hint"), "muted"), password("passkeys.password"));
        for (var passkey : account.passkeys()) {
            panel.getChildren().add(Ui.line(Ui.label(passkey.name()),
                    icon("remove-" + passkey.id(), Icon.TRASH, "security.passkeys.remove",
                            () -> actions.removePasskey(passkey.id()))));
        }
        panel.getChildren().add(new HBox(8, button("add-passkey", "security.passkeys.add", "primary", actions::addPasskey),
                icon("refresh-passkeys", Icon.REFRESH, "security.passkeys.refresh", actions::reload)));
        return panel;
    }

    private VBox sessions() {
        var panel = box();
        for (var session : state.account().sessions()) {
            var used = session.current() ? text("security.sessions.current")
                    : text("security.sessions.lastUsed", time(session.lastUsedAt()));
            var title = Ui.titled(session.device(), used);
            panel.getChildren().add(session.current() ? title
                    : Ui.line(title, icon("end-" + session.id(), Icon.X, "security.sessions.end",
                            () -> actions.endSession(session.id()))));
        }
        return panel;
    }

    private VBox delete() {
        var confirm = button("confirm-delete", "security.delete.confirm", "danger", actions::deleteAccount);
        confirm.setVisible(false);
        confirm.managedProperty().bind(confirm.visibleProperty());
        var first = button("arm-delete", "security.delete", "danger", () -> confirm.setVisible(true));
        return box(Ui.label(text("security.delete.warning")), password("delete.password"), new HBox(8, first, confirm));
    }

    private boolean open(String panel) {
        return panel.equals(state.account().openPanel());
    }

    private String text(String key, Object... args) {
        return state.messages().get(key, args);
    }

    private String date(long millis) {
        return DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(state.settings().language().locale())
                .withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(millis));
    }

    private String time(long millis) {
        return DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT).withLocale(state.settings().language().locale())
                .withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(millis));
    }

    private javafx.scene.control.Button button(String id, String key, String style, Runnable action) {
        return Ui.button(id, state.upper(key), style, state.account().busy(), action);
    }

    private javafx.scene.control.Button icon(String id, Icon icon, String key, Runnable action) {
        return Ui.icon(id, icon, text(key), "ghost", state.account().busy(), action);
    }

    private javafx.scene.control.Button save(String id, Runnable action) {
        return button(id, "security.save", "primary", action);
    }

    private TextField field(String id, String prompt) {
        return Ui.field(id, state.drafts(), text(prompt));
    }

    private TextField secret(String id, String prompt) {
        return Ui.secret(id, state.drafts(), text(prompt));
    }

    private TextField password(String id) {
        return secret(id, "security.password.current");
    }

    private static VBox box(Node... children) {
        var box = new VBox(children);
        box.getStyleClass().add("panel");
        return box;
    }
}
