package com.birblabs.crows.app.view;

import com.birblabs.crows.core.DataDirs;
import com.birblabs.crows.core.Messages;
import com.birblabs.crows.modpack.ContentKind;
import com.birblabs.crows.modpack.Insight;
import com.birblabs.crows.modpack.Installed;
import com.birblabs.crows.modpack.Instance;
import com.birblabs.crows.modpack.ItemKeys;
import com.birblabs.crows.modpack.ModRecord;
import com.birblabs.crows.modpack.Project;
import com.birblabs.crows.modpack.ProjectRef;
import com.birblabs.crows.modpack.Shelf;
import com.birblabs.crows.modpack.UserLibrary;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.NumberFormat;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.FormatStyle;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javafx.application.Platform;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.MenuButton;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextFormatter;
import javafx.scene.image.ImageView;
import javafx.scene.input.DragEvent;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.scene.web.WebEngine;
import javafx.scene.web.WebView;
import org.jsoup.Jsoup;

final class ModPage extends VBox {
    private enum Part { DETAILS, DESCRIPTION, GALLERY }

    private final ModpackActions actions;
    private final Consumer<URI> openLink;
    private final RemoteImages images;
    private final HBox heading = new HBox(8);
    private final FlowPane links = new FlowPane(8, 8);
    private final HBox parts = new HBox();
    private final VBox body = new VBox();
    private final VBox details = new VBox(12);
    private final Label noteTitle = Ui.label("", "muted", "small");
    private final TextArea note = new TextArea();
    private final VBox noteBox = new VBox(4, noteTitle, note);
    private final ScrollPane detailsPart = new ScrollPane(new VBox(12, noteBox, details));
    private Installed noted;
    private Instance notedIn;
    private Optional<ProjectRef> notedTwin = Optional.empty();
    private final Set<Scene> watched = Collections.newSetFromMap(new WeakHashMap<>());
    private boolean pressing;
    private boolean leaving;
    private boolean saving;
    private final Map<Path, String> unsaved = new HashMap<>();
    private String stored = "";
    private final FlowPane gallery = new FlowPane(10, 10);
    private final ScrollPane galleryPart = new ScrollPane(gallery);
    private WebView web;
    private boolean webFailed;
    private String html = "";
    private boolean activated;
    private Part part = Part.DESCRIPTION;
    private int request = -1;
    private Object partShape;

    private Messages messages;
    private Locale locale;
    private ModpacksState.Open open;
    private ModpacksState.Page page;
    private Installed item;
    private final HBox tags = new HBox(6);
    private Object tagShape;
    private UserLibrary library = UserLibrary.empty();
    private Runnable onFirstTag = () -> {};
    private Runnable onTags = () -> {};
    private boolean busy;
    private boolean dark = true;

    ModPage(ModpackActions actions, Consumer<URI> openLink, RemoteImages images) {
        this.actions = actions;
        this.openLink = openLink;
        this.images = images;
        getStyleClass().add("mod-page");
        heading.setAlignment(Pos.CENTER_LEFT);
        parts.setAlignment(Pos.CENTER_LEFT);
        for (var scroll : List.of(detailsPart, galleryPart)) {
            scroll.setFitToWidth(true);
            VBox.setVgrow(scroll, Priority.ALWAYS);
        }
        VBox.setVgrow(body, Priority.ALWAYS);
        tags.setAlignment(Pos.CENTER_LEFT);
        getChildren().addAll(heading, tags, links, parts, body);
        note.setId("page-note");
        note.setWrapText(true);
        note.setPrefRowCount(3);
        note.setMinHeight(USE_PREF_SIZE);
        note.setTextFormatter(new TextFormatter<String>(ModPage::withinLimit));
        note.focusedProperty().addListener((observable, before, focused) -> {
            if (focused) {
                watch(note.getScene());
            } else if (pressing) {
                leaving = true;
            } else {
                leave();
            }
        });
    }

    void update(Messages messages, Locale locale, ModpacksState.Open open, boolean busy, boolean dark) {
        var panel = open.panel();
        var before = page;
        var repaint = dark != this.dark || before == null;
        this.messages = messages;
        this.locale = locale;
        this.open = open;
        this.busy = busy;
        this.dark = dark;
        page = open.page();
        item = open.installed().stream().filter(found -> found.file().equals(panel.file())).findFirst().orElse(null);
        var available = page == null && ref() == null
                ? List.of(Part.DETAILS)
                : List.of(Part.values());
        if (panel.request() != request) {
            request = panel.request();
            part = panel.details() ? Part.DETAILS : Part.DESCRIPTION;
        }
        if (!available.contains(part)) {
            part = Part.DETAILS;
        }
        var shape = List.of(request, locale, available);
        if (!shape.equals(partShape)) {
            partShape = shape;
            parts.getChildren().setAll(new SegmentedControl<>("page", available, part,
                    value -> messages.get("modpacks.tab." + value.name()), value -> {
                        part = value;
                        show(false);
                    }));
        }
        heading();
        tagLine();
        links();
        details();
        gallery();
        show(repaint);
        note();
    }

