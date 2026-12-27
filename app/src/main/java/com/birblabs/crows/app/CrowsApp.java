package com.birblabs.crows.app;

import com.birblabs.crows.account.AccountService;
import com.birblabs.crows.account.AccountStore;
import com.birblabs.crows.account.ApiClient;
import com.birblabs.crows.account.Browser;
import com.birblabs.crows.account.Session;
import com.birblabs.crows.app.view.ColorStore;
import com.birblabs.crows.app.view.InstanceIcons;
import com.birblabs.crows.app.view.MainView;
import com.birblabs.crows.app.view.ModpacksView;
import com.birblabs.crows.app.view.Nodes;
import com.birblabs.crows.app.view.Tab;
import com.birblabs.crows.app.view.ViewActions;
import com.birblabs.crows.app.view.ViewState;
import com.birblabs.crows.core.DataDirs;
import com.birblabs.crows.core.Language;
import com.birblabs.crows.core.Messages;
import com.birblabs.crows.core.Os;
import com.birblabs.crows.core.Protocol;
import com.birblabs.crows.core.Provider;
import com.birblabs.crows.core.Settings;
import com.birblabs.crows.core.State;
import com.birblabs.crows.core.Theme;
import com.birblabs.crows.core.Version;
import com.birblabs.crows.core.update.ChannelClient;
import com.birblabs.crows.core.update.HttpFetcher;
import com.birblabs.crows.core.update.Installer;
import com.birblabs.crows.core.update.Keys;
import com.birblabs.crows.core.update.Manifest;
import com.birblabs.crows.core.update.UpdateResult;
import com.birblabs.crows.core.update.UpdateService;
import com.birblabs.crows.modpack.Changes;
import com.birblabs.crows.modpack.CurseForgeClient;
import com.birblabs.crows.modpack.Discovery;
import com.birblabs.crows.modpack.DownloadFolder;
import com.birblabs.crows.modpack.Instances;
import com.birblabs.crows.modpack.MetaClient;
import com.birblabs.crows.modpack.ModRecord;
import com.birblabs.crows.modpack.ModrinthClient;
import com.birblabs.crows.modpack.Planner;
import com.birblabs.crows.modpack.RunningInstances;
import com.birblabs.crows.modpack.Sums;
import com.birblabs.crows.modpack.UserLibrary;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextInputControl;
import javafx.scene.image.Image;
import javafx.scene.layout.Region;
import javafx.stage.Stage;

public final class CrowsApp extends Application implements ViewActions {
    private final ExecutorService background = Executors.newSingleThreadExecutor(task -> {
        var thread = new Thread(task, "updates");
        thread.setDaemon(true);
        return thread;
    });

    private final ExecutorService accounts = Executors.newSingleThreadExecutor(task -> {
        var thread = new Thread(task, "account");
        thread.setDaemon(true);
        return thread;
    });
    private final ExecutorService modpacksWorker = Executors.newSingleThreadExecutor(task -> {
        var thread = new Thread(task, "modpacks");
        thread.setDaemon(true);
        return thread;
    });
    private final ExecutorService iconWorker = Executors.newSingleThreadExecutor(task -> {
        var thread = new Thread(task, "icons");
        thread.setDaemon(true);
        return thread;
    });
    private final ExecutorService detailsWorker = Executors.newSingleThreadExecutor(task -> {
        var thread = new Thread(task, "details");
        thread.setDaemon(true);
        return thread;
    });
    // Looking names up can take long; one instance must not wait for another's.
    private final ExecutorService lookups = Executors.newVirtualThreadPerTaskExecutor();
    private final Drafts drafts = new Drafts();

    private AccountController account;
    private ModpacksController modpacks;
    private UserIcons userIcons;
    private ModpacksView modpacksView;
    private ViewState viewState;
    private DataDirs dirs;
    private volatile Settings settings;
    private UiPrefs prefs;
    private Version running;
    private Installer installer;
    private UpdateService updates;
    private Theme systemTheme;
    private Scene scene;
    private Tab tab = Tab.HOME;
    private Tab shownTab = Tab.HOME;
    private UpdateResult result;
    private boolean manual;
    private boolean checking;
    private Integer percent;
    private String lastChecked;

