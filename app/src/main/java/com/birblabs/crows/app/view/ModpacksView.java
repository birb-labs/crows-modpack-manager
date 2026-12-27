package com.birblabs.crows.app.view;

import com.birblabs.crows.app.UiPrefs;
import com.birblabs.crows.app.UserIcons;
import com.birblabs.crows.core.Language;
import com.birblabs.crows.core.Messages;
import com.birblabs.crows.core.Provider;
import com.birblabs.crows.modpack.ContentKind;
import com.birblabs.crows.modpack.Instance;
import com.birblabs.crows.modpack.InstanceGroups;
import com.birblabs.crows.modpack.ModRecord;
import com.birblabs.crows.modpack.Tag;
import java.io.File;
import java.net.URI;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.geometry.Pos;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.image.Image;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.util.Duration;

/**
 * The Modpacks tab. It is built once and updated in place, so lists keep their position and fields their
 * text while replies arrive.
 */
public final class ModpacksView extends VBox {
    private enum Side { INSTALLED, SEARCH }

    private enum Home { INSTANCES, COLLECTIONS }

    private final ModpackActions actions;
    private static final int NARROWEST_LIST = 360;
    private static final int HANDLE = 14;

    private final InstanceIcons marks;
    private final Consumer<UiPrefs> prefs;
    private final Region handle = new Region();
    private double dragStart = -1;
    private double startWidth;

    private final VBox notices = new VBox(8);

    private final TextField instanceFilter = new TextField();
    private final Button newInstance = new Button();
    private final InstanceList cards;
    private final GroupDialog groupDialog;
    private final Button newGroup = new Button();
    private boolean editingGroup;
    private final VBox home = new VBox(14);
    private final VBox instanceList;
    private final HBox sections = new HBox();
    private final CollectionsPane collections;
    private Home section = Home.INSTANCES;

    private final Button back = new Button();
    private final Label name = Ui.label("", "heading");
    private final Label tag = Ui.label("", "tag");
    private final Label loading = Ui.label("", "muted");
    private final Button history = new Button();
    private final Button check = new Button();
    private final CheckPane checkup;
    private final Button settings = new Button();
    private final ConfigPane config;
    private final Button undo = new Button();
    private final Button updates = new Button();
    private final HBox choices = new HBox(10);
    private final TextField filter = new TextField();
    private final VBox warning = new VBox();
    private final VBox content = new VBox();
    private final InstalledPane installed;
    private final VBox instance;

    private final TextField search = new TextField();
    private final PauseTransition typing = new PauseTransition(Duration.millis(400));
    private final HBox options;
    private final SearchPane results;
    private final ModPage page;
    private final VersionDialog versions;
    private final HistoryPane past;
    private final TagsDialog tags;
    private boolean managingTags;
    private final FolderDialog folderDialog;
    private boolean editingFolder;
    private final HBox split = new HBox();
    private final InstallDialog install;
    private final BlockedDialog blocked;
    private final NewInstanceDialog creation;
    private String searched = "";
    private boolean dark = true;

    private ViewState view;
    private Messages messages;
    private Language language;
    private ModpacksState state;
    private Path shown;

    public ModpacksView(ModpackActions actions, Consumer<URI> openLink, Consumer<UiPrefs> prefs) {
        this(actions, openLink, prefs, ColorStore.inMemory());
    }

    public ModpacksView(ModpackActions actions, Consumer<URI> openLink, Consumer<UiPrefs> prefs, ColorStore colors) {
        this(actions, openLink, prefs, colors, UserIcons.none());
    }

    public ModpacksView(ModpackActions actions, Consumer<URI> openLink, Consumer<UiPrefs> prefs, ColorStore colors,
            UserIcons userIcons) {
        this(actions, openLink, prefs, colors, userIcons, InstanceIcons.none());
    }