    // Saving redraws the screen: between a press and its release that would swallow the click.
    private void watch(Scene scene) {
        if (scene == null || !watched.add(scene)) {
            return;
        }
        scene.addEventFilter(MouseEvent.MOUSE_PRESSED, event -> pressing = true);
        scene.addEventFilter(MouseEvent.MOUSE_RELEASED, event -> released());
        // A drag ends without a release.
        scene.addEventFilter(DragEvent.DRAG_DONE, event -> released());
    }

    private void released() {
        pressing = false;
        if (leaving) {
            leaving = false;
            Platform.runLater(this::leave);
        }
    }

    private static TextFormatter.Change withinLimit(TextFormatter.Change change) {
        var room = Shelf.NOTE_LIMIT - (change.getControlNewText().length() - change.getText().length());
        if (change.getText().length() > room) {
            change.setText(change.getText().substring(0, Math.max(0, room)));
            var end = change.getRangeStart() + change.getText().length();
            change.selectRange(end, end);
        }
        return change;
    }

    /** Saves what was typed about the item shown, if it changed. */
    void leave() {
        var typed = note.getText().strip();
        // Saving redraws the screen, which may come back here.
        if (noted != null && !saving && !typed.equals(stored) && save(notedIn, noted, notedTwin, typed)) {
            stored = typed;
        }
    }

    // What could not be written is kept, and shown again with its item.
    private boolean save(Instance owner, Installed target, Optional<ProjectRef> twin, String text) {
        var was = saving;
        saving = true;
        try {
            var saved = actions.note(owner, target, twin, text);
            if (saved) {
                unsaved.remove(named(target));
            } else {
                unsaved.put(named(target), text);
            }
            return saved;
        } finally {
            saving = was;
        }
    }

    // The same whether the item is turned on or off.
    private static Path named(Installed target) {
        return target.file().resolveSibling(target.filename());
    }

    private void note() {
        noteBox.setVisible(item != null);
        noteBox.setManaged(item != null);
        noteTitle.setText(messages.get("details.note"));
        note.setPromptText(messages.get("details.note_hint"));
        note.setAccessibleText(messages.get("details.note"));
        var twin = item == null ? Optional.<ProjectRef>empty()
                : Optional.ofNullable(open.twins().get(item.file()));
        var saved = item == null ? "" : open.shelf().noteOf(ItemKeys.read(item, twin));
        // A toggle or an update renames the file of the item that is still shown.
        if (item != null && noted != null && (item.file().equals(noted.file())
                || !Collections.disjoint(ItemKeys.read(item, twin), ItemKeys.read(noted, notedTwin)))) {
            noted = item;
            notedTwin = twin;
            if (!saved.equals(stored)) {
                if (note.getText().strip().equals(stored)) {
                    note.setText(saved);
                }
                stored = saved;
            }
            return;
        }
        var left = noted;
        var leftIn = notedIn;
        var leftTwin = notedTwin;
        var typed = note.getText().strip();
        var changed = left != null && !typed.equals(stored);
        noted = item;
        notedIn = open.instance();
        notedTwin = twin;
        stored = saved;
        note.setText(item == null ? saved : unsaved.getOrDefault(named(item), saved));
        // Last, because saving redraws the screen, this panel included.
        if (changed) {
            save(leftIn, left, leftTwin, typed);
        }
    }

    void library(UserLibrary kept) {
        library = kept;
    }

    void onFirstTag(Runnable listener) {
        onFirstTag = listener;
    }

    void onTags(Runnable listener) {
        onTags = listener;
    }

