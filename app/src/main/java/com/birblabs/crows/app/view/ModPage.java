package com.birblabs.crows.app.view;

import com.birblabs.crows.core.DataDirs;
import com.birblabs.crows.core.Messages;
import com.birblabs.crows.modpack.ModRecord;
import com.birblabs.crows.modpack.ProjectRef;
import com.birblabs.crows.modpack.Project;
import com.birblabs.crows.modpack.ProjectVersion;
import java.net.URI;
import java.text.NumberFormat;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.FormatStyle;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javafx.application.Platform;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextArea;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.scene.web.WebEngine;
import javafx.scene.web.WebView;

/** What is known about one project: its description, pictures, versions and links. */
final class ModPage extends VBox {
    private enum Part { DESCRIPTION, GALLERY, VERSIONS }

    private final ModpackActions actions;
    private final Consumer<URI> openLink;
    private final RemoteImages images;
    private final HBox heading = new HBox(12);
    private final FlowPane links = new FlowPane(8, 8);
    private final HBox parts = new HBox();
    private final VBox body = new VBox();
    private final ListView<ProjectVersion> versions = new ListView<>();
    private final TextArea changelog = new TextArea();
    private final VBox versionsPart = new VBox(8, versions, changelog);
    private final FlowPane gallery = new FlowPane(10, 10);
    private final ScrollPane galleryPart = new ScrollPane(gallery);
    private WebView web;
    private boolean webFailed;
    private String html = "";
    private boolean activated;
    private Part part = Part.DESCRIPTION;

    private Messages messages;
    private Locale locale;
    private ModpacksState.Open open;
    private ModpacksState.Page page;
    private boolean busy;
    private boolean dark = true;
    private boolean closable;

    ModPage(ModpackActions actions, Consumer<URI> openLink, RemoteImages images) {
        this.actions = actions;
        this.openLink = openLink;
        this.images = images;
        getStyleClass().add("mod-page");
        heading.setAlignment(Pos.CENTER_LEFT);
        versions.setCellFactory(view -> new VersionRow());
        versions.getSelectionModel().selectedItemProperty()
                .addListener((observable, before, selected) -> changelog(selected));
        changelog.setEditable(false);
        changelog.setWrapText(true);
        changelog.setPrefRowCount(6);
        VBox.setVgrow(versions, Priority.ALWAYS);
        galleryPart.setFitToWidth(true);
        VBox.setVgrow(galleryPart, Priority.ALWAYS);
        VBox.setVgrow(versionsPart, Priority.ALWAYS);
        VBox.setVgrow(body, Priority.ALWAYS);
        getChildren().addAll(heading, links, parts, body);
    }

    void update(Messages messages, Locale locale, ModpacksState.Open open, boolean busy, boolean dark,
            boolean closable) {
        var fresh = page == null || !page.project().ref().equals(open.page().project().ref());
        var relabel = !locale.equals(this.locale);
        var repaint = fresh || dark != this.dark;
        this.messages = messages;
        this.locale = locale;
        this.open = open;
        this.busy = busy;
        this.dark = dark;
        this.closable = closable;
        var changed = page != open.page();
        page = open.page();
        if (fresh) {
            part = Part.DESCRIPTION;
            changelog.clear();
        }
        if (changed) {
            versions.getItems().setAll(page.versions());
            gallery();
        }
        heading();
        links();
        if (fresh || relabel) {
            parts.getChildren().setAll(new SegmentedControl<>("page", List.of(Part.values()), part,
                    value -> messages.get("modpacks.tab." + value.name()), value -> {
                        part = value;
                        show(false);
                    }));
        }
        versions.setPlaceholder(Ui.label(messages.get("modpacks.no_versions"), "muted"));
        versions.refresh();
        show(repaint);
    }

    void imagesArrived() {
        if (page != null) {
            heading();
            gallery();
        }
    }