    public ModpacksView(ModpackActions actions, Consumer<URI> openLink, Consumer<UiPrefs> prefs, ColorStore colors,
            UserIcons userIcons, InstanceIcons marks) {
        this.marks = marks;
        this.prefs = prefs;
        this.actions = actions;
        var images = new RemoteImages(Platform::runLater, this::imagesArrived);
        this.installed = new InstalledPane(actions, images::get);
        installed.onColumns(columns -> prefs.accept(view.prefs().withInstalled(columns)));
        installed.onGrouping(grouping -> prefs.accept(view.prefs().withGrouping(grouping)));
        Runnable tagColumn = () -> {
            var columns = EnumSet.copyOf(view.prefs().installed());
            columns.add(Column.TAGS);
            prefs.accept(view.prefs().withInstalled(columns));
        };
        Runnable manageTags = () -> {
            managingTags = true;
            update(view, state);
        };
        installed.onFirstTag(tagColumn);
        installed.onTags(manageTags);
        installed.onFolderSettings(this::editFolder);
        var chooser = new ColorWindow(colors);
        var icons = new IconLibrary(userIcons);
        installed.icons(icons);
        installed.marks(marks);
        this.groupDialog = new GroupDialog(() -> {
            editingGroup = false;
            update(view, state);
        }, chooser, icons, userIcons, this::chooseIconFile);
        this.cards = new InstanceList(actions, marks, icons, new InstanceList.Editing() {
            @Override
            public void group(InstanceGroups.View group) {
                editGroup(group);
            }

            @Override
            public void subgroup(String parent, InstanceGroups.View sub) {
                editSubgroup(parent, sub);
            }
        });
        this.folderDialog = new FolderDialog(actions, () -> {
            editingFolder = false;
            update(view, state);
        }, chooser, icons, userIcons, this::chooseIconFile);
        this.tags = new TagsDialog(actions, () -> {
            managingTags = false;
            update(view, state);
        }, chooser, icons, userIcons, this::chooseIconFile);
        this.results = new SearchPane(actions, images::get);
        results.onColumns(columns -> prefs.accept(view.prefs().withSearch(columns)));
        results.onFiltersOpen(open -> prefs.accept(view.prefs().withFiltersOpen(open)));
        results.onPageSize(size -> prefs.accept(view.prefs().withPageSize(size)));
        this.page = new ModPage(actions, openLink, images);
        page.icons(icons);
        results.marks(marks);
        page.onFirstTag(tagColumn);
        page.onTags(manageTags);
        this.versions = new VersionDialog(actions);
        this.past = new HistoryPane(actions);
        this.config = new ConfigPane(actions);
        this.checkup = new CheckPane(actions, id -> {
            search.setText(id);
            typing.stop();
            searched = id;
            actions.searchFor(id);
        }, openLink);
        this.install = new InstallDialog(actions);
        this.blocked = new BlockedDialog(actions, openLink);
        this.creation = new NewInstanceDialog(actions, marks, userIcons, this::chooseIconFile);
        search.setId("modrinth-search");
        HBox.setHgrow(search, Priority.ALWAYS);
        search.textProperty().addListener((observable, before, value) -> typing.playFromStart());
        search.setOnAction(event -> search());
        typing.setOnFinished(event -> search());
        options = bar(choices, filter);
        getStyleClass().add("modpacks");
        setAlignment(Pos.TOP_CENTER);
        content.setAlignment(Pos.TOP_CENTER);

        instanceFilter.setId("instance-filter");
        HBox.setHgrow(instanceFilter, Priority.ALWAYS);
        instanceFilter.textProperty().addListener((observable, before, value) -> cards());
        newInstance.setId("new-instance");
        newInstance.getStyleClass().addAll("primary", "icon-button");
        newInstance.setGraphic(Icon.PLUS.node(18));
        newInstance.setMinWidth(Region.USE_PREF_SIZE);
        newInstance.setOnAction(event -> actions.newInstance());
        newGroup.setId("instance-group-new");
        newGroup.getStyleClass().addAll("ghost", "icon-button");
        newGroup.setGraphic(Icon.FOLDER_PLUS.node(18));
        newGroup.setMinWidth(Region.USE_PREF_SIZE);
        newGroup.setOnAction(event -> editGroup(null));
        var scroll = new ScrollPane(cards);
        scroll.setFitToWidth(true);
        VBox.setVgrow(scroll, Priority.ALWAYS);
        instanceList = new VBox(14, bar(instanceFilter, newGroup, newInstance), scroll);
        VBox.setVgrow(instanceList, Priority.ALWAYS);
        this.collections = new CollectionsPane(actions, images::get);

        back.setId("modpacks-back");
        back.getStyleClass().addAll("ghost", "icon-button");
        back.setGraphic(Icon.BACK.node(18));
        back.setMinWidth(Region.USE_PREF_SIZE);
        back.setOnAction(event -> actions.close());
        name.setWrapText(false);
        name.setMinWidth(0);
        tag.setMinWidth(Region.USE_PREF_SIZE);
        tag.setWrapText(false);
        loading.setWrapText(false);
        check.setId("modpacks-check");
        check.getStyleClass().addAll("ghost", "icon-button");
        check.setGraphic(Icon.PULSE.node(18));
        check.setMinWidth(Region.USE_PREF_SIZE);
        check.setOnAction(event -> {
            if (state.open().check() == null) {
                actions.check();
            } else {
                actions.closeCheck();
            }
        });
        history.setId("modpacks-history");
        history.getStyleClass().addAll("ghost", "icon-button");
        history.setGraphic(Icon.CLOCK.node(18));
        history.setMinWidth(Region.USE_PREF_SIZE);
        history.setOnAction(event -> {
            if (state.open().past() == null) {
                actions.history();
            } else {
                actions.closeHistory();
            }
        });
        settings.setId("modpacks-settings");
        settings.getStyleClass().addAll("ghost", "icon-button");
        settings.setGraphic(Icon.SLIDERS.node(18));
        settings.setMinWidth(Region.USE_PREF_SIZE);
        settings.setOnAction(event -> {
            if (state.open().editor() == null) {
                actions.settings();
            } else {
                actions.closeSettings();
            }
        });
        undo.setId("modpacks-undo");
        undo.getStyleClass().addAll("ghost", "icon-button");
        undo.setGraphic(Icon.UNDO.node(18));
        undo.setMinWidth(Region.USE_PREF_SIZE);
        undo.setOnAction(event -> actions.undo());
        updates.setId("modpacks-updates");
        updates.setMinWidth(Region.USE_PREF_SIZE);
        updates.setOnAction(event -> {
            if (state.open().updates().isEmpty()) {
                actions.checkUpdates();
            } else {
                actions.updateAll();
            }
        });
        filter.setId("content-filter");
        HBox.setHgrow(filter, Priority.ALWAYS);
        filter.textProperty().addListener((observable, before, value) -> {
            actions.filter(value);
            installed.filter(value);
        });
        VBox.setVgrow(content, Priority.ALWAYS);
        VBox.setVgrow(installed, Priority.ALWAYS);
        VBox.setVgrow(results, Priority.ALWAYS);
        VBox.setVgrow(split, Priority.ALWAYS);
        VBox.setVgrow(past, Priority.ALWAYS);
        VBox.setVgrow(config, Priority.ALWAYS);
        split.setFillHeight(true);
        page.setMinWidth(UiPrefs.NARROWEST_PANEL);
        // Whatever width is asked for, the list keeps room to be read.
        page.maxWidthProperty().bind(Bindings.max(UiPrefs.NARROWEST_PANEL,
                split.widthProperty().subtract(NARROWEST_LIST + HANDLE)));
        resizable();
        instance = new VBox(14, bar(back, name, tag, Ui.spacer(), loading, check, history, settings, undo, updates), options, warning,
                content);

        VBox.setVgrow(home, Priority.ALWAYS);
        VBox.setVgrow(instance, Priority.ALWAYS);
    }