    // Only what is installed here can be tagged from the panel.
    private void tagLine() {
        tags.setVisible(item != null);
        tags.setManaged(item != null);
        if (item == null) {
            return;
        }
        var now = List.of(messages, item, Optional.ofNullable(open.twins().get(item.file())), library);
        if (now.equals(tagShape)) {
            return;
        }
        tagShape = now;
        var tagging = new TagChips.Tagging(library, found -> Optional.ofNullable(open.twins().get(found.file())),
                actions, onFirstTag, onTags);
        var menu = new MenuButton();
        menu.setId("page-tags");
        menu.getStyleClass().add("tool");
        menu.setGraphic(Icon.TAG.node(16));
        menu.setAccessibleText(messages.get("tags.title"));
        menu.setTooltip(Ui.tip(messages.get("tags.title")));
        menu.getItems().setAll(tagging.menu(List.of(item), messages));
        tags.getChildren().setAll(menu);
        tagging.of(item).forEach(tag -> tags.getChildren().add(TagChips.chip(tag)));
    }

    void imagesArrived() {
        if (open != null && open.panel() != null) {
            heading();
            gallery();
        }
    }

    private ProjectRef ref() {
        if (page != null) {
            return page.project().ref();
        }
        return item == null ? null : item.record()
                .filter(record -> record.source() != ModRecord.Source.NONE)
                .map(ModRecord::ref)
                .orElse(null);
    }

    private Optional<ProjectRef> other() {
        if (page != null) {
            return page.other();
        }
        return Optional.ofNullable(item == null ? null : open.twins().get(item.file()));
    }

    private void heading() {
        var project = page == null ? null : page.project();
        var title = project != null ? project.title() : item != null ? item.title() : "";
        var under = project != null
                ? String.join(" | ", facts(messages, locale, project))
                : item != null ? item.filename() : "";
        var known = ref() == null ? null : open.about().get(ref());
        var icon = project != null ? project.iconUrl() : known != null ? known.iconUrl() : "";
        var text = new VBox(Ui.label(title, "heading"), Ui.label(under, "muted", "small"));
        text.setMinWidth(0);
        HBox.setHgrow(text, Priority.ALWAYS);
        heading.getChildren().setAll(Pictures.tile(title, images.get(icon), 40), text);
        var ref = ref();
        if (ref != null) {
            heading.getChildren().add(Ui.icon("page-versions", Icon.SWAP, messages.get("mod.change_version"), "ghost",
                    busy, () -> actions.versions(ref, other())));
            var installed = installedVersion(open, ref) != null;
            if (!installed && item == null) {
                heading.getChildren().add(Ui.icon("page-install", Icon.DOWN, messages.get("modpacks.install"),
                        "primary", busy, () -> actions.install(ref, null)));
            }
        }
        heading.getChildren().add(Ui.icon("page-close", Icon.X, messages.get("modpacks.close"), "ghost", false,
                actions::closePage));
    }

    // CurseForge tells neither how many follow a project nor its license.
    static List<String> facts(Messages messages, Locale locale, Project project) {
        var modrinth = project.source() == ModRecord.Source.MODRINTH;
        var updated = date(locale, project.updated());
        return Stream.of(
                        project.author().isBlank() ? "" : messages.get("modpacks.by", project.author()),
                        messages.get("modpacks.downloads",
                                NumberFormat.getIntegerInstance(locale).format(project.downloads())),
                        modrinth ? messages.get("modpacks.followers",
                                NumberFormat.getIntegerInstance(locale).format(project.followers())) : "",
                        !modrinth || project.license().isBlank()
                                ? ""
                                : messages.get("modpacks.license", project.license()),
                        updated.isEmpty() ? "" : messages.get("modpacks.updated", updated),
                        String.join(", ", project.categories()))
                .filter(fact -> !fact.isEmpty())
                .toList();
    }

    static String address(Project project, ContentKind kind) {
        return project.source() == ModRecord.Source.MODRINTH
                ? "https://modrinth.com/" + kind.projectType() + "/" + project.slug()
                : project.links().getOrDefault("website", "");
    }

    static String installedVersion(ModpacksState.Open open, ProjectRef project) {
        return open.installed().stream()
                .flatMap(found -> found.record().stream())
                .filter(record -> record.ref().equals(project))
                .map(ModRecord::versionId)
                .findFirst()
                .orElse(null);
    }

    static String date(Locale locale, String instant) {
        try {
            return DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
                    .withZone(ZoneId.systemDefault()).format(Instant.parse(instant));
        } catch (DateTimeParseException e) {
            return "";
        }
    }

    static String plain(String html) {
        return Jsoup.parseBodyFragment(html).body().wholeText().strip();
    }

