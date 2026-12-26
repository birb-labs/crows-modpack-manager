package com.birblabs.crows.app.view;

import com.birblabs.crows.account.ProfileField;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import javafx.geometry.Pos;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

final class PersonView extends VBox {
    PersonView(ViewState state, AccountActions actions) {
        var viewing = state.account().viewing();
        var person = viewing.person();
        var profile = viewing.profile();
        var close = Ui.icon("close-person", Icon.X, state.messages().get("security.close"), "ghost",
                state.account().busy(), () -> actions.viewPerson(person.id()));
        var identity = new HBox(12, Ui.avatar(person.username(), state.account().photos().get(person.id()), 72),
                Ui.titled(person.username(), state.messages().get("role." + person.role().key())), Ui.spacer(), close);
        identity.setAlignment(Pos.CENTER_LEFT);
        getChildren().add(identity);

        var fields = new LinkedHashMap<ProfileField, String>();
        fields.put(ProfileField.BIO, profile.bio());
        fields.put(ProfileField.PRONOUNS, profile.pronouns());
        fields.put(ProfileField.GENDER, profile.gender());
        fields.put(ProfileField.FIRST_NAME, profile.firstName());
        fields.put(ProfileField.MIDDLE_NAME, profile.middleName());
        fields.put(ProfileField.LAST_NAME, profile.lastName());
        fields.put(ProfileField.COUNTRY, profile.country());
        fields.put(ProfileField.STATE, profile.state());
        fields.put(ProfileField.PHONE, profile.phone());
        fields.values().removeIf(String::isEmpty);
        fields(this, state, fields);
    }

    static void fields(VBox into, ViewState state, Map<ProfileField, String> values) {
        values.forEach((field, value) -> {
            var shown = field == ProfileField.COUNTRY
                    ? Locale.of("", value).getDisplayCountry(state.settings().language().locale())
                    : value;
            var row = new VBox(2, Ui.label(state.messages().get("profile." + field.key()), "muted", "small"),
                    Ui.label(shown));
            row.getStyleClass().add("row");
            into.getChildren().add(row);
        });
        if (values.isEmpty()) {
            into.getChildren().add(Ui.label(state.messages().get("friends.profile.empty"), "muted"));
        }
    }
}