    private void heading() {
        var project = page.project();
        var title = Ui.label(project.title(), "heading");
        var facts = Stream.of(
                        project.author().isBlank() ? "" : messages.get("modpacks.by", project.author()),
                        messages.get("modpacks.downloads",
                                NumberFormat.getIntegerInstance(locale).format(project.downloads())),
                        messages.get("modpacks.followers",
                                NumberFormat.getIntegerInstance(locale).format(project.followers())),
                        project.license().isBlank() ? "" : messages.get("modpacks.license", project.license()),
                        date(project.updated()).isEmpty()
                                ? ""
                                : messages.get("modpacks.updated", date(project.updated())),
                        String.join(", ", project.categories()))
                .filter(fact -> !fact.isEmpty())
                .collect(Collectors.joining(" | "));
        var text = new VBox(title, Ui.label(facts, "muted", "small"));
        text.setMinWidth(0);
        HBox.setHgrow(text, Priority.ALWAYS);
        var installed = installedVersion(project.ref()) != null;
        var install = Ui.button("page-install",
                upper(installed ? "modpacks.installed_already" : "modpacks.install"), "primary", busy || installed,
                () -> actions.install(project.ref(), null));
        heading.getChildren().setAll(Pictures.tile(project.title(), images.get(project.iconUrl()), 48), text, install);
        if (closable) {
            heading.getChildren().add(Ui.button("page-close", upper("modpacks.close"), "ghost", false,
                    actions::closePage));
        }
    }

    private void links() {
        var project = page.project();
        links.getChildren().clear();
        for (var name : List.of("source", "issues", "wiki", "discord")) {
            var url = project.links().get(name);
            if (url != null) {
                links.getChildren().add(link(messages.get("modpacks.link." + name), url));
            }
        }
        links.getChildren().add(link(messages.get("modpacks.open_modrinth"),
                "https://modrinth.com/" + open.kind().projectType() + "/" + project.slug()));
    }

    private Node link(String text, String url) {
        return Ui.button(null, text, "link", false, () -> open(url));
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

    private void show(boolean repaint) {
        var node = switch (part) {
            case DESCRIPTION -> description(repaint);
            case GALLERY -> galleryPart;
            case VERSIONS -> versionsPart;
        };
        if (body.getChildren().size() != 1 || body.getChildren().getFirst() != node) {
            body.getChildren().setAll(node);
        }
    }

    private Node description(boolean repaint) {
        var project = page.project();
        var text = project.body().isBlank() ? project.description() : project.body();
        var next = DescriptionHtml.render(text, dark);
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
            var plain = new ScrollPane(Ui.label(text));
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
        for (var url : page.project().gallery()) {
            var image = images.get(url);
            if (image != null) {
                var view = new ImageView(image);
                view.setFitWidth(260);
                view.setPreserveRatio(true);
                gallery.getChildren().add(view);
            }
        }
        if (gallery.getChildren().isEmpty()) {
            gallery.getChildren().add(Ui.label(messages.get(page.project().gallery().isEmpty()
                    ? "modpacks.no_gallery"
                    : "modpacks.loading"), "muted"));
        }
    }

    private void changelog(ProjectVersion version) {
        if (messages != null) {
            changelog.setText(version == null || version.changelog().isBlank()
                    ? messages.get("modpacks.no_changelog")
                    : version.changelog());
        }
    }

    private String installedVersion(ProjectRef project) {
        return open.installed().stream()
                .flatMap(item -> item.record().stream())
                .filter(record -> record.ref().equals(project))
                .map(ModRecord::versionId)
                .findFirst()
                .orElse(null);
    }

    private String date(String instant) {
        try {
            return DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
                    .withZone(ZoneId.systemDefault()).format(Instant.parse(instant));
        } catch (DateTimeParseException e) {
            return "";
        }
    }

    private String upper(String key) {
        return messages.get(key).toUpperCase(locale);
    }

    private final class VersionRow extends ListCell<ProjectVersion> {
        VersionRow() {
            setPrefWidth(0);
        }

        @Override
        protected void updateItem(ProjectVersion version, boolean empty) {
            super.updateItem(version, empty);
            setText(null);
            if (empty || version == null) {
                setGraphic(null);
                return;
            }
            var number = new Label(version.number());
            var details = new Label(Stream.of(
                            messages.has("modpacks.type." + version.type())
                                    ? messages.get("modpacks.type." + version.type())
                                    : version.type(),
                            date(version.published()),
                            String.join(", ", version.loaders()),
                            String.join(", ", version.gameVersions()))
                    .filter(fact -> !fact.isEmpty())
                    .collect(Collectors.joining(" | ")));
            details.getStyleClass().addAll("muted", "small");
            var text = new VBox(number, details);
            text.setMinWidth(0);
            HBox.setHgrow(text, Priority.ALWAYS);
            var project = new ProjectRef(version.source(), version.projectId());
            var current = version.id().equals(installedVersion(project));
            var install = Ui.button(null, messages.get(current ? "modpacks.installed_already" : "modpacks.install"),
                    "ghost", busy || current, () -> actions.install(project, version.id()));
            install.getStyleClass().add("compact");
            var row = new HBox(10, text, install);
            row.setAlignment(Pos.CENTER_LEFT);
            setGraphic(row);
        }
    }
}