    private void links() {
        links.getChildren().clear();
        if (page == null) {
            return;
        }
        var project = page.project();
        if (page.other().isPresent()) {
            var sides = SegmentedControl.icons("provider-side",
                    List.of(ModRecord.Source.MODRINTH, ModRecord.Source.CURSEFORGE), project.source(), Badges::name,
                    ModPage::logo, value -> actions.viewOther());
            sides.setDisable(busy);
            links.getChildren().add(sides);
        }
        var site = address(project, open.kind());
        if (!site.isEmpty()) {
            var name = messages.get(project.source() == ModRecord.Source.MODRINTH
                    ? "modpacks.open_modrinth"
                    : "modpacks.open_curseforge");
            links.getChildren().add(Ui.icon("page-site", Icon.GLOBE, name, "ghost", false, () -> open(site)));
        }
        for (var name : List.of("source", "issues", "wiki", "discord")) {
            var url = project.links().get(name);
            if (url != null) {
                links.getChildren().add(Ui.button(null, messages.get("modpacks.link." + name), "link", false,
                        () -> open(url)));
            }
        }
    }

    static Icon logo(ModRecord.Source source) {
        return source == ModRecord.Source.CURSEFORGE ? Icon.CURSEFORGE : Icon.MODRINTH;
    }

    private void open(String url) {
        try {
            var uri = URI.create(url);
            if ("https".equals(uri.getScheme()) || "http".equals(uri.getScheme())) {
                openLink.accept(uri);
            }
        } catch (IllegalArgumentException e) {
            // Not an address a browser could take.
        }
    }

    private void details() {
        details.getChildren().clear();
        if (item == null) {
            if (page != null) {
                facts(messages, locale, page.project())
                        .forEach(fact -> details.getChildren().add(Ui.label(fact)));
            }
            return;
        }
        field("details.file", item.directory() ? item.filename() : item.filename() + size(item.file()));
        item.record().ifPresent(record -> {
            field("details.version", record.versionNumber());
            field("details.type", translated("modpacks.type.", record.releaseType()));
            field("details.minecraft", String.join(", ", record.gameVersions()));
            field("details.loader", String.join(", ", record.loaders()));
            field("details.side", translated("details.side.", record.side()));
            field("details.locked", messages.get(record.locked() ? "filter.yes" : "filter.no"));
            sources(record.source(), open.twins().get(item.file()));
        });
        var facts = open.facts().get(item.file());
        if (facts != null) {
            links("details.required", facts.required(), true);
            links("details.optional", facts.optional(), true);
            section("details.dependents", facts.dependents().stream()
                    .<Node>map(file -> Ui.label(title(file)))
                    .toList());
            links("details.incompatible", facts.incompatible(), false);
        }
    }

    private String size(Path file) {
        try {
            var format = NumberFormat.getNumberInstance(locale);
            format.setMaximumFractionDigits(1);
            var bytes = Files.size(file);
            return " (" + (bytes < 1_000_000
                    ? format.format(bytes / 1_000.0) + " kB"
                    : format.format(bytes / 1_000_000.0) + " MB") + ")";
        } catch (IOException e) {
            return "";
        }
    }

    private String translated(String prefix, String value) {
        return messages.has(prefix + value) ? messages.get(prefix + value) : value;
    }

    private String title(Path file) {
        return open.installed().stream()
                .filter(found -> found.file().equals(file))
                .map(Installed::title)
                .findFirst()
                .orElseGet(() -> file.getFileName().toString());
    }

    private void field(String key, String value) {
        if (!value.isBlank()) {
            var row = new VBox(Ui.label(messages.get(key), "muted", "small"), Ui.label(value));
            details.getChildren().add(row);
        }
    }

    private void sources(ModRecord.Source from, ProjectRef twin) {
        if (from == ModRecord.Source.NONE) {
            return;
        }
        var marks = new HBox(8, ItemTable.site(from, false));
        if (twin != null && twin.source() != from) {
            marks.getChildren().add(ItemTable.site(twin.source(), true));
        }
        details.getChildren().add(new VBox(Ui.label(messages.get("details.sources"), "muted", "small"), marks));
    }

