package com.birblabs.crows.app.view;

import com.birblabs.crows.account.Account;
import com.birblabs.crows.account.PhoneNumbers;
import com.birblabs.crows.account.Presets;
import com.birblabs.crows.account.ProfileField;
import com.birblabs.crows.account.Session;
import com.birblabs.crows.account.Subdivisions;
import com.birblabs.crows.account.Visibility;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;
import javafx.animation.PauseTransition;
import javafx.collections.FXCollections;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.TextField;
import javafx.scene.control.TextFormatter;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.util.Callback;
import javafx.util.Duration;
import javafx.util.StringConverter;

final class ProfilePage extends VBox {
    enum Audience {
        FRIEND, PUBLIC
    }

    private enum Section {
        DATA, PRIVACY, SECURITY
    }

    private static final String EDITING = "profile.editing";
    private static final int TEXT = 100;

    private final ViewState state;
    private final AccountActions actions;
    private final Account account;
    private final boolean offline;

    ProfilePage(ViewState state, AccountActions actions) {
        super(10);
        var signedIn = (Session.SignedIn) state.account().session();
        this.state = state;
        this.actions = actions;
        this.account = signedIn.account();
        this.offline = signedIn.offline();
        show();
    }

    static Map<ProfileField, String> shownTo(Account account, Audience audience) {
        var profile = account.profile();
        var all = new LinkedHashMap<ProfileField, String>();
        all.put(ProfileField.BIO, profile.bio());
        all.put(ProfileField.PRONOUNS, profile.pronouns());
        all.put(ProfileField.GENDER, profile.gender());
        all.put(ProfileField.FIRST_NAME, profile.firstName());
        all.put(ProfileField.MIDDLE_NAME, profile.middleName());
        all.put(ProfileField.LAST_NAME, profile.lastName());
        all.put(ProfileField.COUNTRY, profile.country());
        all.put(ProfileField.STATE, profile.state());
        all.put(ProfileField.PHONE, profile.phone());
        all.entrySet().removeIf(entry -> entry.getValue().isEmpty() || !visible(account, entry.getKey(), audience));
        return all;
    }

    private static boolean visible(Account account, ProfileField field, Audience audience) {
        var level = account.visibilityOf(field);
        return level == Visibility.ALL || level == Visibility.FRIENDS && audience == Audience.FRIEND;
    }

    private void show() {
        if ("true".equals(state.drafts().get(EDITING))) {
            editor();
        } else {
            preview();
        }
    }

    private void preview() {
        var audience = Audience.valueOf(state.drafts().get("profile.audience", Audience.FRIEND.name()));
        var viewers = SegmentedControl.icons("audience", List.of(Audience.values()), audience,
                value -> text(value == Audience.FRIEND ? "profile.asFriend" : "profile.asPublic"),
                value -> value == Audience.FRIEND ? Icon.USERS : Icon.GLOBE,
                value -> {
                    state.drafts().set("profile.audience", value.name());
                    show();
                });
        var edit = Ui.icon("edit-profile", Icon.PENCIL, text("profile.edit"), "ghost", false, () -> edit(true));
        var heading = new HBox(8, Ui.label(state.upper("nav.profile"), "heading"), Ui.spacer(), viewers, edit);
        heading.setAlignment(Pos.CENTER_LEFT);
        var photo = visible(account, ProfileField.AVATAR, audience) ? state.account().photos().get(account.id()) : null;
        var shown = shownTo(account, audience);
        getChildren().setAll(heading, header(photo, ProfileCards.location(state, shown)));
        getChildren().addAll(ProfileCards.cards(state, shown, actions));
    }

    private void editor() {
        var done = Ui.icon("close-edit", Icon.BACK, text("profile.done"), "ghost", false, () -> edit(false));
        var heading = new HBox(10, done, Ui.label(state.upper("profile.edit"), "heading"));
        heading.setAlignment(Pos.CENTER_LEFT);
        getChildren().setAll(heading, new Tabs<>("profile-tab", List.of(Section.values()), state.drafts(),
                section -> text(section == Section.SECURITY ? "profile.security"
                        : "profile.tab." + section.name().toLowerCase(Locale.ROOT)),
                section -> switch (section) {
                    case DATA -> online(data());
                    case PRIVACY -> online(privacy());
                    case SECURITY -> new SecurityCard(state, actions);
                }));
    }

    private void edit(boolean editing) {
        state.drafts().set(EDITING, Boolean.toString(editing));
        show();
    }

