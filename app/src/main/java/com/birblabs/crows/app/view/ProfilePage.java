package com.birblabs.crows.app.view;

import com.birblabs.crows.account.Account;
import com.birblabs.crows.account.ProfileField;
import com.birblabs.crows.account.Session;
import com.birblabs.crows.account.Visibility;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import javafx.collections.FXCollections;
import javafx.geometry.Pos;
import javafx.scene.control.ComboBox;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.util.StringConverter;

final class ProfilePage extends VBox {
    ProfilePage(ViewState state, AccountActions actions) {
        var signedIn = (Session.SignedIn) state.account().session();
        var account = signedIn.account();
        var messages = state.messages();
        var profile = account.profile();
        var busy = state.account().busy();
        setDisable(signedIn.offline());

        var name = new VBox(Ui.label(account.username()), Ui.label(messages.get("role." + account.role().key()), "muted", "small"));
        var identity = new HBox(10, Ui.avatar(account.username(), state.account().photos().get(account.id()), 56), name);
        identity.setAlignment(Pos.CENTER_LEFT);
        var photo = new HBox(8, Ui.button("choose-photo", state.upper("profile.photo.choose"), "ghost", busy,
                () -> choosePhoto(actions)));
        if (account.avatarVersion() != null) {
            photo.getChildren().add(Ui.button("remove-photo", state.upper("profile.photo.remove"), "ghost", busy, actions::removeAvatar));
        }
        getChildren().addAll(Ui.label(state.upper("nav.profile"), "heading"), identity, photo,
                Ui.line(Ui.label(messages.get("profile.avatarVisibility"), "muted"),
                        visibility(state, actions, account, ProfileField.AVATAR)));

        row(state, actions, account, ProfileField.BIO, area(state, "profile.bio", profile.bio()));
        text(state, actions, account, ProfileField.PRONOUNS, profile.pronouns());
        row(state, actions, account, ProfileField.COUNTRY, countries(state, profile.country()));
        text(state, actions, account, ProfileField.STATE, profile.state());
        text(state, actions, account, ProfileField.GENDER, profile.gender());
        text(state, actions, account, ProfileField.FIRST_NAME, profile.firstName());
        text(state, actions, account, ProfileField.MIDDLE_NAME, profile.middleName());
        text(state, actions, account, ProfileField.LAST_NAME, profile.lastName());
        text(state, actions, account, ProfileField.PHONE, profile.phone());
        getChildren().add(Ui.button("save-profile", state.upper("profile.save"), "primary", busy, actions::saveProfile));
    }

    private void text(ViewState state, AccountActions actions, Account account, ProfileField field, String value) {
        var id = "profile." + field.key();
        var input = Ui.field(id, state.drafts(), "", value);
        input.setOnAction(event -> actions.saveProfile());
        row(state, actions, account, field, input);
    }

    private void row(ViewState state, AccountActions actions, Account account, ProfileField field, Region input) {
        input.setMaxWidth(Double.MAX_VALUE);
        var left = new VBox(4, Ui.label(state.messages().get("profile." + field.key()), "muted", "small"), input);
        HBox.setHgrow(left, Priority.ALWAYS);
        var row = new HBox(10, left, visibility(state, actions, account, field));
        row.getStyleClass().add("row");
        row.setAlignment(Pos.BOTTOM_LEFT);
        row.setFillHeight(false);
        getChildren().add(row);
    }

    private static Region visibility(ViewState state, AccountActions actions, Account account, ProfileField field) {
        var control = new SegmentedControl<>("visibility-" + field.key(), List.of(Visibility.values()), account.visibilityOf(field),
                level -> state.messages().get("visibility." + level.name().toLowerCase(Locale.ROOT)),
                level -> actions.setVisibility(field, level));
        return Ui.wrap(control);
    }

    private static Region area(ViewState state, String id, String value) {
        var area = Ui.area(id, state.drafts(), value);
        area.setPrefRowCount(3);
        area.setPrefColumnCount(10);
        return area;
    }

    private static ComboBox<String> countries(ViewState state, String current) {
        var locale = state.settings().language().locale();
        Function<String, String> name = code -> code == null || code.isEmpty()
                ? state.messages().get("profile.country.none")
                : Locale.of("", code).getDisplayCountry(locale);
        var codes = new ArrayList<>(Arrays.asList(Locale.getISOCountries()));
        codes.sort(Comparator.comparing(name, Collator.getInstance(locale)));
        codes.addFirst("");
        var box = new ComboBox<>(FXCollections.observableList(codes));
        box.setId("profile.country");
        box.setConverter(new StringConverter<>() {
            @Override
            public String toString(String code) {
                return name.apply(code);
            }

            @Override
            public String fromString(String text) {
                return text;
            }
        });
        box.setValue(state.drafts().get("profile.country", current));
        box.valueProperty().addListener((observable, before, code) -> state.drafts().set("profile.country", code));
        return box;
    }

    private void choosePhoto(AccountActions actions) {
        var chooser = new FileChooser();
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("PNG, JPG, GIF, BMP",
                "*.png", "*.jpg", "*.jpeg", "*.gif", "*.bmp", "*.PNG", "*.JPG", "*.JPEG"));
        var file = chooser.showOpenDialog(getScene().getWindow());
        if (file != null) {
            actions.chooseAvatar(file.toPath());
        }
    }
}
