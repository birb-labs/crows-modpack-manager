package com.birblabs.crows.app.view;

import com.birblabs.crows.account.Account;
import com.birblabs.crows.account.ProfileField;
import com.birblabs.crows.account.Session;
import com.birblabs.crows.account.Visibility;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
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
    enum Audience {
        FRIEND, PUBLIC
    }

    private enum Section {
        DATA, LOOKS, PRIVACY, SECURITY
    }

    private static final String EDITING = "profile.editing";

    private final ViewState state;
    private final AccountActions actions;
    private final Account account;
    private final boolean offline;

    ProfilePage(ViewState state, AccountActions actions) {
        super(8);
        var signedIn = (Session.SignedIn) state.account().session();
        this.state = state;
        this.actions = actions;
        this.account = signedIn.account();
        this.offline = signedIn.offline();
        show();
    }

    /** What someone else gets to read, given who they are to this account. */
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
        getChildren().setAll(heading, identity(photo));
        PersonView.fields(this, state, shownTo(account, audience));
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
                    case LOOKS -> online(looks());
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

    private HBox identity(byte[] photo) {
        var name = new VBox(Ui.label(account.username()), Ui.label(text("role." + account.role().key()), "muted", "small"));
        var identity = new HBox(10, Ui.avatar(account.username(), photo, 72), name);
        identity.setAlignment(Pos.CENTER_LEFT);
        return identity;
    }

    private VBox data() {
        var profile = account.profile();
        var box = new VBox(8);
        row(box, ProfileField.BIO, area(state, "profile.bio", profile.bio()));
        text(box, ProfileField.PRONOUNS, profile.pronouns());
        row(box, ProfileField.COUNTRY, countries(state, profile.country()));
        text(box, ProfileField.STATE, profile.state());
        text(box, ProfileField.GENDER, profile.gender());
        text(box, ProfileField.FIRST_NAME, profile.firstName());
        text(box, ProfileField.MIDDLE_NAME, profile.middleName());
        text(box, ProfileField.LAST_NAME, profile.lastName());
        text(box, ProfileField.PHONE, profile.phone());
        box.getChildren().add(Ui.button("save-profile", state.upper("profile.save"), "primary", state.account().busy(),
                actions::saveProfile));
        return box;
    }

    private VBox looks() {
        var busy = state.account().busy();
        var buttons = new HBox(8, Ui.icon("choose-photo", Icon.UP, text("profile.photo.choose"), "ghost", busy,
                this::choosePhoto));
        if (account.avatarVersion() != null) {
            buttons.getChildren().add(Ui.confirmedIcon("remove-photo", Icon.TRASH, text("profile.photo.remove"),
                    state.upper("users.confirm"), busy, actions::removeAvatar));
        }
        return new VBox(10, identity(state.account().photos().get(account.id())), buttons);
    }

    private VBox privacy() {
        var box = new VBox();
        for (var field : ProfileField.values()) {
            box.getChildren().add(Ui.line(Ui.label(text(field == ProfileField.AVATAR ? "profile.photo"
                    : "profile." + field.key())), visibility(field)));
        }
        return box;
    }

    private void text(VBox box, ProfileField field, String value) {
        var id = "profile." + field.key();
        var input = Ui.field(id, state.drafts(), "", value);
        input.setOnAction(event -> actions.saveProfile());
        row(box, field, input);
    }

    private void row(VBox box, ProfileField field, Region input) {
        input.setMaxWidth(Double.MAX_VALUE);
        box.getChildren().add(new VBox(4, Ui.label(text("profile." + field.key()), "muted", "small"), input));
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