    /** Saves what is still being typed; closing the window takes no focus away. */
    public void flush() {
        page.leave();
    }

    private void resizable() {
        handle.setId("panel-handle");
        handle.getStyleClass().add("panel-handle");
        handle.setMinWidth(HANDLE);
        handle.setMaxWidth(HANDLE);
        handle.setCursor(Cursor.H_RESIZE);
        handle.setOnMousePressed(event -> {
            dragStart = event.getScreenX();
            startWidth = page.getWidth();
        });
        handle.setOnMouseDragged(event -> {
            var widest = Math.max(UiPrefs.NARROWEST_PANEL, split.getWidth() - NARROWEST_LIST - HANDLE);
            page.setPrefWidth(Math.clamp(startWidth + dragStart - event.getScreenX(), UiPrefs.NARROWEST_PANEL, widest));
        });
        handle.setOnMouseReleased(event -> {
            dragStart = -1;
            prefs.accept(view.prefs().withPanelWidth((int) Math.round(page.getPrefWidth())));
        });
    }

    public void dark(boolean value) {
        dark = value;
    }

    public void update(ViewState view, ModpacksState modpacks) {
        this.view = view;
        var relabel = language != view.settings().language();
        language = view.settings().language();
        messages = view.messages();
        var before = state;
        state = modpacks;
        notice();
        if (modpacks.draft() != null) {
            if (before == null || before.draft() == null) {
                creation.reset();
            }
            creation.update(messages, language.locale(), modpacks.draft(), modpacks.groups(), modpacks.busy());
            show(creation);
            keepFocus(creation);
            return;
        }
        var open = modpacks.open();
        if (open == null) {
            shown = null;
            instanceFilter.setPromptText(messages.get("modpacks.search_instance"));
            name(newInstance, messages.get("modpacks.new"));
            newInstance.setDisable(modpacks.busy());
            name(newGroup, messages.get("groups.new"));
            newGroup.setDisable(modpacks.busy());
            if (before == null || relabel || !before.instances().equals(modpacks.instances())
                    || !before.groups().equals(modpacks.groups())
                    || before.open() != null || before.draft() != null || before.busy() != modpacks.busy()) {
                cards();
            }
            home(relabel);
            show(home);
            keepFocus(section == Home.INSTANCES ? instanceFilter : sections.getChildren().getFirst());
            return;
        }
        editingGroup = false;
        var root = open.instance().root();
        if (!root.equals(shown)) {
            shown = root;
            managingTags = false;
            editingFolder = false;
            filter.clear();
            searched = "";
            search.clear();
            typing.stop();
        }
        header(open, modpacks.busy());
        choices(open, relabel);
        warning(open);
        installed.library(modpacks.library());
        results.library(modpacks.library());
        page.library(modpacks.library());
        installed.grouping(view.prefs().grouping());
        installed.photoSite(view.settings().photos() == Provider.CURSEFORGE
                ? ModRecord.Source.CURSEFORGE
                : ModRecord.Source.MODRINTH);
        installed.update(messages, open, view.prefs().installed(), modpacks.busy());
        filter.setPromptText(messages.count("modpacks.filter", open.installed().size()));
        search.setPromptText(messages.get("modpacks.search_hint"));
        set(options, open.searching()
                ? List.of(choices, search, results.tools())
                : List.of(choices, filter, installed.tools()));
        visible(options, open.pending() == null && open.blocked().isEmpty() && open.chooser() == null && !managingTags && !editingFolder
                && open.past() == null && open.editor() == null && open.check() == null);
        body(open);
        show(instance);
        keepFocus(editingFolder ? folderDialog.field() : !open.blocked().isEmpty() ? blocked
                : open.pending() != null ? install
                : open.chooser() != null ? versions : open.past() != null ? history
                : open.editor() != null ? settings
                : open.check() != null ? check
                : open.searching() ? search : filter);
    }

