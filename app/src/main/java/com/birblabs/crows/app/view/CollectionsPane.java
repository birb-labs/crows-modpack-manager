package com.birblabs.crows.app.view;

import com.birblabs.crows.core.Messages;
import com.birblabs.crows.modpack.Catalog;
import com.birblabs.crows.modpack.ContentKind;
import com.birblabs.crows.modpack.ModCollection;
import com.birblabs.crows.modpack.ProjectRef;
import com.birblabs.crows.modpack.UserLibrary;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.image.Image;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/** The collections, and what is in the one that was opened. */
final class CollectionsPane extends VBox {
    private static final double CARD_HEIGHT = 70;

    private final OrganizeActions actions;
    private final Function<String, Image> images;
    private final NameBar naming = new NameBar();
    private final TextField description = new TextField();
    // Kept between redraws, so a name or a description being typed stays put.
    private final HBox header = new HBox(10);
    private final HBox kinds = new HBox();
    private final ScrollPane scroll = new ScrollPane();
    private final MenuButton install = new MenuButton();
    private Messages messages;
    private UserLibrary library = UserLibrary.empty();
    private List<ModpacksState.Summary> instances = List.of();
    private Map<ProjectRef, Catalog.About> about = Map.of();
    private boolean busy;
    private String open = "";
    private ContentKind kind = ContentKind.MOD;
    private String described = "";
    private Object cardsShape;
    private Object headerShape;
    private Object kindsShape;
    private Object installShape;
    private Object rowsShape;

    CollectionsPane(OrganizeActions actions, Function<String, Image> images) {
        super(14);
        this.actions = actions;
        this.images = images;
        description.setId("collection-description");
        description.setOnAction(event -> describe());
        description.focusedProperty().addListener((observable, before, focused) -> {
            if (!focused) {
                describe();
            }
        });
        header.setAlignment(Pos.CENTER_LEFT);
        install.setId("collection-install");
        install.getStyleClass().add("tool");
        install.setMinWidth(Region.USE_PREF_SIZE);
        scroll.setFitToWidth(true);
        VBox.setVgrow(scroll, Priority.ALWAYS);
        VBox.setVgrow(this, Priority.ALWAYS);
    }

    void update(Messages messages, UserLibrary library, List<ModpacksState.Summary> instances,
            Map<ProjectRef, Catalog.About> about, boolean busy) {
        this.messages = messages;
        this.library = library;
        this.instances = instances;
        this.about = about;
        this.busy = busy;
        draw();
    }

    void imagesArrived() {
        rowsShape = null;
        if (messages != null) {
            draw();
        }
    }

    private Optional<ModCollection> opened() {
        return library.collections().stream().filter(found -> found.id().equals(open)).findFirst();
    }

    // Each part is built again only when what it shows changes, or an open menu, an armed delete and a
    // name being typed would be lost.
    private void draw() {
        var collection = opened();
        if (collection.isEmpty() && !open.isEmpty()) {
            open = "";
            forget();
        }
        collection.ifPresentOrElse(this::inside, this::all);
    }

    private void forget() {
        cardsShape = null;
        headerShape = null;
        kindsShape = null;
        installShape = null;
        rowsShape = null;
    }

    private void show(String id) {
        open = id;
        kind = ContentKind.MOD;
        naming.close();
        forget();
        if (!id.isEmpty()) {
            described = opened().map(ModCollection::description).orElse("");
            description.setText(described);
            actions.describeEntries(id);
        }
        draw();
        // The button that was pressed is gone; without this the focus would jump to the side menu.
        if (!id.isEmpty()) {
            header.getChildren().getFirst().requestFocus();
        }
    }

    private void all() {
        var now = List.of(messages, library.collections());
        if (now.equals(cardsShape)) {
            return;
        }
        cardsShape = now;
        var cards = new FlowPane(14, 14);
        cards.getStyleClass().add("cards");
        var add = new Button(messages.get("collections.new"), Icon.PLUS.node(18));
        add.setId("new-collection");
        add.getStyleClass().add("instance-card");
        add.setPrefWidth(300);
        add.setMinHeight(CARD_HEIGHT);
        add.setMaxHeight(CARD_HEIGHT);
        add.setOnAction(event -> naming.ask(messages, messages.get("collections.name"),
                messages.get("collections.new_name"), actions::createCollection));
        cards.getChildren().add(add);
        library.collections().stream()
                .sorted(Comparator.comparing(ModCollection::name, String.CASE_INSENSITIVE_ORDER))
                .forEach(collection -> cards.getChildren().add(card(collection)));
        scroll.setContent(cards);
        place(naming, scroll);
    }

    private void place(Node... nodes) {
        if (!getChildren().equals(List.of(nodes))) {
            getChildren().setAll(nodes);
        }
    }

