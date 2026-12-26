package com.birblabs.crows.app.view;

import com.birblabs.crows.account.Session;
import javafx.scene.layout.VBox;

/** What is left to an account while the server requires two-step verification it does not have. */
final class EnrollPage extends VBox {
    EnrollPage(ViewState state, AccountActions actions) {
        var account = ((Session.SignedIn) state.account().session()).account();
        getChildren().addAll(Ui.label(state.upper("enroll.title"), "heading"),
                Ui.label(state.messages().get("enroll.text")),
                Ui.titled(account.username(), account.email()),
                new SecurityCard(state, actions, true));
        if (!account.mustEnroll()) {
            getChildren().add(Ui.button("enroll-continue", state.upper("enroll.continue"), "primary",
                    state.account().busy(), () -> actions.openPanel("mfa")));
        }
    }
}