    // Declared incompatibilities are only a problem when the other mod is there.
    private void links(String key, List<Insight.Link> links, boolean needed) {
        var rows = new ArrayList<Node>();
        for (var link : links) {
            var name = Ui.label(link.title().equals(link.project().id())
                    ? messages.get("details.unnamed", Badges.name(link.project().source()), link.project().id())
                    : link.title());
            name.setMinWidth(0);
            HBox.setHgrow(name, Priority.ALWAYS);
            name.setMaxWidth(Double.MAX_VALUE);
            var state = Ui.label(messages.get("details.state." + link.state().name()), "small");
            state.setMinWidth(USE_PREF_SIZE);
            var wrong = needed
                    ? link.state() == Insight.State.MISSING || link.state() == Insight.State.DISABLED
                    : link.state() == Insight.State.INSTALLED;
            state.getStyleClass().add(wrong && !key.equals("details.optional") ? "warning-text" : "muted");
            var row = new HBox(8, name, state);
            row.setAlignment(Pos.CENTER_LEFT);
            if (needed && link.state() == Insight.State.MISSING) {
                row.getChildren().add(Ui.icon("install-dependency-" + link.project().id(), Icon.DOWN,
                        messages.get("modpacks.install"), "ghost", busy,
                        () -> actions.install(link.project(), null)));
            }
            rows.add(row);
        }
        section(key, rows);
    }

    private void section(String key, List<? extends Node> rows) {
        if (rows.isEmpty()) {
            return;
        }
        var section = new VBox(4, Ui.label(messages.get(key), "muted", "small"));
        section.getChildren().addAll(rows);
        details.getChildren().add(section);
    }

    private void show(boolean repaint) {
        var node = switch (part) {
            case DETAILS -> detailsPart;
            case DESCRIPTION -> description(repaint);
            case GALLERY -> galleryPart;
        };
        if (body.getChildren().size() != 1 || body.getChildren().getFirst() != node) {
            body.getChildren().setAll(node);
        }
    }

    private Node description(boolean repaint) {
        if (page == null) {
            return Ui.label(messages.get(busy ? "modpacks.loading" : "details.no_description"), "muted");
        }
        var project = page.project();
        var text = project.body().isBlank() ? project.description() : project.body();
        var forge = project.source() == ModRecord.Source.CURSEFORGE;
        var next = forge ? DescriptionHtml.renderHtml(text, dark) : DescriptionHtml.render(text, dark);
        if (web == null && !webFailed) {
            try {
                web = webView();
            } catch (Throwable e) {
                // Some systems miss the libraries of the web engine; the text is still readable.
                e.printStackTrace();
                webFailed = true;
            }
        }
        if (web == null) {
            var plain = new ScrollPane(Ui.label(forge ? plain(text) : text));
            plain.setFitToWidth(true);
            VBox.setVgrow(plain, Priority.ALWAYS);
            return plain;
        }
        if (repaint || !next.equals(html)) {
            html = next;
            activated = false;
            web.getEngine().loadContent(html);
        }
        return web;
    }

    private WebView webView() {
        var view = new WebView();
        view.setContextMenuEnabled(false);
        view.setMinWidth(0);
        view.setPrefWidth(1);
        VBox.setVgrow(view, Priority.ALWAYS);
        var engine = view.getEngine();
        engine.setJavaScriptEnabled(false);
        engine.setUserDataDirectory(DataDirs.current().root().resolve("webview").toFile());
        view.addEventFilter(MouseEvent.MOUSE_PRESSED, event -> activated = true);
        view.addEventFilter(KeyEvent.KEY_PRESSED, event -> activated |= event.getCode() == KeyCode.ENTER);
        // Following a link would replace the description; it opens in the browser instead.
        engine.locationProperty().addListener((observable, before, location) -> {
            if (location != null && !location.isEmpty() && !location.equals("about:blank")) {
                follow(location);
                Platform.runLater(() -> {
                    engine.getLoadWorker().cancel();
                    engine.loadContent(html);
                });
            }
        });
        engine.setCreatePopupHandler(features -> {
            var popup = new WebEngine();
            popup.setJavaScriptEnabled(false);
            popup.locationProperty().addListener((observable, before, location) -> {
                follow(location);
                Platform.runLater(() -> popup.getLoadWorker().cancel());
            });
            return popup;
        });
        return view;
    }

    // The page may try to move on by itself: only the reader can send the browser somewhere.
    private void follow(String url) {
        if (activated) {
            activated = false;
            open(url);
        }
    }

    private void gallery() {
        gallery.getChildren().clear();
        if (page != null) {
            for (var url : page.project().gallery()) {
                var image = images.get(url);
                if (image != null) {
                    var view = new ImageView(image);
                    view.setFitWidth(260);
                    view.setPreserveRatio(true);
                    gallery.getChildren().add(view);
                }
            }
        }
        if (gallery.getChildren().isEmpty()) {
            gallery.getChildren().add(Ui.label(messages.get(page != null && page.project().gallery().isEmpty()
                    ? "modpacks.no_gallery"
                    : "modpacks.loading"), "muted"));
        }
    }
}