    private Button card(ModCollection collection) {
        var title = new Label(collection.name());
        title.setMnemonicParsing(false);
        var details = new Label(messages.count("collections.count", collection.entries().size()));
        details.getStyleClass().addAll("muted", "small");
        var text = new VBox(title, details);
        text.setMinWidth(0);
        var card = new Button();
        card.setId("collection-" + collection.id());
        card.setAccessibleText(collection.name());
        card.getStyleClass().add("instance-card");
        card.setGraphic(text);
        card.setPrefWidth(300);
        card.setMaxWidth(300);
        card.setMinHeight(CARD_HEIGHT);
        card.setMaxHeight(CARD_HEIGHT);
        card.setOnAction(event -> show(collection.id()));
        return card;
    }

    private void inside(ModCollection collection) {
        head(collection);

        description.setPromptText(messages.get("collections.description"));
        description.setAccessibleText(messages.get("collections.description"));
        if (!description.isFocused()) {
            described = collection.description();
            if (!described.equals(description.getText())) {
                description.setText(described);
            }
        }

        var bar = List.of(messages, open);
        if (!bar.equals(kindsShape)) {
            kindsShape = bar;
            kinds.getChildren().setAll(new SegmentedControl<>("collection-kind", List.of(ContentKind.values()), kind,
                    value -> messages.get("modpacks.kind." + value.name()), value -> {
                        kind = value;
                        draw();
                    }));
        }

        installMenu(collection);
        rows(collection);
        place(naming, header, description, kinds, scroll);
    }

    private void head(ModCollection collection) {
        var now = List.of(messages, collection.id(), collection.name());
        if (now.equals(headerShape)) {
            return;
        }
        headerShape = now;
        var back = Ui.icon("collection-back", Icon.BACK, messages.get("collections.back"), "ghost", false,
                () -> show(""));
        var title = Ui.label(collection.name(), "heading");
        title.setWrapText(false);
        title.setMinWidth(0);
        var rename = Ui.icon("collection-rename", Icon.PENCIL, messages.get("collections.rename"), "ghost", false,
                () -> naming.ask(messages, messages.get("collections.name"), collection.name(),
                        name -> actions.renameCollection(collection.id(), name)));
        var delete = Ui.confirmedIcon("collection-delete", Icon.TRASH, messages.get("collections.delete"),
                messages.get("collections.delete_confirm"), false, () -> actions.deleteCollection(collection.id()));
        header.getChildren().setAll(back, title, Ui.spacer(), install, rename, delete);
    }

    private void installMenu(ModCollection collection) {
        var id = collection.id();
        var content = kind;
        var now = List.of(messages, id, content, instances);
        if (!now.equals(installShape)) {
            installShape = now;
            install.setText(messages.get("collections.install"));
            var entries = new ArrayList<MenuItem>();
            for (var summary : instances) {
                var instance = summary.instance();
                var vanilla = content == ContentKind.MOD && instance.loader().isEmpty();
                var entry = new MenuItem(
                        vanilla ? messages.get("collections.no_loader", instance.name()) : instance.name());
                entry.setId("collection-install-" + instance.root().getFileName());
                entry.setMnemonicParsing(false);
                entry.setDisable(vanilla);
                entry.setOnAction(event -> actions.installCollection(id, content, instance));
                entries.add(entry);
            }
            install.getItems().setAll(entries);
        }
        install.setDisable(busy || instances.isEmpty()
                || collection.entries().stream().noneMatch(entry -> entry.kind() == content));
    }

    private void rows(ModCollection collection) {
        var known = collection.entries().stream().map(entry -> about.get(entry.ref())).toList();
        var now = Arrays.asList(messages, open, kind, collection.entries(), known);
        if (now.equals(rowsShape)) {
            return;
        }
        rowsShape = now;
        var rows = new VBox();
        collection.entries().stream()
                .filter(entry -> entry.kind() == kind)
                .sorted(Comparator.comparing((ModCollection.Entry entry) -> title(entry), String.CASE_INSENSITIVE_ORDER))
                .forEach(entry -> rows.getChildren().add(row(collection, entry)));
        if (rows.getChildren().isEmpty()) {
            rows.getChildren().add(Ui.label(messages.get("collections.empty_kind"), "muted"));
        }
        scroll.setContent(rows);
    }

    private String title(ModCollection.Entry entry) {
        var known = about.get(entry.ref());
        return known == null ? entry.name() : known.title();
    }

    private Node row(ModCollection collection, ModCollection.Entry entry) {
        var known = about.get(entry.ref());
        var name = Ui.label(title(entry));
        name.setMinWidth(0);
        var picture = Pictures.tile(title(entry), known == null ? null : images.apply(known.iconUrl()), 30);
        var remove = Ui.icon("entry-remove-" + entry.projectId(), Icon.X, messages.get("collections.remove"), "ghost",
                false, () -> actions.removeFromCollection(collection.id(), entry));
        var row = new HBox(picture, name, Ui.spacer(), ItemTable.site(entry.source(), false), remove);
        row.getStyleClass().add("row");
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    private void describe() {
        var text = description.getText().strip();
        if (!open.isEmpty() && !text.equals(described)) {
            described = text;
            actions.describeCollection(open, text);
        }
    }
}
