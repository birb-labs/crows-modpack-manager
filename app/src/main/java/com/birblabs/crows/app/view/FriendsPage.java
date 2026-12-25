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
                    button(state, "remove-" + person.id(), "friends.remove", "ghost", () -> actions.removeFriend(person.id()))));
        }
    }

    static VBox requests(ViewState state, AccountActions actions) {
        var box = new VBox(Ui.label(state.upper("friends.requests"), "heading"));
        var friends = state.account().friends() == null
                ? new Friends(List.of(), List.of(), List.of())
                : state.account().friends();
        if (friends.incoming().isEmpty() && friends.outgoing().isEmpty()) {
            box.getChildren().add(Ui.label(state.messages().get("friends.requests.empty"), "muted"));
        }
        for (var person : friends.incoming()) {
            box.getChildren().add(row(state, person, state.messages().get("friends.wants"),
                    button(state, "accept-" + person.id(), "friends.accept", "primary", () -> actions.addFriend(person.id())),
                    button(state, "decline-" + person.id(), "friends.decline", "ghost", () -> actions.removeFriend(person.id()))));
        }
        for (var person : friends.outgoing()) {
            box.getChildren().add(row(state, person, state.messages().get("friends.sent"),
                    button(state, "cancel-" + person.id(), "friends.cancel", "ghost", () -> actions.removeFriend(person.id()))));
        }
        box.getChildren().add(Ui.label(state.upper("friends.add"), "heading", "notes"));
        var query = Ui.field("friends.search", state.drafts(), state.messages().get("friends.search.prompt"));
        query.setOnAction(event -> actions.search());
        HBox.setHgrow(query, Priority.ALWAYS);
        box.getChildren().add(new HBox(8, query, button(state, "search", "friends.search", "ghost", actions::search)));
        var results = state.account().results();
        if (results != null && results.isEmpty()) {
            box.getChildren().add(Ui.label(state.messages().get("friends.none"), "muted"));
        }
        for (var person : results == null ? List.<Person>of() : results) {
            box.getChildren().add(row(state, person, role(state, person), view(state, actions, person),
                    add(state, actions, friends, person)));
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
        return button(state, "add-" + person.id(), has(friends.incoming(), person) ? "friends.accept" : "friends.send",
                "primary", () -> actions.addFriend(person.id()));
    }

    private static boolean has(List<Person> people, Person person) {
        return people.stream().anyMatch(other -> other.id().equals(person.id()));
    }

    private static Button view(ViewState state, AccountActions actions, Person person) {
        return button(state, "view-" + person.id(), "friends.view", "ghost", () -> actions.viewPerson(person.id()));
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

    private static Button button(ViewState state, String id, String key, String style, Runnable action) {
        var signedIn = (Session.SignedIn) state.account().session();
        return Ui.button(id, state.upper(key), style, state.account().busy() || signedIn.offline(), action);
    }
}