    private void home(boolean relabel) {
        if (relabel || sections.getChildren().isEmpty()) {
            sections.getChildren().setAll(new SegmentedControl<>("home", List.of(Home.values()), section,
                    value -> messages.get("modpacks.home." + value.name()), value -> {
                        section = value;
                        update(view, state);
                    }));
        }
        if (section == Home.COLLECTIONS) {
            collections.update(messages, state.library(), state.instances(), state.about(), state.busy());
        }
        set(home, List.of(sections, section == Home.COLLECTIONS ? collections
                : editingGroup ? groupDialog : instanceList));
    }

    private void editGroup(InstanceGroups.View group) {
        var name = group == null ? "" : group.name();
        groupDialog.show(messages, messages.get(group == null ? "groups.new" : "groups.edit"), name,
                group == null ? "" : group.color(), group == null ? "" : group.icon(),
                state.groups().stream().map(InstanceGroups.View::name).toList(),
                (newName, color, icon) -> actions.saveInstanceGroup(name, newName, color, icon),
                group == null ? null : () -> actions.deleteInstanceGroup(name));
        openGroupDialog();
    }

    private void editSubgroup(String parent, InstanceGroups.View sub) {
        var id = sub == null ? "" : sub.id();
        groupDialog.show(messages, messages.get(sub == null ? "groups.new_sub" : "groups.edit_sub"),
                sub == null ? "" : sub.name(), sub == null ? "" : sub.color(), sub == null ? "" : sub.icon(),
                List.of(),
                (name, color, icon) -> actions.saveSubgroup(new InstanceGroups.Sub(id, parent, name, color, icon)),
                sub == null ? null : () -> actions.deleteSubgroup(id));
        openGroupDialog();
    }

