package com.birblabs.crows.app.view;

import com.birblabs.crows.account.Friends;
import com.birblabs.crows.account.Person;
import com.birblabs.crows.account.Session;
import java.util.List;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

final class FriendsPage extends VBox {
    FriendsPage(ViewState state, AccountActions actions) {
        getChildren().add(Ui.label(state.upper("nav.friends"), "heading"));
        var friends = state.account().friends();
        if (friends == null) {
            return;
        }
        if (friends.friends().isEmpty()) {
            getChildren().add(Ui.label(state.messages().get("friends.empty"), "muted"));
        }
        for (var person : friends.friends()) {
            getChildren().add(row(state, person, role(state, person), view(state, actions, person),
                    Ui.confirmedIcon("remove-" + person.id(), Icon.USER_MINUS, state.messages().get("friends.remove"),
                            state.upper("users.confirm"), blocked(state), () -> actions.removeFriend(person.id()))));
        }
    }

    static VBox side(ViewState state, AccountActions actions) {
        var box = new VBox(Ui.label(state.upper("friends.add"), "heading"));
        var friends = state.account().friends() == null
                ? new Friends(List.of(), List.of(), List.of())
                : state.account().friends();
        var query = Ui.field("friends.search", state.drafts(), state.messages().get("friends.search.prompt"));
        query.setOnAction(event -> actions.search());
        HBox.setHgrow(query, Priority.ALWAYS);
        box.getChildren().add(new HBox(8, query,
                button(state, "search", Icon.SEARCH, "friends.search", "ghost", actions::search)));
        var results = state.account().results();
        if (results != null && results.isEmpty()) {
            box.getChildren().add(Ui.label(state.messages().get("friends.none"), "muted"));
        }
        for (var person : results == null ? List.<Person>of() : results) {
            box.getChildren().add(row(state, person, role(state, person), view(state, actions, person),
                    add(state, actions, friends, person)));
        }

        box.getChildren().add(Ui.label(state.upper("friends.requests"), "heading", "notes"));
        if (friends.incoming().isEmpty() && friends.outgoing().isEmpty()) {
            box.getChildren().add(Ui.label(state.messages().get("friends.requests.empty"), "muted"));
        }
        for (var person : friends.incoming()) {
            box.getChildren().add(row(state, person, state.messages().get("friends.wants"),
                    button(state, "accept-" + person.id(), Icon.CHECK, "friends.accept", "primary",
                            () -> actions.addFriend(person.id())),
                    button(state, "decline-" + person.id(), Icon.X, "friends.decline", "ghost",
                            () -> actions.removeFriend(person.id()))));
        }
        for (var person : friends.outgoing()) {
            box.getChildren().add(row(state, person, state.messages().get("friends.sent"),
                    button(state, "cancel-" + person.id(), Icon.X, "friends.cancel", "ghost",
                            () -> actions.removeFriend(person.id()))));
        }
        return box;
    }

    private static Node add(ViewState state, AccountActions actions, Friends friends, Person person) {
        if (has(friends.friends(), person)) {
            return Ui.label(state.messages().get("friends.already"), "muted", "small");
        }
        if (has(friends.outgoing(), person)) {
            return Ui.label(state.messages().get("friends.sent"), "muted", "small");
        }
        var asked = has(friends.incoming(), person);
        return button(state, "add-" + person.id(), asked ? Icon.CHECK : Icon.USER_PLUS,
                asked ? "friends.accept" : "friends.send", "primary", () -> actions.addFriend(person.id()));
    }

    private static boolean has(List<Person> people, Person person) {
        return people.stream().anyMatch(other -> other.id().equals(person.id()));
    }

    private static Button view(ViewState state, AccountActions actions, Person person) {
        return button(state, "view-" + person.id(), Icon.EYE, "friends.view", "ghost",
                () -> actions.viewPerson(person.id()));
    }

    private static String role(ViewState state, Person person) {
        return state.messages().get("role." + person.role().key());
    }

    private static HBox row(ViewState state, Person person, String subtitle, Node... actions) {
        var row = new HBox(10, Ui.avatar(person.username(), state.account().photos().get(person.id()), 32),
                Ui.titled(person.username(), subtitle), Ui.spacer());
        row.getChildren().addAll(actions);
        row.getStyleClass().add("row");
        row.setAlignment(Pos.CENTER_LEFT);
        row.setFillHeight(false);
        return row;
    }

    private static boolean blocked(ViewState state) {
        var signedIn = (Session.SignedIn) state.account().session();
        return state.account().busy() || signedIn.offline();
    }

    private static Button button(ViewState state, String id, Icon icon, String key, String style, Runnable action) {
        return Ui.icon(id, icon, state.messages().get(key), style, blocked(state), action);
    }
}