    private VBox online(VBox content) {
        content.setDisable(offline);
        return content;
    }

    // The place sits on the same line as the photo.
    private HBox header(byte[] photo, Node location) {
        var names = new VBox(Ui.label(account.username(), "profile-name"),
                Ui.label(text("role." + account.role().key()), "muted", "small"));
        var header = new HBox(16, photo(photo), names, Ui.spacer());
        header.setAlignment(Pos.CENTER_LEFT);
        header.setFillHeight(false);
        if (location != null) {
            header.getChildren().add(location);
        }
        return header;
    }

    private VBox photo(byte[] photo) {
        var busy = state.account().busy() || offline;
        var overlay = new StackPane(Icon.PENCIL.node(24));
        overlay.getStyleClass().add("photo-overlay");
        overlay.setMouseTransparent(true);
        var button = Ui.button("change-photo", "", "photo-button", busy, this::choosePhoto);
        button.setGraphic(new StackPane(Ui.avatar(account.username(), photo, 88), overlay));
        button.setAccessibleText(text("profile.photo.choose"));
        button.setTooltip(Ui.tip(text("profile.photo.choose")));
        var column = new VBox(4, button);
        column.setAlignment(Pos.CENTER);
        if (account.avatarVersion() != null) {
            column.getChildren().add(Ui.confirmedIcon("remove-photo", Icon.TRASH, text("profile.photo.remove"),
                    state.upper("users.confirm"), busy, actions::removeAvatar));
        }
        return column;
    }

    private VBox data() {
        var profile = account.profile();
        var phone = phone();
        var location = location(phone);
        var save = Ui.button("save-profile", state.upper("profile.save"), "primary", state.account().busy(),
                actions::saveProfile);
        return new VBox(12,
                header(state.account().photos().get(account.id()), location),
                ProfileCards.card("card-about", text("profile.card.about"), bio()),
                ProfileCards.card("card-identity", text("profile.card.identity"),
                        labelled("profile.pronouns", preset("profile.pronouns",
                                values(Presets.PRONOUNS, Presets.NEOPRONOUNS), profile.pronouns())),
                        gender(),
                        field(ProfileField.FIRST_NAME, profile.firstName()),
                        field(ProfileField.MIDDLE_NAME, profile.middleName()),
                        field(ProfileField.LAST_NAME, profile.lastName())),
                ProfileCards.card("card-contact", text("profile.card.contact"), labelled("profile.phone", phone)),
                save);
    }

    private Node bio() {
        var area = Ui.area("profile.bio", state.drafts(), account.profile().bio());
        area.setTextFormatter(new TextFormatter<String>(change ->
                change.getControlNewText().length() <= BioHtml.MAX ? change : null));
        area.setPrefRowCount(9);
        area.setPrefColumnCount(10);
        var preview = new HtmlPane(actions::openLink);
        preview.setId("bio-preview");
        preview.setPrefHeight(200);
        preview.getStyleClass().add("bio-preview");
        Runnable draw = () -> preview.show(BioHtml.render(area.getText(), state.dark()), area.getText(), false);
        var pause = new PauseTransition(Duration.millis(300));
        pause.setOnFinished(event -> draw.run());
        area.textProperty().addListener((observable, before, value) -> pause.playFromStart());
        draw.run();
        for (var side : List.of(area, preview)) {
            side.setPrefWidth(1);
            HBox.setHgrow(side, Priority.ALWAYS);
        }
        return new VBox(6, new HBox(10, area, preview), Ui.label(text("profile.bio.hint"), "muted", "small"));
    }

    private static List<String> values(List<Presets.Preset> first, List<Presets.Preset> second) {
        var values = new ArrayList<String>();
        first.forEach(preset -> values.add(preset.value()));
        second.forEach(preset -> values.add(preset.value()));
        return values;
    }

    // Offered in the reader's language and kept in English; anything else can be written.
    private ComboBox<String> preset(String id, List<String> values, String current) {
        var box = combo(id, values, state.drafts().get(id, current), value -> Presets.label(state.messages(), value));
        box.getEditor().textProperty().addListener((observable, before, typed) ->
                state.drafts().set(id, stored(values, typed)));
        return box;
    }