    private void openGroupDialog() {
        editingGroup = true;
        update(view, state);
        groupDialog.field().requestFocus();
    }

    private void keepFocus(Node fallback) {
        var owner = getScene() == null ? null : getScene().getFocusOwner();
        if (owner != null && (owner.getScene() == null || owner.isDisabled())) {
            fallback.requestFocus();
        }
    }

    private void header(ModpacksState.Open open, boolean busy) {
        name(back, messages.get("modpacks.back"));
        name.setText(open.instance().name());
        tag.setText(version(open.instance()));
        loading.setText(busy ? messages.get("modpacks.loading") : "");
        name(check, messages.get("check.button"));
        // Closing stays possible while the check is still running.
        check.setDisable(busy && open.check() == null);
        name(history, messages.get("history.button"));
        history.setDisable(busy);
        name(settings, messages.get("config.button"));
        settings.setDisable(busy);
        visible(undo, open.undoable() != null);
        if (open.undoable() != null) {
            name(undo, messages.get("modpacks.undo", open.undoable()));
            undo.setDisable(busy);
        }
        var pending = open.updates().size();
        name(updates, pending == 0
                ? messages.get("modpacks.check_updates")
                : messages.get("modpacks.update_all", pending));
        updates.setText(pending == 0 ? "" : Integer.toString(pending));
        updates.setGraphic((pending == 0 ? Icon.REFRESH : Icon.UP).node(18));
        updates.getStyleClass().setAll("button", pending == 0 ? "ghost" : "primary", "icon-button");
        updates.setDisable(busy);
    }

    private void choices(ModpacksState.Open open, boolean relabel) {
        var key = open.searching() + "/" + open.kind();
        if (!relabel && key.equals(choices.getUserData())) {
            return;
        }
        choices.setUserData(key);
        choices.setMinWidth(Region.USE_PREF_SIZE);
        choices.getChildren().setAll(
                new SegmentedControl<>("side", List.of(Side.values()),
                        open.searching() ? Side.SEARCH : Side.INSTALLED,
                        side -> messages.get("modpacks." + side.name().toLowerCase(Locale.ROOT)),
                        side -> actions.searching(side == Side.SEARCH)),
                new SegmentedControl<>("kind", List.of(ContentKind.values()), open.kind(),
                        kind -> messages.get("modpacks.kind." + kind.name()), actions::kind));
    }

    private void warning(ModpacksState.Open open) {
        if (open.warnings().isEmpty()) {
            warning.getChildren().clear();
            visible(warning, false);
            return;
        }
        var text = Ui.label(messages.get("modpacks.needed", String.join(", ", open.warnings())));
        var box = new VBox(text, Ui.button("warning-cancel", upper("modpacks.cancel"), "ghost", false,
                actions::cancel));
        box.getStyleClass().addAll("notice", "error");
        warning.getChildren().setAll(box);
        visible(warning, true);
    }

    private void body(ModpacksState.Open open) {
        var busy = state.busy();
        if (!open.blocked().isEmpty()) {
            blocked.update(messages, language.locale(), open.blocked());
            set(content, List.of(blocked));
            return;
        }
        if (open.pending() != null) {
            install.update(messages, language.locale(), open.pending(),
                    open.kind() == ContentKind.MOD ? open.instance().loader() : Optional.empty(), busy);
            set(content, List.of(install));
            return;
        }
        if (open.chooser() != null) {
            versions.update(messages, language.locale(), open, busy);
            set(content, List.of(versions));
            return;
        }
        versions.forget();
        if (open.past() != null) {
            past.update(messages, language.locale(), open.instance().name(), open.past(), busy);
            set(content, List.of(past));
            return;
        }
        if (open.editor() != null) {
            config.update(messages, open.instance().root(), open.editor(), busy,
                    "error.config_changed".equals(state.messageKey())
                            || "error.config_deleted".equals(state.messageKey()));
            set(content, List.of(config));
            return;
        }
        if (open.check() != null) {
            checkup.update(messages, language.locale(), open, busy);
            set(content, List.of(checkup));
            return;
        }
        if (editingFolder) {
            set(content, List.of(folderDialog));
            return;
        }
        if (managingTags) {
            tags.update(messages, state.library());
            set(content, List.of(tags));
            return;
        }
        Region list;
        if (open.searching()) {
            results.filtersOpen(view.prefs().filtersOpen());
            results.update(messages, language.locale(), open, view.prefs().search(), busy);
            list = results;
        } else {
            list = installed;
        }
        // The widths are fixed by the panel; the list takes what is left.
        list.setMinWidth(0);
        list.setPrefWidth(1);
        HBox.setHgrow(list, Priority.ALWAYS);
        var panel = open.panel();
        if (panel != null && (panel.file() != null || open.page() != null)) {
            page.update(messages, language.locale(), open, busy, dark);
            if (!handle.isPressed() && dragStart < 0) {
                page.setPrefWidth(view.prefs().panelWidth());
            }
            set(split, List.of(list, handle, page));
        } else {
            page.leave();
            set(split, List.of(list));
        }
        set(content, List.of(split));
    }

