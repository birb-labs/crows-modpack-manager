package com.birblabs.crows.app.view;

import com.birblabs.crows.account.Session;
import javafx.geometry.Pos;
import javafx.scene.control.TextField;
import javafx.scene.image.ImageView;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

final class EntryView extends VBox {
    EntryView(ViewState state, AccountActions actions) {
        var messages = state.messages();
        var account = state.account();
        getStyleClass().add("entry");
        getChildren().addAll(MainView.logo(88), Ui.label("CROW'S MODPACK MANAGER", "heading"));

        var stack = new VBox();
        stack.getStyleClass().add("stack");
        if (account.messageKey() != null) {
            stack.getChildren().add(Ui.notice(Ui.message(state), "error"));
        } else if (account.session() instanceof Session.SignedOut(var reason) && reason == Session.Reason.EXPIRED) {
            stack.getChildren().add(Ui.notice(messages.get("entry.expired"), "error"));
        }
        if (account.waitingBrowser()) {
            waiting(stack, state, actions);
        } else {
            var signIn = Ui.button("sign-in", state.upper("entry.signIn"), "primary", account.busy(),
                    () -> actions.signIn(state.settings().language().tag()));
            var guest = Ui.button("guest", state.upper("entry.guest"), "ghost", account.busy(), actions::continueAsGuest);
            signIn.setMaxWidth(Double.MAX_VALUE);
            guest.setMaxWidth(Double.MAX_VALUE);
            stack.getChildren().addAll(signIn, guest);
        }
        getChildren().add(stack);

        var server = new HBox(Ui.label(messages.get("entry.server", account.server().getAuthority()), "muted"),
                Ui.button("change-server", messages.get("entry.changeServer"), "link", account.busy(),
                        () -> actions.openPanel("server")));
        server.setAlignment(Pos.CENTER);
        server.setSpacing(8);
        getChildren().add(server);
        if ("server".equals(account.openPanel())) {
            var field = Ui.field("server", state.drafts(), account.server().getAuthority());
            field.setOnAction(event -> actions.changeServer(field.getText()));
            var save = Ui.button("save-server", state.upper("settings.server.save"), "ghost", account.busy(),
                    () -> actions.changeServer(field.getText()));
            var row = new HBox(8, field, save);
            row.setAlignment(Pos.CENTER);
            getChildren().add(row);
        }
    }

    private static void waiting(VBox stack, ViewState state, AccountActions actions) {
        var url = state.account().loginUrl().toString();
        var address = new TextField(url);
        address.setId("login-url");
        address.setEditable(false);
        var copy = Ui.button("copy-url", state.upper("entry.copy"), "ghost", false, () -> {
            var content = new ClipboardContent();
            content.putString(url);
            Clipboard.getSystemClipboard().setContent(content);
        });
        var cancel = Ui.button("cancel-sign-in", state.upper("entry.cancel"), "ghost", false, actions::cancelSignIn);
        var buttons = new HBox(8, copy, cancel);
        buttons.setAlignment(Pos.CENTER);
        stack.getChildren().addAll(Ui.label(state.messages().get("entry.waiting"), "muted"), address, buttons);
    }
}