    private ComboBox<String> combo(String id, List<String> values, String current, Function<String, String> label) {
        var box = new ComboBox<>(FXCollections.observableArrayList(values));
        box.setId(id);
        box.setEditable(true);
        box.setPromptText(text("profile.preset.hint"));
        box.setConverter(new StringConverter<>() {
            @Override
            public String toString(String value) {
                return value == null ? "" : label.apply(value);
            }

            @Override
            public String fromString(String typed) {
                return stored(values, typed);
            }
        });
        box.setValue(current);
        box.getEditor().setText(label.apply(current));
        box.getEditor().setTextFormatter(new TextFormatter<String>(change ->
                change.getControlNewText().length() <= TEXT ? change : null));
        box.setMaxWidth(Double.MAX_VALUE);
        return box;
    }

    private String stored(List<String> values, String typed) {
        var text = typed == null ? "" : typed.strip();
        return values.stream()
                .filter(value -> Presets.label(state.messages(), value).equalsIgnoreCase(text))
                .findFirst()
                .orElse(text);
    }

    // A xenogender has a second field for its name, kept as "Xenogender: name".
    private Node gender() {
        var prefix = Presets.XENOGENDER + ": ";
        var current = state.drafts().get("profile.gender", account.profile().gender());
        var named = current.startsWith(prefix);
        var genders = Presets.GENDERS.stream().map(Presets.Preset::value).toList();
        var kind = combo("profile.gender", genders, named ? Presets.XENOGENDER : current,
                value -> Presets.label(state.messages(), value));
        var suggestions = Presets.XENOGENDERS.stream().map(Presets.Preset::value).toList();
        var name = combo("profile.xenogender", suggestions,
                state.drafts().get("profile.xenogender", named ? current.substring(prefix.length()) : ""),
                Function.identity());
        var row = labelled("profile.xenogender", name);
        row.managedProperty().bind(row.visibleProperty());
        Runnable keep = () -> {
            var chosen = stored(genders, kind.getEditor().getText());
            var called = name.getEditor().getText().strip();
            var xeno = chosen.equals(Presets.XENOGENDER);
            row.setVisible(xeno);
            var value = xeno && !called.isEmpty() ? prefix + called : chosen;
            state.drafts().set("profile.gender", value.substring(0, Math.min(TEXT, value.length())));
        };
        row.setVisible(named || current.equals(Presets.XENOGENDER));
        kind.getEditor().textProperty().addListener((observable, before, typed) -> keep.run());
        name.getEditor().textProperty().addListener((observable, before, typed) -> {
            state.drafts().set("profile.xenogender", typed);
            keep.run();
        });
        return new VBox(8, labelled("profile.gender", kind), row);
    }

    private String country() {
        return state.drafts().get("profile.country", account.profile().country());
    }

    private TextField phone() {
        var field = new TextField(state.drafts().get("profile.phone", account.profile().phone()));
        field.setId("profile.phone");
        field.setPromptText(PhoneNumbers.prefix(country()));
        field.setTextFormatter(new TextFormatter<String>(this::shape));
        field.textProperty().addListener((observable, before, typed) ->
                state.drafts().set("profile.phone", PhoneNumbers.format(country(), typed)));
        return field;
    }

    // Spaces the number as it is typed, keeping the caret after the same digit.
    private TextFormatter.Change shape(TextFormatter.Change change) {
        if (!change.isContentChange()) {
            return change;
        }
        var proposed = change.getControlNewText();
        if (!proposed.matches("[+0-9 ()-]*")) {
            return null;
        }
        var shaped = PhoneNumbers.format(country(), proposed);
        if (shaped.isEmpty() || shaped.equals(proposed)) {
            return change;
        }
        var before = digits(proposed.substring(0, change.getCaretPosition()))
                + Math.max(0, digits(shaped) - digits(proposed));
        var caret = 0;
        for (var seen = 0; caret < shaped.length() && seen < before; caret++) {
            if (Character.isDigit(shaped.charAt(caret))) {
                seen++;
            }
        }
        change.setRange(0, change.getControlText().length());
        change.setText(shaped);
        change.selectRange(caret, caret);
        return change;
    }

    private static int digits(String text) {
        return (int) text.chars().filter(Character::isDigit).count();
    }