    @Override
    public void start(Stage stage) {
        dirs = DataDirs.current();
        running = Version.parse(System.getProperty(Protocol.VERSION, "0.0.0"));
        settings = Settings.load(dirs.settings(), Locale.getDefault(), running);
        var fetcher = new HttpFetcher(Duration.ofSeconds(5), Duration.ofSeconds(30));
        var key = Keys.embedded();
        var base = URI.create(System.getenv().getOrDefault(Protocol.CHANNEL_BASE_VARIABLE, Protocol.CHANNEL_BASE));
        installer = new Installer(dirs, fetcher, Os.current(), key);
        updates = new UpdateService(new ChannelClient(fetcher, base, key), installer, dirs.state());
        prefs = UiPrefs.load(uiFile());
        systemTheme = SystemTheme.detect(Os.current(), SystemTheme::run);
        Fonts.load();

        scene = new Scene(new Region(), 1000, 680);
        var store = new AccountStore(dirs.root());
        userIcons = new UserIcons(dirs.root().resolve("icons"));
        modpacks = modpacks(store);
        modpacks.pageSize(prefs.pageSize());
        modpacks.recover();
        modpacksView = new ModpacksView(modpacks, CrowsApp::browse, this::prefs,
                new ColorStore(dirs.root().resolve("colors.json")), userIcons,
                new InstanceIcons(new PrismAssets(PrismAssets.RELEASE, dirs.root().resolve("prism-icons")),
                        iconWorker));
        account = new AccountController(new AccountService(store, ApiClient::new), accounts,
                Platform::runLater, CrowsApp::browse, drafts, this::render);
        account.start();
        stage.setTitle("Crow's Modpack Manager");
        stage.getIcons().add(new Image(resource("icon.png")));
        stage.setMinWidth(900);
        stage.setMinHeight(600);
        stage.setScene(scene);
        stage.show();
        stage.focusedProperty().addListener((observable, before, focused) -> {
            if (focused && tab == Tab.MODPACKS) {
                modpacks.sync();
            }
        });

        System.out.println(Protocol.READY);
        System.out.flush();
        var parent = System.getProperty(Protocol.PARENT_PID);
        if (parent != null) {
            ParentWatch.watch(Long.parseLong(parent), () -> System.exit(0));
        }
        check(false);
    }

    @Override
    public void stop() {
        try {
            modpacksView.flush();
        } finally {
            System.exit(0);
        }
    }

    @Override
    public void select(Tab selected) {
        tab = selected;
        account.opened(selected);
        if (selected == Tab.MODPACKS) {
            modpacks.refresh();
        }
    }

    @Override
    public void apply(Settings changed) {
        var channelChanged = changed.channel() != settings.channel();
        settings = changed;
        settings.save(dirs.settings());
        if (channelChanged) {
            if (offered().filter(m -> !changed.channel().accepted().contains(m.channel())).isPresent()) {
                result = null;
            }
            background.submit(() -> State.load(dirs.state()).discardStagedOutside(changed.channel())
                    .save(dirs.state()));
        }
        render();
    }

    @Override
    public void prefs(UiPrefs changed) {
        prefs = changed;
        prefs.save(uiFile());
        render();
    }

    @Override
    public void checkNow() {
        check(true);
    }

    @Override
    public void download() {
        offered().ifPresent(manifest -> {
            percent = 0;
            run(() -> updates.download(manifest, (done, total) -> {
                var current = total == 0 ? 0 : (int) (done * 100 / total);
                Platform.runLater(() -> {
                    if (percent != null && current != percent) {
                        percent = current;
                        render();
                    }
                });
            }));
        });
    }

    private Path uiFile() {
        return dirs.root().resolve("ui.properties");
    }

    private void check(boolean onDemand) {
        if (checking || percent != null) {
            return;
        }
        manual = onDemand;
        checking = true;
        var snapshot = settings;
        run(() -> onDemand ? updates.checkNow(running, snapshot) : updates.checkOnStartup(running, snapshot));
    }

    private void run(Supplier<UpdateResult> task) {
        render();
        background.submit(() -> {
            UpdateResult outcome;
            try {
                outcome = task.get();
            } catch (RuntimeException e) {
                e.printStackTrace();
                outcome = new UpdateResult.Failed(e.getMessage());
            }
            var finished = outcome;
            Platform.runLater(() -> finish(finished));
        });
    }

    private void finish(UpdateResult outcome) {
        result = outcome;
        checking = false;
        percent = null;
        if (!(outcome instanceof UpdateResult.Skipped || outcome instanceof UpdateResult.Offline
                || outcome instanceof UpdateResult.Failed)) {
            lastChecked = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"));
        }
        render();
    }

    private Optional<Manifest> offered() {
        return switch (result) {
            case UpdateResult.Available available -> Optional.of(available.manifest());
            case UpdateResult.Reimport reimport -> Optional.of(reimport.manifest());
            case UpdateResult.Downloaded downloaded when downloaded.notifyUser() -> Optional.of(downloaded.manifest());
            case null, default -> Optional.empty();
        };
    }

