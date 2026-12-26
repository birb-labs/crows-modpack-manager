package com.birblabs.crows.app.view;

import com.birblabs.crows.account.Session;
import javafx.scene.layout.VBox;

final class EnrollPage extends VBox {
    EnrollPage(ViewState state, AccountActions actions) {
        var session = (Session.SignedIn) state.account().session();
        var account = session.account();
        getChildren().addAll(Ui.label(state.upper("enroll.title"), "heading"),
                Ui.label(state.messages().get("enroll.text")),
                Ui.titled(account.username(), account.email()),
                new SecurityCard(state, actions, true));
        if (session.offline()) {
            var notice = Ui.notice(state.messages().get("enroll.offline"), "error");
            notice.getChildren().getFirst().setId("enroll-offline");
            getChildren().add(2, notice);
        }
        if (!account.mustEnroll()) {
            getChildren().add(Ui.button("enroll-continue", state.upper("enroll.continue"), "primary",
                    state.account().busy(), () -> actions.openPanel("mfa")));
        }
    }
}