    private void editFolder(String id) {
        state.open().shelf().folders().stream().filter(folder -> folder.id().equals(id)).findFirst()
                .ifPresent(folder -> {
                    var tagNames = state.library().tags().stream().map(Tag::name).toList();
                    folderDialog.show(messages, folder, installed.categories(), tagNames);
                    editingFolder = true;
                    update(view, state);
                });
    }

    private Optional<Path> chooseIconFile() {
        var chooser = new FileChooser();
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("PNG, JPG, GIF, WebP, SVG",
                "*.png", "*.jpg", "*.jpeg", "*.gif", "*.webp", "*.svg"));
        var window = getScene() == null ? null : getScene().getWindow();
        return Optional.ofNullable(chooser.showOpenDialog(window)).map(File::toPath);
    }

    private void search() {
        typing.stop();
        var text = search.getText().strip();
        if (!text.equals(searched)) {
            searched = text;
            actions.search(text);
        }
    }

    private void imagesArrived() {
        if (state.open() == null && section == Home.COLLECTIONS) {
            collections.imagesArrived();
        }
        results.imagesArrived();
        installed.imagesArrived();
        if (split.getChildren().contains(page)) {
            page.imagesArrived();
        }
    }

    private void cards() {
        if (state == null || messages == null) {
            return;
        }
        cards.update(messages, state.instances(), state.groups(), instanceFilter.getText(), state.busy());
    }

    static String version(Instance instance) {
        var loader = instance.loader().map(chosen -> " " + switch (chosen) {
            case FABRIC -> "Fabric";
            case FORGE -> "Forge";
            case NEOFORGE -> "NeoForge";
            case QUILT -> "Quilt";
        }).orElse("");
        return instance.minecraft() + loader;
    }

    private void notice() {
        var key = state.messageKey();
        if (key == null) {
            notices.getChildren().clear();
            return;
        }
        var text = noticeText(messages, key, state.messageSite(), state.messageArg());
        notices.getChildren().setAll(key.startsWith("error.") ? Ui.notice(text, "error") : Ui.notice(text));
    }

    static String noticeText(Messages messages, String key, ModRecord.Source site, String argument) {
        if (!messages.has(key)) {
            return messages.get("error.server_error");
        }
        return site == null
                ? messages.get(key, argument)
                : SearchPane.notice(messages, site.name().toLowerCase(Locale.ROOT), key.substring("error.".length()));
    }

    private void show(Node section) {
        visible(notices, !notices.getChildren().isEmpty());
        set(this, List.of(notices, section));
    }

    // Replacing a node with itself would still take the focus away from it.
    private static void set(Pane box, List<? extends Node> nodes) {
        if (!box.getChildren().equals(nodes)) {
            box.getChildren().setAll(nodes);
        }
    }

    private static void visible(Node node, boolean visible) {
        node.setVisible(visible);
        node.setManaged(visible);
    }

    private static HBox bar(Node... nodes) {
        var bar = new HBox(nodes);
        bar.getStyleClass().add("bar");
        return bar;
    }

    private static void name(Button button, String text) {
        if (!text.equals(button.getAccessibleText())) {
            button.setAccessibleText(text);
            button.setTooltip(Ui.tip(text));
        }
    }

    private String upper(String key, Object... args) {
        return messages.get(key, args).toUpperCase(language.locale());
    }
}