    private VBox location(TextField phone) {
        var language = state.settings().language();
        var states = new VBox();
        Consumer<String> offer = country -> {
            var current = state.drafts().get("profile.state", account.profile().state());
            var list = Subdivisions.of(country, language);
            if (list.isEmpty()) {
                var field = Ui.field("profile.state", state.drafts(), "", current);
                states.getChildren().setAll(field);
                return;
            }
            var codes = new ArrayList<String>();
            codes.add("");
            list.forEach(subdivision -> codes.add(subdivision.code()));
            if (!codes.contains(current)) {
                codes.add(1, current);
            }
            var box = new ComboBox<>(FXCollections.observableList(codes));
            box.setId("profile.state");
            box.setConverter(named(code -> code.isEmpty()
                    ? text("profile.state.none")
                    : Subdivisions.name(code, language)));
            box.setValue(current);
            box.valueProperty().addListener((observable, before, code) -> state.drafts().set("profile.state", code));
            box.setPrefWidth(220);
            states.getChildren().setAll(box);
        };
        var countries = countries(country());
        countries.setPrefWidth(220);
        countries.valueProperty().addListener((observable, before, code) -> {
            var typed = state.drafts().get("profile.phone", account.profile().phone());
            state.drafts().set("profile.country", code);
            // A state belongs to its country; going back to the saved one brings the saved state back.
            state.drafts().set("profile.state",
                    code.equals(account.profile().country()) ? account.profile().state() : "");
            offer.accept(code);
            phone.setPromptText(PhoneNumbers.prefix(code));
            phone.setText(PhoneNumbers.move(before, code, typed));
        });
        offer.accept(country());
        return ProfileCards.card("profile-location", text("profile.card.location"),
                labelled("profile.country", countries), labelled("profile.state", states));
    }

    private ComboBox<String> countries(String current) {
        var locale = state.settings().language().locale();
        Function<String, String> name = code -> code.isEmpty()
                ? text("profile.country.none")
                : ProfileCards.country(state, code);
        var codes = new ArrayList<>(Arrays.asList(Locale.getISOCountries()));
        codes.sort(Comparator.comparing(name, Collator.getInstance(locale)));
        codes.addFirst("");
        var box = new ComboBox<>(FXCollections.observableList(codes));
        box.setId("profile.country");
        box.setConverter(named(name));
        Callback<ListView<String>, ListCell<String>> flagged = list -> new ListCell<>() {
            @Override
            protected void updateItem(String code, boolean empty) {
                super.updateItem(code, empty);
                setText(empty || code == null ? null : name.apply(code));
                setGraphic(empty || code == null || code.isEmpty() ? null : ProfileCards.flag(code, 14));
            }
        };
        box.setCellFactory(flagged);
        box.setButtonCell(flagged.call(null));
        box.setValue(current);
        return box;
    }

    private static StringConverter<String> named(Function<String, String> name) {
        return new StringConverter<>() {
            @Override
            public String toString(String code) {
                return code == null ? "" : name.apply(code);
            }

            @Override
            public String fromString(String text) {
                return text;
            }
        };
    }

    private VBox privacy() {
        var box = new VBox();
        for (var field : ProfileField.values()) {
            box.getChildren().add(Ui.line(Ui.label(text(field == ProfileField.AVATAR ? "profile.photo"
                    : "profile." + field.key())), visibility(field)));
        }
        return box;
    }

    private VBox field(ProfileField field, String value) {
        var input = Ui.field("profile." + field.key(), state.drafts(), "", value);
        input.setOnAction(event -> actions.saveProfile());
        return labelled("profile." + field.key(), input);
    }

    private VBox labelled(String key, Region input) {
        input.setMaxWidth(Double.MAX_VALUE);
        return new VBox(4, Ui.label(text(key), "muted", "small"), input);
    }

    private Region visibility(ProfileField field) {
        var control = SegmentedControl.icons("visibility-" + field.key(),
                List.of(Visibility.ME, Visibility.FRIENDS, Visibility.ALL), account.visibilityOf(field),
                level -> text("visibility." + level.name().toLowerCase(Locale.ROOT)),
                level -> switch (level) {
                    case ME -> Icon.LOCK;
                    case FRIENDS -> Icon.USERS;
                    case ALL -> Icon.GLOBE;
                },
                level -> actions.setVisibility(field, level));
        return Ui.wrap(control);
    }

    private String text(String key) {
        return state.messages().get(key);
    }

    private void choosePhoto() {
        var chooser = new FileChooser();
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("PNG, JPG, GIF, BMP",
                "*.png", "*.jpg", "*.jpeg", "*.gif", "*.bmp", "*.PNG", "*.JPG", "*.JPEG"));
        var file = chooser.showOpenDialog(getScene().getWindow());
        if (file != null) {
            actions.chooseAvatar(file.toPath());
        }
    }
}