    private ModpacksController modpacks(AccountStore store) {
        var env = System.getenv();
        var own = env.getOrDefault("INST_DIR", "");
        var instances = new Instances(Instances.locate(env, Os.current(), Path.of(System.getProperty("user.home"))),
                own.isBlank() ? dirs.root() : Path.of(own));
        var agent = "birb-labs/crows-modpack-manager/" + running;
        var sums = new Sums(dirs.root().resolve("sums.json"));
        var client = new ModrinthClient(ModrinthClient.DEFAULT, agent, sums);
        var curseforge = new CurseForgeClient(store::server,
                () -> store.load().map(AccountStore.Stored::token).orElse(null), agent, sums);
        var changes = new Changes(dirs.root().resolve("undo"), client, RunningInstances::running);
        // Closing the window or a polite kill waits for a change that is replacing files.
        Runtime.getRuntime().addShutdownHook(new Thread(changes::awaitIdle));
        Supplier<ModRecord.Source> preferred = () -> settings.provider() == Provider.CURSEFORGE
                ? ModRecord.Source.CURSEFORGE
                : ModRecord.Source.MODRINTH;
        return new ModpacksController(instances, new Planner(client, curseforge, preferred), changes,
                new Discovery(client, curseforge, preferred),
                Map.of(ModRecord.Source.MODRINTH, client, ModRecord.Source.CURSEFORGE, curseforge),
                new MetaClient(MetaClient.DEFAULT, agent), preferred,
                DownloadFolder.locate(env, Os.current(), Path.of(System.getProperty("user.home"))),
                dirs.root().resolve(UserLibrary.FILE), userIcons, modpacksWorker, detailsWorker, lookups, Platform::runLater,
                this::renderModpacks);
    }

    private static void browse(URI url) {
        try {
            new ProcessBuilder(Browser.command(Os.current(), url))
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start();
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private void render() {
        var signed = account.state();
        if (!(signed.session() instanceof Session.SignedOut) && !Tab.visible(signed.session()).contains(tab)) {
            tab = Tab.HOME;
        }
        var messages = Messages.load(settings.language());
        var release = offered().or(() -> installer.installed(running));
        var notice = result == null ? Optional.<Notice>empty() : Notice.of(result, manual, settings.notifications());
        if (percent != null) {
            notice = Optional.of(new Notice("update.downloading", percent + "%", false));
        } else if (checking && manual) {
            notice = Optional.of(new Notice("update.checking", "", false));
        }
        var theme = settings.theme() == Theme.SYSTEM ? systemTheme : settings.theme();
        var state = new ViewState(messages, settings, running, tab, notice, checking || percent != null,
                release.map(m -> m.version()).orElse(running),
                release.map(m -> notes(m, settings.language())).orElse(List.of()),
                release.filter(m -> m.minStarter() > Protocol.STARTER).isPresent(),
                lastChecked, signed, drafts, prefs, theme != Theme.LIGHT);
        scene.getStylesheets().setAll(resource("theme.css"), resource(theme == Theme.LIGHT ? "light.css" : "dark.css"));
        viewState = state;
        modpacksView.dark(state.dark());
        renderModpacks();
        show(new MainView(state, this, account, modpacksView));
    }

    // Only the tab is redrawn, so typing and scrolling are not disturbed.
    private void renderModpacks() {
        if (viewState != null && tab == Tab.MODPACKS) {
            modpacksView.update(viewState, modpacks.state());
        }
    }

    private void show(Parent root) {
        var owner = scene.getFocusOwner();
        var focused = owner == null ? null : owner.getId();
        var caret = owner instanceof TextInputControl input ? input.getCaretPosition() : -1;
        var offset = scrollOffset(scene.getRoot());
        scene.setRoot(root);
        root.applyCss();
        root.layout();
        if (tab == shownTab && root.lookup("#content") instanceof ScrollPane pane) {
            var range = pane.getContent().getLayoutBounds().getHeight() - pane.getViewportBounds().getHeight();
            pane.setVvalue(range > 0 ? Math.min(1, offset / range) : 0);
        }
        shownTab = tab;
        var control = focused == null ? null : Nodes.find(root, focused);
        if (control != null && !control.isDisabled()) {
            control.requestFocus();
            if (caret >= 0 && control instanceof TextInputControl input) {
                input.positionCaret(caret);
            }
        } else if (owner != null) {
            root.requestFocus();
        }
    }

    private static double scrollOffset(Parent root) {
        if (root != null && root.lookup("#content") instanceof ScrollPane pane) {
            var range = pane.getContent().getLayoutBounds().getHeight() - pane.getViewportBounds().getHeight();
            return pane.getVvalue() * Math.max(0, range);
        }
        return 0;
    }

    private static List<String> notes(Manifest manifest, Language language) {
        return manifest.notes().getOrDefault(language, manifest.notes().getOrDefault(Language.EN_US, List.of()));
    }

    private static String resource(String name) {
        return CrowsApp.class.getResource(name).toExternalForm();
    }
}
