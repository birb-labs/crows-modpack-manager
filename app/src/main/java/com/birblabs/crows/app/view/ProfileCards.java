package com.birblabs.crows.app.view;

import com.birblabs.crows.account.Presets;
import com.birblabs.crows.account.ProfileField;
import com.birblabs.crows.account.Subdivisions;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.image.ImageView;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

// How a profile looks, to its owner and to others: one card for each kind of information.
final class ProfileCards {
    private ProfileCards() {
    }

    static VBox card(String id, String title, Node... content) {
        var card = new VBox(Ui.label(title, "muted"));
        card.setId(id);
        card.getStyleClass().add("profile-card");
        card.getChildren().addAll(content);
        return card;
    }

    /** The flag of a country code, or an empty space. */
    static Node flag(String country, double height) {
        var picture = country.length() == 2
                ? Emoji.image(regional(country.charAt(0)) + "-" + regional(country.charAt(1)))
                : null;
        if (picture == null) {
            return new Region();
        }
        var view = new ImageView(picture);
        view.setId("flag");
        view.setPreserveRatio(true);
        view.setFitHeight(height);
        return view;
    }

    private static String regional(char letter) {
        return Integer.toHexString(0x1F1E6 + letter - 'A');
    }

    static String country(ViewState state, String code) {
        return Locale.of("", code).getDisplayCountry(state.settings().language().locale());
    }

    /** Null when neither a country nor a state is shown. */
    static VBox location(ViewState state, Map<ProfileField, String> values) {
        var country = values.getOrDefault(ProfileField.COUNTRY, "");
        var region = values.getOrDefault(ProfileField.STATE, "");
        if (country.isEmpty() && region.isEmpty()) {
            return null;
        }
        var names = new VBox();
        if (!country.isEmpty()) {
            names.getChildren().add(Ui.label(country(state, country)));
        }
        if (!region.isEmpty()) {
            names.getChildren().add(Ui.label(Subdivisions.name(region, state.settings().language()), "muted", "small"));
        }
        var line = new HBox(10, flag(country, 32), names);
        line.setAlignment(Pos.CENTER_LEFT);
        return card("profile-location", state.messages().get("profile.card.location"), line);
    }

    /** The cards under the header; the location is not among them. */
    static List<Node> cards(ViewState state, Map<ProfileField, String> values, AccountActions actions) {
        var cards = new ArrayList<Node>();
        var bio = values.getOrDefault(ProfileField.BIO, "");
        if (!bio.isEmpty()) {
            var view = new HtmlPane(actions::openLink);
            view.setId("bio-view");
            view.setPrefHeight(220);
            view.setMinHeight(220);
            view.show(BioHtml.render(bio, state.dark()), bio, false);
            cards.add(card("card-about", state.messages().get("profile.card.about"), view));
        }
        add(cards, state, values, "card-identity", "profile.card.identity", ProfileField.PRONOUNS,
                ProfileField.GENDER, ProfileField.FIRST_NAME, ProfileField.MIDDLE_NAME, ProfileField.LAST_NAME);
        add(cards, state, values, "card-contact", "profile.card.contact", ProfileField.PHONE);
        if (values.isEmpty()) {
            cards.add(Ui.label(state.messages().get("friends.profile.empty"), "muted"));
        }
        return cards;
    }

    private static void add(List<Node> cards, ViewState state, Map<ProfileField, String> values, String id,
            String title, ProfileField... fields) {
        var shown = new FlowPane(24, 10);
        for (var field : fields) {
            var value = values.getOrDefault(field, "");
            if (value.isEmpty()) {
                continue;
            }
            if (field == ProfileField.PRONOUNS || field == ProfileField.GENDER) {
                value = Presets.label(state.messages(), value);
            }
            var block = new VBox(2, Ui.label(state.messages().get("profile." + field.key()), "muted", "small"),
                    Ui.label(value));
            block.setPrefWidth(180);
            shown.getChildren().add(block);
        }
        if (!shown.getChildren().isEmpty()) {
            cards.add(card(id, state.messages().get(title), shown));
        }
    }
}
