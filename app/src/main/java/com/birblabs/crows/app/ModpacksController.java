package com.birblabs.crows.app;

import com.birblabs.crows.app.view.ModpackActions;
import com.birblabs.crows.app.view.ModpacksState;
import com.birblabs.crows.app.view.Start;
import com.birblabs.crows.core.AtomicFiles;
import com.birblabs.crows.modpack.Catalog;
import com.birblabs.crows.modpack.Change;
import com.birblabs.crows.modpack.Changes;
import com.birblabs.crows.modpack.Checkup;
import com.birblabs.crows.modpack.ConfigFiles;
import com.birblabs.crows.modpack.ContentKind;
import com.birblabs.crows.modpack.CrashAnalyzer;
import com.birblabs.crows.modpack.Crashes;
import com.birblabs.crows.modpack.Discovery;
import com.birblabs.crows.modpack.DownloadFolder;
import com.birblabs.crows.modpack.FileRef;
import com.birblabs.crows.modpack.History;
import com.birblabs.crows.modpack.HistoryDiff;
import com.birblabs.crows.modpack.Insight;
import com.birblabs.crows.modpack.InstallPlan;
import com.birblabs.crows.modpack.PrismGroups;
import com.birblabs.crows.modpack.InstanceGroups;
import com.birblabs.crows.modpack.Installed;
import com.birblabs.crows.modpack.Instance;
import com.birblabs.crows.modpack.Instances;
import com.birblabs.crows.modpack.ItemKeys;
import com.birblabs.crows.modpack.JsonStore;
import com.birblabs.crows.modpack.Library;
import com.birblabs.crows.modpack.Loader;
import com.birblabs.crows.modpack.MetaClient;
import com.birblabs.crows.modpack.ModCollection;
import com.birblabs.crows.modpack.ModRecord;
import com.birblabs.crows.modpack.ModrinthException;
import com.birblabs.crows.modpack.NewInstance;
import com.birblabs.crows.modpack.Organization;
import com.birblabs.crows.modpack.Planner;
import com.birblabs.crows.modpack.PrismSetup;
import com.birblabs.crows.modpack.ProjectRef;
import com.birblabs.crows.modpack.ProjectVersion;
import com.birblabs.crows.modpack.Restore;
import com.birblabs.crows.modpack.SearchFilters;
import com.birblabs.crows.modpack.SearchPager;
import com.birblabs.crows.modpack.SearchQuery;
import com.birblabs.crows.modpack.SearchTag;
import com.birblabs.crows.modpack.Shelf;
import com.birblabs.crows.modpack.Sums;
import com.birblabs.crows.modpack.Tag;
import com.birblabs.crows.modpack.TagGroup;
import com.birblabs.crows.modpack.Templates;
import com.birblabs.crows.modpack.UserLibrary;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public final class ModpacksController implements ModpackActions {
    private record Content(List<Installed> installed, List<Installed> companions, String undoable, String messageKey,
            JsonStore.Loaded<Organization> organization, JsonStore.Loaded<UserLibrary> library) {}

    private record Listed(List<ModpacksState.Summary> summaries, JsonStore.Loaded<UserLibrary> library, Grouped grouped) {}

    private record Grouped(InstanceGroups own, Map<String, String> prism, boolean unreadable) {}

    private record Created(Instance instance, List<ModpacksState.Summary> summaries, Grouped grouped,
            String refused) {}

    private record Offered(List<String> versions, Map<String, Path> icons) {}

    private record Planned(Content content, InstallPlan plan, String messageKey) {}

    /** Mods to put into an instance, the files nobody could name, and the message about what went wrong. */
    private record Wanted(Map<ProjectRef, String> mods, List<String> unrecognised, String problem) {}

    private record Offer(InstallPlan plan, String problem) {}

    private record Scope(Path instance, ContentKind kind) {}

    private final Instances instances;
    private final Planner planner;
    private final Changes changes;
    private final History history;
    private final Discovery discovery;
    private final Map<ModRecord.Source, Catalog> catalogs;
    private final MetaClient meta;
    private final Supplier<ModRecord.Source> preferred;
    private final Path downloads;
    private final JsonStore<UserLibrary> library;
    private final Executor background;
    // Lookups nobody is waiting on, kept apart so they never delay a click.
    private final Executor details;
    private final Executor identifier;
    private final Consumer<Runnable> ui;
    private final Runnable onChange;

    private List<ModpacksState.Summary> summaries = List.of();
    private final PrismGroups prismGroups;
    private final UserIcons userIcons;
    private Map<String, Path> prismIcons = Map.of();
    private final JsonStore<InstanceGroups> groupStore;
    private Grouped grouped = new Grouped(InstanceGroups.empty(), Map.of(), false);
    private final Set<String> movedNow = ConcurrentHashMap.newKeySet();
    private String messageKey;
    private ModRecord.Source messageSite;
    private String messageArg;
    private int pending;

    private Instance instance;
    private ContentKind kind = ContentKind.MOD;
    private boolean searching;
    private String filter = "";
    private String query = "";
    private List<Installed> installed = List.of();
    private List<Installed> companions = List.of();
    private final Map<Path, InstallPlan.Item> updates = new LinkedHashMap<>();
    private final Map<Path, ProjectRef> twins = new LinkedHashMap<>();
    private Map<Path, Insight.Facts> facts = Map.of();
    private final Map<ProjectRef, Catalog.About> about = new ConcurrentHashMap<>();
    private final Map<ProjectRef, List<ProjectVersion.Dependency>> declared = new ConcurrentHashMap<>();
    private SearchPager pager;
    private SearchPager.Page found;
    private volatile int queryRequest;
    // What was chosen for each instance and kind, for as long as the application runs.
    private final Map<Scope, SearchFilters> filters = new HashMap<>();
    private final Map<ContentKind, Discovery.Tags> tags = new EnumMap<>(ContentKind.class);
    private List<String> versions = List.of();
    private final Set<Object> loading = new HashSet<>();
    private final Map<ProjectRef, ProjectVersion> latest = new LinkedHashMap<>();
    private volatile int searchRequest;
    private ModpacksState.Page page;
    private ModpacksState.Panel panel;
    private int panelRequest;
    private ModpacksState.Chooser chooser;
    private int chooserRequest;
    private final Set<String> fetching = new HashSet<>();
    private InstallPlan plan;
    // Search results marked to be installed together, and the plan made of them.
    private final Map<ProjectRef, String> picked = new LinkedHashMap<>();
    private InstallPlan planOfPicked;
    private List<String> warnings = List.of();
    private List<Path> warned = List.of();
    private String undoable;
    private Organization organization = Organization.empty();
    private UserLibrary user = UserLibrary.empty();
    private ModpacksState.Draft draft;
    private ModpacksState.Past past;
    // Counted up when the history is closed, so an answer still on its way does not open it again.
    private int pastRequest;
    private ModpacksState.Editor editor;
    private int editorRequest;
    private ModpacksState.Check check;
    private int checkRequest;
    private final Sums sums = new Sums();
    private static final String HISTORY_FAILED = "modpacks.history_failed";
    private static final int FEWEST_REQUESTS = 100;
    private int pageSize = 20;

    // A confirmed change waiting for files only the user can download.
    private List<Changes.Step> held = List.of();
    private History.Kind heldKind;
    private String heldLabel;
    private List<ModpacksState.Waiting> blocked = List.of();
    private boolean scanning;

    // Replies that belong to an instance, or to a mod page, that was left are dropped.
    private volatile int generation;
    private volatile int pageRequest;

    public ModpacksController(Instances instances, Planner planner, Changes changes, Discovery discovery,
            Map<ModRecord.Source, Catalog> catalogs, MetaClient meta, Supplier<ModRecord.Source> preferred,
            Path downloads, Path libraryFile, UserIcons userIcons, Executor background, Executor details, Executor identifier,
            Consumer<Runnable> ui, Runnable onChange) {
        this.instances = instances;
        this.prismGroups = new PrismGroups(instances.folder().toAbsolutePath().getParent());
        this.groupStore = new JsonStore<>(libraryFile.resolveSibling("instance-groups.json"), InstanceGroups.class,
                InstanceGroups::empty);
        this.userIcons = userIcons;
        this.planner = planner;
        this.changes = changes;
        this.history = new History(planner);
        this.discovery = discovery;
        this.catalogs = catalogs;
        this.meta = meta;
        this.preferred = preferred;
        this.downloads = downloads;
        this.library = new JsonStore<>(libraryFile, UserLibrary.class, UserLibrary::empty);
        this.background = background;
        this.details = details;
        this.identifier = identifier;
        this.ui = ui;
        this.onChange = onChange;
    }

    public ModpacksState state() {
        var open = instance == null ? null : new ModpacksState.Open(instance, kind, searching, filter, installed,
                new LinkedHashMap<>(updates), onPage(),
                found != null && found.number() + 1 < found.pages(),
                found == null ? Map.of() : found.failures(), page, plan, warnings,
                undoable, new LinkedHashMap<>(twins), blocked, facts, Map.copyOf(about),
                new LinkedHashMap<>(latest), panel, chooser, organization.shelf(kind), past, editor,
                searchingNow(), check, new LinkedHashMap<>(picked));
        var folders = summaries.stream().map(summary -> folder(summary.instance())).toList();
        return new ModpacksState(summaries, open, draft, pending > 0, messageKey, messageSite, user, messageArg,
                Map.copyOf(about), grouped.own().arrange(grouped.prism(), folders));
    }

    @Override
    public void newInstance() {
        run(() -> new Offered(meta.minecraft(), instances.icons()), offered -> {
            var versions = offered.versions();
            prismIcons = offered.icons();
            draft = drafted(versions, versions.isEmpty() ? "" : versions.getFirst(), Optional.empty(), List.of(), "",
                    new Start.None());
        });
    }

    @Override
    public void choose(String minecraft, Loader loader, String loaderVersion) {
        if (draft == null) {
            return;
        }
        var chosen = Optional.ofNullable(loader);
        if (minecraft.equals(draft.minecraft()) && chosen.equals(draft.loader()) && loaderVersion != null) {
            draft = new ModpacksState.Draft(draft.minecraftVersions(), minecraft, chosen, draft.loaderVersions(),
                    loaderVersion, draft.starts(), draft.start(), prismIcons);
            onChange.run();
            return;
        }
        draft = drafted(draft.minecraftVersions(), minecraft, chosen, List.of(), "", draft.start());
        if (loader == null) {
            onChange.run();
            return;
        }
        run(() -> meta.versions(loader, minecraft), versions -> {
            if (draft != null && draft.minecraft().equals(minecraft) && draft.loader().equals(chosen)) {
                draft = new ModpacksState.Draft(draft.minecraftVersions(), minecraft, chosen, versions,
                        versions.isEmpty() ? "" : versions.getFirst().version(), draft.starts(), draft.start(),
                        prismIcons);
            }
        });
    }

    private ModpacksState.Draft drafted(List<String> versions, String minecraft, Optional<Loader> loader,
            List<MetaClient.LoaderVersion> loaderVersions, String loaderVersion, Start previous) {
        var starts = new ArrayList<Start>();
        starts.add(new Start.None());
        if (loader.isPresent()) {
            Templates.find(minecraft, loader)
                    .ifPresent(template -> starts.add(new Start.Recommended(template.mods().size())));
            summaries.stream()
                    .filter(summary -> summary.enabled() > 0)
                    .forEach(summary -> starts.add(new Start.Copy(summary.instance())));
        }
        // The list for another version is another size, but still the recommended one.
        var start = starts.stream()
                .filter(offered -> previous instanceof Start.Recommended
                        ? offered instanceof Start.Recommended
                        : offered.equals(previous))
                .findFirst()
                .orElse(starts.getFirst());
        return new ModpacksState.Draft(versions, minecraft, loader, loaderVersions, loaderVersion,
                List.copyOf(starts), start, prismIcons);
    }

    @Override
    public void startWith(Start start) {
        if (draft == null || !draft.starts().contains(start)) {
            return;
        }
        draft = new ModpacksState.Draft(draft.minecraftVersions(), draft.minecraft(), draft.loader(),
                draft.loaderVersions(), draft.loaderVersion(), draft.starts(), start, prismIcons);
        onChange.run();
    }

    @Override
    public void addRecommended() {
        if (instance == null || kind != ContentKind.MOD || pending > 0 || plan != null) {
            return;
        }
        Templates.find(instance.minecraft(), instance.loader())
                .ifPresent(template -> offer(() -> listed(template)));
    }

    private static Wanted listed(Templates.Template template) {
        var mods = new LinkedHashMap<ProjectRef, String>();
        template.mods().forEach(entry -> mods.put(entry.ref(), entry.name()));
        return new Wanted(mods, List.of(), null);
    }

    private Wanted copied(Instance source, Instance target) {
        String problem = carry(source, target) ? null : "error.disk_error";
        var listed = Library.list(source, ContentKind.MOD).stream()
                .filter(item -> item.enabled() && !item.directory())
                .toList();
        ModrinthException unanswered = null;
        try {
            listed = named(listed, planner.identify(listed).records());
        } catch (ModrinthException e) {
            unanswered = e;
        }
        var mods = new LinkedHashMap<ProjectRef, String>();
        var unrecognised = new ArrayList<String>();
        for (var item : listed) {
            var ref = item.record().filter(record -> record.source() != ModRecord.Source.NONE).map(ModRecord::ref);
            if (ref.isPresent()) {
                mods.put(ref.get(), item.title());
            } else {
                unrecognised.add(item.filename());
            }
        }
        if (unanswered != null) {
            // With nothing named there is nothing to show, only the reason.
            if (mods.isEmpty()) {
                throw unanswered;
            }
            problem = "error." + unanswered.code();
        }
        return new Wanted(mods, unrecognised, problem);
    }

    // The player's own settings, so the new version starts the way the old one did; the mods matter more.
    private static boolean carry(Instance source, Instance target) {
        var whole = true;
        for (var name : List.of("options.txt", "servers.dat")) {
            var file = source.gameDir().resolve(name);
            if (!Files.isRegularFile(file)) {
                continue;
            }
            try {
                var folder = Files.createDirectories(target.gameDir());
                var temporary = Files.createTempFile(folder, name, ".tmp");
                try {
                    Files.copy(file, temporary, StandardCopyOption.REPLACE_EXISTING);
                    AtomicFiles.move(temporary, folder.resolve(name));
                } finally {
                    Files.deleteIfExists(temporary);
                }
            } catch (IOException e) {
                e.printStackTrace();
                whole = false;
            }
        }
        return whole;
    }

    // Plans what is wanted for the open instance; nothing is installed before it is confirmed.
    private void offer(Supplier<Wanted> wanted) {
        var target = instance;
        var present = installed;
        run(() -> assembled(target, present, wanted.get()), made -> {
            plan = made.plan();
            if (made.problem() != null) {
                messageKey = made.problem();
            }
        });
    }

    private Offer assembled(Instance target, List<Installed> present, Wanted asked) {
        var problem = asked.problem();
        var unchecked = List.<String>of();
        InstallPlan made = null;
        try {
            made = collection(target, ContentKind.MOD, asked.mods(), present, List.of());
        } catch (ModrinthException e) {
            // One site that does not answer must not hold back what the other one has.
            var sites = asked.mods().keySet().stream().map(ProjectRef::source).distinct().toList();
            for (var site : sites) {
                var rest = new LinkedHashMap<>(asked.mods());
                rest.keySet().removeIf(ref -> ref.source() == site);
                if (made != null || rest.isEmpty()) {
                    continue;
                }
                try {
                    made = collection(target, ContentKind.MOD, rest, present, List.of());
                    unchecked = asked.mods().entrySet().stream()
                            .filter(entry -> entry.getKey().source() == site)
                            .map(Map.Entry::getValue)
                            .toList();
                } catch (ModrinthException other) {
                    // That was not the site at fault.
                }
            }
            if (made == null) {
                throw e;
            }
            problem = "error." + e.code();
        }
        return new Offer(new InstallPlan(made.items(), made.optional(), made.conflicts(), made.unavailable(),
                made.duplicates(), made.elsewhere(), asked.unrecognised(), unchecked), problem);
    }

    @Override
    public void create(String name, String icon, String group, String subId) {
        var wanted = draft;
        if (wanted == null || pending > 0 || wanted.loader().isPresent() && wanted.loaderVersion().isEmpty()) {
            return;
        }
        var start = wanted.start();
        run(() -> {
            var key = userIcons.file(icon)
                    .map(picture -> NewInstance.addIcon(instances.folder(), picture,
                            icon.substring("user.".length(), icon.lastIndexOf('.'))))
                    .orElse(icon);
            var created = NewInstance.create(instances.folder(), name, wanted.minecraft(), wanted.loader(),
                    wanted.loaderVersion(), key);
            String refused = null;
            if (!group.isEmpty()) {
                try {
                    write(groupStore.load().value().assign(folder(created), group, subId, ""));
                } catch (ModrinthException e) {
                    // The instance exists by now, so only the group is reported as missed.
                    refused = "error." + e.code();
                }
            }
            return new Created(created, summaries(), grouped(), refused);
        }, done -> {
            draft = null;
            summaries = done.summaries();
            grouped = done.grouped();
            var made = done.instance();
            open(made);
            switch (start) {
                case Start.Recommended chosen -> Templates.find(made.minecraft(), made.loader())
                        .ifPresent(template -> offer(() -> listed(template)));
                case Start.Copy copy -> offer(() -> copied(copy.source(), made));
                case Start.None none -> {
                }
            }
            if (done.refused() != null) {
                messageKey = done.refused();
            }
        });
    }

    @Override
    public void refresh() {
        run(() -> new Listed(summaries(), library.load(), grouped()), listed -> {
            summaries = listed.summaries();
            grouped = listed.grouped();
            keep(listed.library());
            if (instance != null) {
                load();
            }
            if (grouped.unreadable()) {
                messageKey = "error.groups_file";
            }
        });
    }

    @Override
    public void open(Instance selected) {
        leave();
        instance = selected;
        kind = ContentKind.MOD;
        searching = false;
        query = "";
        filter = "";
        load();
    }

    @Override
    public void close() {
        leave();
        instance = null;
        refresh();
    }

    @Override
    public void kind(ContentKind selected) {
        if (instance == null || selected == kind) {
            return;
        }
        leave();
        kind = selected;
        load();
        if (searching) {
            search(query);
        }
    }

    @Override
    public void searching(boolean value) {
        searching = value;
        closePage();
        if (value && (found == null || found.entries().isEmpty())) {
            search(query);
        }
    }

    @Override
    public void filter(String text) {
        // The list on screen filters itself; drawing again would disturb typing.
        filter = text;
    }

    @Override
    public void search(String text) {
        if (instance == null) {
            return;
        }
        query = text;
        if (kind == ContentKind.MOD && instance.loader().isEmpty()) {
            found = null;
            messageKey = "error.no_loader";
            messageSite = null;
            onChange.run();
            return;
        }
        choices();
        var wanted = wanted(text);
        var request = ++queryRequest;
        var made = discovery.pager(wanted, pageSize);
        run(() -> request == queryRequest ? made.page(0) : null, results -> {
            if (results != null && request == queryRequest) {
                pager = made;
                show(results);
            }
        });
    }

    @Override
    public void pageSize(int size) {
        if (size == pageSize) {
            return;
        }
        pageSize = size;
        if (instance != null && found != null) {
            search(query);
        }
    }

    private void show(SearchPager.Page results) {
        found = results;
        latestVersions();
        readAhead();
    }

    // The pages around this one are read before they are asked for.
    private void readAhead() {
        var current = pager;
        var request = queryRequest;
        var shown = found.number();
        var wanted = SearchPager.window(shown, found.pages()).stream()
                .filter(number -> !current.cached(number))
                .sorted(Comparator.comparingInt(number -> Math.abs(number - shown)))
                .toList();
        if (wanted.isEmpty() || !found.failures().isEmpty()) {
            return;
        }
        var curseforge = catalogs.get(ModRecord.Source.CURSEFORGE);
        // What is left over has to pay for the page the user opens next.
        var reserve = FEWEST_REQUESTS + pageSize;
        details.execute(() -> {
            try {
                for (var number : wanted) {
                    if (request != queryRequest || curseforge.allowance() < reserve) {
                        return;
                    }
                    current.page(number);
                }
            } catch (RuntimeException e) {
                // Asked again when the page is opened.
                e.printStackTrace();
            }
        });
    }

    @Override
    public void filters(SearchFilters chosen) {
        if (instance == null) {
            return;
        }
        var scope = new Scope(instance.root(), kind);
        if (chosen == null) {
            filters.remove(scope);
        } else {
            filters.put(scope, chosen);
        }
        latest.clear();
        search(query);
    }

    private ModpacksState.Searching searchingNow() {
        var offered = tags.getOrDefault(kind, new Discovery.Tags(List.of(), false));
        return new ModpacksState.Searching(filtersNow(), ownFilters(), offered.offered(), versions,
                found == null ? 0 : found.number(), found == null ? 1 : found.pages(), pageSize);
    }

    private SearchFilters ownFilters() {
        return SearchFilters.of(instance.minecraft(), instance.loader());
    }

    private SearchFilters filtersNow() {
        var chosen = filters.get(new Scope(instance.root(), kind));
        return chosen != null ? chosen : ownFilters();
    }

    private List<Loader> loaders() {
        var own = instance.loader();
        return own.isPresent() && kind == ContentKind.MOD
                ? filtersNow().preference(own.get())
                : own.stream().toList();
    }

    // The search does not wait for what the filters offer.
    private void choices() {
        var content = kind;
        if (versions.isEmpty()) {
            choices("versions", meta::minecraft, found -> versions = found);
        }
        if (!tags.containsKey(content) || !tags.get(content).complete()) {
            choices(content, () -> {
                var found = discovery.tags(content);
                return found.offered().isEmpty() ? List.<Discovery.Tags>of() : List.of(found);
            }, found -> tags.put(content, found.getFirst()));
        }
    }

    private <T> void choices(Object key, Supplier<List<T>> work, Consumer<List<T>> done) {
        if (!loading.add(key)) {
            return;
        }
        details.execute(() -> {
            var found = List.<T>of();
            try {
                found = work.get();
            } catch (RuntimeException e) {
                // The filter offers nothing until a later search gets an answer.
                e.printStackTrace();
            }
            var result = found;
            ui.accept(() -> {
                loading.remove(key);
                if (!result.isEmpty()) {
                    done.accept(result);
                    onChange.run();
                }
            });
        });
    }

    @Override
    public void resultsPage(int number) {
        if (instance == null || found == null || number < 0 || pending > 0) {
            return;
        }
        var current = pager;
        var request = queryRequest;
        if (current.cached(number)) {
            show(current.page(number));
            onChange.run();
            return;
        }
        run(() -> current.page(number), results -> {
            if (request == queryRequest) {
                show(results);
            }
        });
    }

    private List<Discovery.Listing> onPage() {
        return found == null ? List.of() : found.entries();
    }

    private void latestVersions() {
        var request = ++searchRequest;
        var token = generation;
        var target = instance;
        var content = kind;
        var loaders = loaders();
        var refs = onPage().stream()
                .map(entry -> entry.shown().ref())
                .filter(ref -> !latest.containsKey(ref))
                .toList();
        catalogs.forEach((source, catalog) -> {
            var ids = refs.stream().filter(ref -> ref.source() == source).map(ProjectRef::id).toList();
            if (ids.isEmpty()) {
                return;
            }
            details.execute(() -> {
                var versions = new LinkedHashMap<ProjectRef, ProjectVersion>();
                var step = source == ModRecord.Source.CURSEFORGE ? ids.size() : 1;
                try {
                    for (var start = 0; start < ids.size() && request == searchRequest; start += step) {
                        var missing = ids.subList(start, start + step);
                        var rest = loaders.stream().map(Optional::of).iterator();
                        do {
                            var found = catalog.latestCompatible(missing, content,
                                    rest.hasNext() ? rest.next() : Optional.empty(), target.minecraft());
                            found.forEach((id, version) -> versions.put(new ProjectRef(source, id), version));
                            missing = missing.stream().filter(id -> !found.containsKey(id)).toList();
                        } while (!missing.isEmpty() && rest.hasNext());
                    }
                } catch (RuntimeException e) {
                    // The column stays empty for what could not be asked.
                    e.printStackTrace();
                }
                ui.accept(() -> {
                    if (token == generation && !versions.isEmpty()) {
                        latest.putAll(versions);
                        onChange.run();
                    }
                });
            });
        });
    }

    private SearchQuery wanted(String text) {
        return new SearchQuery(text, kind, filtersNow(), 0);
    }

    @Override
    public void view(ProjectRef project, Optional<ProjectRef> other) {
        if (instance == null) {
            return;
        }
        var first = other.filter(this::installed)
                .or(() -> other.filter(ref -> ref.source() == preferred.get() && !installed(project)))
                .orElse(project);
        var second = other.map(ref -> first.equals(ref) ? project : ref);
        var request = ++pageRequest;
        var target = instance;
        var content = kind;
        // Something installed has a panel to show while the site answers; anything else waits for the page.
        var file = fileOf(first).or(() -> second.flatMap(this::fileOf)).orElse(null);
        if (file != null) {
            panel = new ModpacksState.Panel(file, false, ++panelRequest);
            if (page != null && !page.project().ref().equals(first)) {
                page = null;
            }
        }
        var loaders = loaders();
        run(() -> request == pageRequest ? usablePage(target, content, loaders, first, second) : null, shown -> {
            if (request == pageRequest) {
                page = shown;
                if (file == null) {
                    panel = new ModpacksState.Panel(null, false, ++panelRequest);
                }
                if (other.isEmpty()) {
                    findTwin(content);
                }
            }
        });
    }

    @Override
    public void details(Path file) {
        var item = installed.stream().filter(found -> found.file().equals(file)).findFirst().orElse(null);
        if (instance == null || item == null) {
            return;
        }
        var request = ++pageRequest;
        var content = kind;
        panel = new ModpacksState.Panel(file, true, ++panelRequest);
        var ref = item.record().filter(record -> record.source() != ModRecord.Source.NONE).map(ModRecord::ref);
        if (ref.isPresent() && page != null && page.project().ref().equals(ref.get())) {
            onChange.run();
            return;
        }
        page = null;
        if (ref.isEmpty()) {
            onChange.run();
            return;
        }
        var other = Optional.ofNullable(twins.get(file));
        run(() -> request == pageRequest ? page(ref.get(), other) : null, shown -> {
            if (request == pageRequest) {
                page = shown;
                if (other.isEmpty()) {
                    findTwin(content);
                }
            }
        });
    }

    @Override
    public void viewOther() {
        if (instance == null || page == null || page.other().isEmpty()) {
            return;
        }
        var wanted = page.other().get();
        var back = Optional.of(page.project().ref());
        var request = ++pageRequest;
        run(() -> request == pageRequest ? page(wanted, back) : null, shown -> {
            if (request == pageRequest) {
                page = shown;
            }
        });
    }

    @Override
    public void versions(ProjectRef project, Optional<ProjectRef> other) {
        if (instance == null) {
            return;
        }
        var request = ++chooserRequest;
        var target = instance;
        var content = kind;
        var title = title(project);
        run(() -> catalogs.get(project.source())
                .allVersions(project.id(), content, target.loader(), target.minecraft())
                .stream()
                .sorted(Comparator.comparing(ProjectVersion::publishedAt).reversed())
                .toList(), found -> {
                    if (request == chooserRequest) {
                        chooser = new ModpacksState.Chooser(project, other, title, found, Map.of());
                    }
                });
    }

    private String title(ProjectRef project) {
        if (page != null && page.project().ref().equals(project)) {
            return page.project().title();
        }
        if (chooser != null && chooser.other().filter(project::equals).isPresent()) {
            return chooser.title();
        }
        return fileOf(project).flatMap(file -> installed.stream().filter(item -> item.file().equals(file)).findFirst())
                .map(Installed::title)
                .or(() -> Optional.ofNullable(about.get(project)).map(Catalog.About::title))
                .orElse(project.id());
    }

    private Optional<Path> fileOf(ProjectRef project) {
        return installed.stream()
                .filter(item -> item.record().filter(record -> record.ref().equals(project)).isPresent()
                        || project.equals(twins.get(item.file())))
                .map(Installed::file)
                .findFirst();
    }

    // The other side stands in when this one has nothing for the instance or cannot be reached.
    private ModpacksState.Page usablePage(Instance target, ContentKind content, List<Loader> loaders,
            ProjectRef first, Optional<ProjectRef> second) {
        List<ProjectVersion> found;
        ModpacksState.Page shown;
        try {
            found = versions(target, content, loaders, first);
            shown = page(first, second);
        } catch (ModrinthException e) {
            if (second.isEmpty()) {
                throw e;
            }
            try {
                versions(target, content, loaders, second.get());
                return page(second.get(), Optional.of(first));
            } catch (ModrinthException again) {
                throw e;
            }
        }
        if (found.isEmpty() && second.isPresent()) {
            try {
                if (!versions(target, content, loaders, second.get()).isEmpty()) {
                    return page(second.get(), Optional.of(first));
                }
            } catch (ModrinthException e) {
                return shown;
            }
        }
        return shown;
    }

    private boolean installed(ProjectRef project) {
        return installed.stream().anyMatch(item -> item.record().filter(r -> r.ref().equals(project)).isPresent());
    }

    private List<ProjectVersion> versions(Instance target, ContentKind content, List<Loader> loaders,
            ProjectRef project) {
        var catalog = catalogs.get(project.source());
        var rest = loaders.stream().map(Optional::of).iterator();
        List<ProjectVersion> found;
        do {
            found = catalog.versions(project.id(), content, rest.hasNext() ? rest.next() : Optional.empty(),
                    target.minecraft());
        } while (found.isEmpty() && rest.hasNext());
        return found;
    }

    private ModpacksState.Page page(ProjectRef project, Optional<ProjectRef> other) {
        return new ModpacksState.Page(catalogs.get(project.source()).project(project.id()), other);
    }

    // The switch to the other site shows up once it answers; without an answer there is just no switch.
    private void findTwin(ContentKind content) {
        var request = pageRequest;
        var project = page.project();
        background.execute(() -> {
            try {
                var twin = discovery.twin(project, content);
                ui.accept(() -> {
                    if (request == pageRequest && page != null && twin.isPresent()) {
                        page = new ModpacksState.Page(page.project(), twin);
                        onChange.run();
                    }
                });
            } catch (RuntimeException e) {
                // Signed out or offline: the page is still complete on its own.
            }
        });
    }

    @Override
    public void selectVersion(String versionId) {
        if (chooser == null || chooser.project().source() != ModRecord.Source.CURSEFORGE
                || chooser.changelogs().containsKey(versionId)) {
            return;
        }
        var request = chooserRequest;
        var project = chooser.project();
        if (!fetching.add(request + "/" + versionId)) {
            return;
        }
        background.execute(() -> {
            Optional<String> text;
            try {
                text = Optional.of(catalogs.get(project.source()).changelog(project.id(), versionId));
            } catch (RuntimeException e) {
                e.printStackTrace();
                text = Optional.empty();
            }
            var read = text;
            ui.accept(() -> {
                if (request == chooserRequest && chooser != null) {
                    var changelogs = new LinkedHashMap<>(chooser.changelogs());
                    changelogs.put(versionId, read);
                    chooser = new ModpacksState.Chooser(chooser.project(), chooser.other(), chooser.title(),
                            chooser.versions(), changelogs);
                    onChange.run();
                }
            });
        });
    }

    @Override
    public void closePage() {
        pageRequest++;
        page = null;
        panel = null;
        onChange.run();
    }

    private void closeChooser() {
        chooserRequest++;
        chooser = null;
    }

    @Override
    public void install(ProjectRef project, String versionId) {
        if (instance == null || pending > 0) {
            return;
        }
        var target = instance;
        var content = kind;
        var present = installed;
        var twin = chooser != null && chooser.project().equals(project)
                ? chooser.other()
                : page != null && page.project().ref().equals(project) ? page.other() : Optional.<ProjectRef>empty();
        var loaders = loaders();
        run(() -> planner.install(target, content, project, Optional.ofNullable(versionId),
                joined(present, companions(target, content)), twin, loaders),
                planned -> {
                    plan = planned;
                            closeChooser();
                });
    }

    // Reads both files, writing again the moves Prism undid.
    private Grouped grouped() {
        var own = groupStore.load().value();
        var read = prismGroups.understood();
        if (read.isEmpty()) {
            // Settling moves against a file that only looks empty would forget them.
            return new Grouped(own, Map.of(), true);
        }
        var prism = read.get();
        var done = own.reconcile(prism, movedNow);
        if (done.state().equals(own) && done.write().isEmpty()) {
            return new Grouped(own, prism, false);
        }
        try {
            write(done);
        } catch (ModrinthException e) {
            // Tried again the next time the list is read.
            return new Grouped(own, prism, false);
        }
        return new Grouped(done.state(), prismGroups.read(), false);
    }

    // Prism's file first, so a group file that refuses the change leaves nothing half done.
    private void write(InstanceGroups.Update update) {
        update.write().forEach(prismGroups::assign);
        movedNow.addAll(update.write().keySet());
        groupStore.update(old -> update.state());
    }

    private void regroup(BiFunction<InstanceGroups, Map<String, String>, InstanceGroups.Update> change) {
        if (pending > 0) {
            return;
        }
        run(() -> {
            var update = change.apply(groupStore.load().value(), prismGroups.read());
            write(update);
            var now = prismGroups.understood();
            return new Grouped(update.state(), now.orElseGet(Map::of), now.isEmpty());
        }, done -> grouped = done);
    }

    private static String folder(Instance instance) {
        return instance.root().getFileName().toString();
    }

    @Override
    public void moveInstance(Instance moved, String group, String subId) {
        regroup((own, prism) -> own.assign(folder(moved), group, subId,
                prismGroups.require().getOrDefault(folder(moved), "")));
    }

    @Override
    public void saveInstanceGroup(String name, String newName, String color, String icon) {
        if (!newName.isBlank()) {
            regroup((own, prism) -> own.saveGroup(name, newName.strip(), color, icon, prismGroups.require()));
        }
    }

    @Override
    public void saveSubgroup(InstanceGroups.Sub sub) {
        var kept = sub.id().isEmpty()
                ? new InstanceGroups.Sub(UUID.randomUUID().toString(), sub.parent(), sub.name(), sub.color(),
                        sub.icon())
                : sub;
        regroup((own, prism) -> new InstanceGroups.Update(own.saveSub(kept), Map.of()));
    }

    @Override
    public void deleteInstanceGroup(String name) {
        regroup((own, prism) -> own.deleteGroup(name, prismGroups.require()));
    }

    @Override
    public void deleteSubgroup(String id) {
        regroup((own, prism) -> new InstanceGroups.Update(own.deleteSub(id), Map.of()));
    }

    @Override
    public void pick(ProjectRef project, String title, boolean on) {
        if (instance == null) {
            return;
        }
        if (on) {
            picked.put(project, title);
        } else {
            picked.remove(project);
        }
        onChange.run();
    }

    @Override
    public void clearPicked() {
        picked.clear();
        onChange.run();
    }

    @Override
    public void installPicked() {
        if (instance == null || pending > 0 || picked.isEmpty()) {
            return;
        }
        var target = instance;
        var content = kind;
        var present = installed;
        var wanted = new LinkedHashMap<>(picked);
        var loaders = loaders();
        run(() -> collection(target, content, wanted, present, loaders), planned -> {
            plan = planned;
            planOfPicked = planned;
            closeChooser();
        });
    }

    @Override
    public void confirm() {
        if (pending > 0) {
            return;
        }
        if (plan != null && !plan.items().isEmpty()) {
            var content = kind;
            var items = plan.items();
            if (plan == planOfPicked) {
                picked.clear();
            }
            plan = null;
            hold(items.stream().map(item -> new Changes.Step(content, new Change.Put(item))).toList(),
                    History.Kind.CHANGE, label(items.stream().map(item -> item.project().title()).toList()));
        } else if (past != null && past.plan() != null && !past.plan().steps().isEmpty()) {
            var steps = past.plan().steps();
            var label = named(past, past.selected());
            past = new ModpacksState.Past(past.points(), past.selected(), past.withNow(), past.changes(), null);
            hold(steps, History.Kind.RESTORE, label);
        }
    }

    private void hold(List<Changes.Step> steps, History.Kind after, String label) {
        held = steps;
        heldKind = after;
        heldLabel = label;
        blocked = steps.stream()
                .flatMap(step -> step.change() instanceof Change.Put put ? Stream.of(put.item()) : Stream.empty())
                .filter(item -> item.action() != InstallPlan.Action.ENABLE && item.version().file().url().isEmpty())
                .map(item -> new ModpacksState.Waiting(item, Optional.empty()))
                .toList();
        if (blocked.isEmpty()) {
            apply();
        } else {
            onChange.run();
            scanDownloads();
        }
    }

    @Override
    public void scanDownloads() {
        var wanted = blocked.stream()
                .filter(waiting -> waiting.found().isEmpty())
                .map(waiting -> waiting.item().version().file())
                .toList();
        if (wanted.isEmpty() || scanning) {
            return;
        }
        scanning = true;
        var waitingFor = held;
        background.execute(() -> {
            Map<FileRef, Path> files;
            try {
                files = DownloadFolder.find(DownloadFolder.list(downloads), wanted);
            } catch (RuntimeException e) {
                e.printStackTrace();
                files = Map.of();
            }
            var arrived = files;
            ui.accept(() -> {
                scanning = false;
                if (held == waitingFor) {
                    arrived(arrived);
                }
            });
        });
    }

    @Override
    public void supply(Path file) {
        if (blocked.isEmpty() || pending > 0) {
            return;
        }
        var wanted = blocked.stream().map(waiting -> waiting.item().version().file()).toList();
        run(() -> DownloadFolder.find(List.of(file), wanted), matched -> {
            if (matched.isEmpty()) {
                messageKey = "error.bad_download";
            } else {
                arrived(matched);
            }
        });
    }

    // Everything is applied as one change once the last file is there.
    private void arrived(Map<FileRef, Path> files) {
        if (files.isEmpty()) {
            return;
        }
        blocked = blocked.stream()
                .map(waiting -> {
                    var file = files.get(waiting.item().version().file());
                    return file == null ? waiting : new ModpacksState.Waiting(waiting.item(), Optional.of(file));
                })
                .toList();
        if (blocked.stream().allMatch(waiting -> waiting.found().isPresent())) {
            apply();
        } else {
            onChange.run();
        }
    }

    private void apply() {
        var local = new HashMap<InstallPlan.Item, Path>();
        blocked.forEach(waiting -> waiting.found().ifPresent(file -> local.put(waiting.item(), file)));
        var steps = held.stream()
                .map(step -> step.change() instanceof Change.Put put
                        ? new Changes.Step(step.kind(), new Change.Put(put.item(),
                                Optional.ofNullable(local.get(put.item())), put.enabled(), put.record()))
                        : step)
                .toList();
        var after = heldKind;
        var label = heldLabel;
        drop();
        change(steps, after, label);
    }

    private void drop() {
        held = List.of();
        blocked = List.of();
    }

    @Override
    public void cancel() {
        draft = null;
        plan = null;
        if (past != null) {
            past = new ModpacksState.Past(past.points(), past.selected(), past.withNow(), past.changes(), null);
        }
        closeChooser();
        drop();
        warnings = List.of();
        warned = List.of();
        onChange.run();
    }

    @Override
    public void checkUpdates() {
        if (instance == null || pending > 0) {
            return;
        }
        var target = instance;
        var content = kind;
        var present = installed;
        run(() -> planner.updates(target, content, present), newer -> {
            updates.clear();
            newer.items().forEach(item -> item.current().ifPresent(current -> updates.put(current.file(), item)));
            if (newer.failure().isPresent()) {
                messageKey = "error." + newer.failure().get().code();
                messageSite = newer.failure().get().site();
            } else if (newer.items().isEmpty()) {
                messageKey = "modpacks.up_to_date";
            }
        });
    }

    @Override
    public void update(Installed target) {
        var item = updates.get(target.file());
        if (item != null) {
            planUpdates(List.of(item));
        }
    }

    @Override
    public void updateAll() {
        planUpdates(List.copyOf(updates.values()));
    }

    @Override
    public void update(List<Installed> targets) {
        planUpdates(targets.stream().map(target -> updates.get(target.file())).filter(Objects::nonNull).toList());
    }

    @Override
    public void remove(Installed target) {
        remove(List.of(target));
    }

    @Override
    public void remove(List<Installed> targets) {
        if (instance == null || pending > 0 || targets.isEmpty()) {
            return;
        }
        var files = targets.stream().map(Installed::file).toList();
        var staying = joined(installed, companions).stream()
                .filter(item -> !files.contains(item.file()))
                .toList();
        var needing = targets.stream()
                .flatMap(target -> Planner.dependents(
                        Stream.concat(staying.stream(), Stream.of(target)).toList(), target,
                        Optional.ofNullable(twins.get(target.file()))).stream())
                .distinct()
                .toList();
        if (!needing.isEmpty() && !files.equals(warned)) {
            warnings = needing;
            warned = files;
            onChange.run();
            return;
        }
        warnings = List.of();
        warned = List.of();
        var content = kind;
        change(targets.stream().map(target -> new Changes.Step(content, new Change.Remove(target))).toList(),
                History.Kind.CHANGE, label(targets.stream().map(Installed::title).toList()));
    }

    @Override
    public void enable(Installed target, boolean enabled) {
        if (instance == null || pending > 0) {
            return;
        }
        change(List.of(new Changes.Step(kind, new Change.Toggle(target, enabled))), History.Kind.CHANGE,
                target.title());
    }

    @Override
    public void enableAll(List<Installed> items, boolean enabled) {
        if (instance == null || pending > 0) {
            return;
        }
        var changed = items.stream().filter(item -> !item.directory() && item.enabled() != enabled).toList();
        if (!changed.isEmpty()) {
            change(changed.stream().map(item -> new Changes.Step(kind, new Change.Toggle(item, enabled))).toList(),
                    History.Kind.CHANGE, label(changed.stream().map(Installed::title).toList()));
        }
    }

    @Override
    public void createFolder(String parent, String name) {
        organize(shelf -> shelf.create(parent, name));
    }

    @Override
    public void moveToNewFolder(List<Installed> items, String name) {
        organize(shelf -> {
            var made = shelf.create("", name);
            var folder = made.folders().getLast().id();
            for (var item : items) {
                var twin = Optional.ofNullable(twins.get(item.file()));
                made = made.assign(user.linked(ItemKeys.read(item, twin)), "")
                        .assign(ItemKeys.written(item, twin), folder);
            }
            return made;
        });
    }

    @Override
    public void renameFolder(String id, String name) {
        organize(shelf -> shelf.rename(id, name));
    }

    @Override
    public boolean styleFolder(String id, String name, String icon, String color, Shelf.Rule rule) {
        return organize(kind, shelf -> shelf.rename(id, name).style(id, icon, color, rule));
    }

    @Override
    public void deleteFolder(String id) {
        organize(shelf -> shelf.delete(id));
    }

    @Override
    public void moveFolder(String id, String parent) {
        organize(shelf -> shelf.move(id, parent));
    }

    @Override
    public void moveToFolder(List<Installed> items, String folder) {
        organize(shelf -> {
            for (var item : items) {
                var twin = Optional.ofNullable(twins.get(item.file()));
                // Older keys of the same item must not send it back.
                shelf = shelf.assign(user.linked(ItemKeys.read(item, twin)), "")
                        .assign(ItemKeys.written(item, twin), folder);
            }
            return shelf;
        });
    }

    @Override
    public void openGroup(String group, boolean open) {
        organize(shelf -> shelf.open(group, open));
    }

    @Override
    public void saveTag(Tag tag) {
        remember(current -> current.saveTag(tag));
    }

    @Override
    public void editTag(String id, String name, String group) {
        remember(current -> current.editTag(id, name, group));
    }

    @Override
    public void saveGroup(TagGroup group) {
        remember(current -> group.id().isEmpty()
                || current.groups().stream().anyMatch(known -> known.id().equals(group.id()))
                        ? current.saveGroup(group)
                        : current);
    }

    @Override
    public void deleteGroup(String id) {
        remember(current -> current.deleteGroup(id));
    }

    @Override
    public void moveGroup(String id, int index) {
        remember(current -> current.moveGroup(id, index));
    }

    @Override
    public void deleteTag(String id) {
        remember(current -> current.deleteTag(id));
    }

    @Override
    public void tag(List<Installed> items, String tag, boolean on) {
        var keys = items.stream()
                .flatMap(item -> {
                    var twin = Optional.ofNullable(twins.get(item.file()));
                    return (on ? ItemKeys.written(item, twin) : user.linked(ItemKeys.read(item, twin))).stream();
                })
                .toList();
        remember(current -> current.tag(keys, tag, on));
    }

    @Override
    public void collect(String collection, String newName, List<Installed> items) {
        var entries = items.stream()
                .flatMap(item -> item.record()
                        .filter(record -> record.source() != ModRecord.Source.NONE)
                        .map(record -> new ModCollection.Entry(kind, record.source(), record.projectId(), item.title()))
                        .stream())
                .toList();
        var skipped = items.size() - entries.size();
        if (entries.isEmpty()) {
            say("modpacks.collect_skipped", String.valueOf(skipped));
            return;
        }
        add(collection, newName, entries, skipped);
    }

    @Override
    public void collectProject(String collection, String newName, ProjectRef project, String name) {
        add(collection, newName, List.of(new ModCollection.Entry(kind, project.source(), project.id(), name)), 0);
    }

    private void add(String collection, String newName, List<ModCollection.Entry> entries, int skipped) {
        var id = collection.isEmpty() ? UUID.randomUUID().toString() : collection;
        var saved = remember(current -> (collection.isEmpty() ? current.createCollection(id, newName) : current)
                .add(id, entries));
        if (!saved) {
            return;
        }
        var target = user.collections().stream().filter(found -> found.id().equals(id)).findFirst();
        if (target.isEmpty()) {
            messageKey = "error.collection_gone";
            onChange.run();
        } else if (skipped > 0) {
            say("modpacks.collect_skipped", String.valueOf(skipped));
        } else {
            say("modpacks.collected", target.get().name());
        }
    }

    private void say(String key, String argument) {
        messageKey = key;
        messageSite = null;
        messageArg = argument;
        onChange.run();
    }

    @Override
    public void createCollection(String name) {
        remember(current -> current.createCollection(UUID.randomUUID().toString(), name));
    }

    @Override
    public void renameCollection(String id, String name) {
        remember(current -> current.renameCollection(id, name));
    }

    @Override
    public void describeCollection(String id, String description) {
        remember(current -> current.describeCollection(id, description));
    }

    @Override
    public void removeFromCollection(String id, ModCollection.Entry entry) {
        remember(current -> current.remove(id, entry));
    }

    @Override
    public void deleteCollection(String id) {
        remember(current -> current.deleteCollection(id));
    }

    @Override
    public void describeEntries(String id) {
        var refs = entries(id).stream()
                .map(ModCollection.Entry::ref)
                .filter(ref -> !about.containsKey(ref))
                .toList();
        catalogs.forEach((source, catalog) -> {
            var ids = refs.stream().filter(ref -> ref.source() == source).map(ProjectRef::id).toList();
            if (ids.isEmpty()) {
                return;
            }
            details.execute(() -> {
                try {
                    var known = catalog.about(ids);
                    ui.accept(() -> {
                        known.forEach((project, found) -> about.put(new ProjectRef(source, project), found));
                        onChange.run();
                    });
                } catch (RuntimeException e) {
                    // The list still has the names it was saved with.
                    e.printStackTrace();
                }
            });
        });
    }

    private List<ModCollection.Entry> entries(String collection) {
        return user.collections().stream()
                .filter(found -> found.id().equals(collection))
                .findFirst()
                .map(ModCollection::entries)
                .orElse(List.of());
    }

    @Override
    public void installCollection(String id, ContentKind content, Instance target) {
        var wanted = new LinkedHashMap<ProjectRef, String>();
        entries(id).stream()
                .filter(entry -> entry.kind() == content)
                .forEach(entry -> wanted.put(entry.ref(), entry.name()));
        if (pending > 0 || wanted.isEmpty()) {
            return;
        }
        leave();
        instance = target;
        kind = content;
        searching = false;
        query = "";
        filter = "";
        run(() -> planned(target, content, wanted), done -> {
            var read = done.content();
            loaded(new Content(read.installed(), read.companions(), read.undoable(), read.messageKey(), organization(target).load(),
                    library.load()));
            plan = done.plan();
            if (done.messageKey() != null) {
                messageKey = done.messageKey();
            }
        });
    }

    private Planned planned(Instance target, ContentKind content, Map<ProjectRef, String> wanted) {
        var found = content(target, content);
        try {
            return new Planned(found, collection(target, content, wanted, found.installed(), List.of()), null);
        } catch (ModrinthException e) {
            return new Planned(found, null, "error." + e.code());
        }
    }

    private InstallPlan collection(Instance target, ContentKind content, Map<ProjectRef, String> wanted,
            List<Installed> present, List<Loader> loaders) {
        Collection<ProjectRef> elsewhere = List.of();
        try {
            var identified = planner.identify(present);
            present = named(present, identified.records());
            elsewhere = identified.twins().values();
        } catch (ModrinthException e) {
            // Files nobody can name are left to the names they have.
        }
        return planner.collection(target, content, wanted, joined(present, companions(target, content)), elsewhere,
                loaders);
    }

    private boolean remember(UnaryOperator<UserLibrary> change) {
        messageKey = null;
        messageSite = null;
        var saved = false;
        try {
            user = library.update(change);
            saved = true;
        } catch (ModrinthException e) {
            messageKey = "error." + e.code();
        }
        onChange.run();
        return saved;
    }

    private void keep(JsonStore.Loaded<UserLibrary> loaded) {
        user = loaded.value();
        if (loaded.damaged() && messageKey == null) {
            messageKey = "error.organize_damaged";
        }
    }

    private void organize(UnaryOperator<Shelf> change) {
        organize(kind, change);
    }

    private boolean organize(ContentKind content, UnaryOperator<Shelf> change) {
        if (instance == null) {
            return false;
        }
        messageKey = null;
        messageSite = null;
        try {
            organization = organization(instance)
                    .update(current -> current.with(content, change.apply(current.shelf(content))));
        } catch (ModrinthException e) {
            messageKey = "error." + e.code();
            onChange.run();
            return false;
        }
        onChange.run();
        return true;
    }

    private static JsonStore<Organization> organization(Instance target) {
        return new JsonStore<>(target.root().resolve(Organization.FILE), Organization.class, Organization::empty);
    }

    @Override
    public void lock(Installed target, boolean locked) {
        if (instance == null || pending > 0 || target.record().isEmpty()) {
            return;
        }
        var edited = instance;
        var content = kind;
        if (locked) {
            updates.remove(target.file());
        }
        edit(() -> editing(edited, content, () -> recorded(edited, History.Kind.CHANGE, target.title(),
                () -> changes.lock(edited, content, target, locked))));
    }

    @Override
    public void undo() {
        if (instance == null || pending > 0) {
            return;
        }
        var edited = instance;
        var content = kind;
        updates.clear();
        var label = undoable == null ? "" : undoable;
        edit(() -> {
            var warning = recorded(edited, History.Kind.UNDO, label, () -> changes.undo(edited));
            return warned(content(edited, content), warning);
        });
    }

    @Override
    public void settings() {
        if (instance == null || pending > 0) {
            return;
        }
        pastRequest++;
        past = null;
        dropCheck();
        var target = instance;
        read(() -> new ModpacksState.Editor(ConfigFiles.list(target), null, null));
    }

    @Override
    public void closeSettings() {
        editorRequest++;
        editor = null;
        onChange.run();
    }

    @Override
    public void openSetting(String path) {
        if (instance == null || pending > 0) {
            return;
        }
        pastRequest++;
        past = null;
        dropCheck();
        var target = instance;
        read(() -> editorOn(target, path));
    }

    private void reread() {
        var target = instance;
        var selected = editor.selected();
        read(() -> editorOn(target, selected));
    }

    // A file that is gone stays selected without text, so what was being typed into it can still be saved.
    private static ModpacksState.Editor editorOn(Instance target, String selected) {
        var files = ConfigFiles.list(target);
        return new ModpacksState.Editor(files, selected,
                files.contains(selected) ? ConfigFiles.read(target, selected).text() : null);
    }

    private void read(Supplier<ModpacksState.Editor> work) {
        var asked = editorRequest;
        run(work, made -> {
            if (asked == editorRequest) {
                editor = made;
            }
        });
    }

    @Override
    public void saveSetting(String path, String base, String text) {
        if (editor == null || pending > 0) {
            return;
        }
        var target = instance;
        var content = kind;
        var file = target.gameDir().resolve(path);
        var label = file.getFileName().toString();
        edit(() -> editing(target, content, () -> {
            // No base means the user was told the file is gone and wants it back.
            ConfigFiles.Text now;
            if (!ConfigFiles.list(target).contains(path) && !Files.exists(file, LinkOption.NOFOLLOW_LINKS)) {
                if (base != null) {
                    return "error.config_deleted";
                }
                now = new ConfigFiles.Text("", false, false);
            } else {
                now = ConfigFiles.read(target, path);
                if (!now.text().equals(base)) {
                    return "error.config_changed";
                }
            }
            var write = new Change.Write(file, ConfigFiles.encode(now, text));
            return recorded(target, History.Kind.CHANGE, label,
                    () -> changes.apply(target, List.of(new Changes.Step(write)), label));
        }));
    }

    @Override
    public boolean note(Instance owner, Installed target, Optional<ProjectRef> twin, String text) {
        // The field may be left after the screen has moved on, so the file says which kind it was.
        var content = Stream.of(ContentKind.values())
                .filter(candidate -> owner.folder(candidate).equals(target.file().getParent()))
                .findFirst();
        if (content.isEmpty()) {
            return false;
        }
        UnaryOperator<Shelf> noted = shelf ->
                shelf.note(ItemKeys.read(target, twin), ItemKeys.written(target, twin), text);
        if (instance != null && owner.root().equals(instance.root())) {
            return organize(content.get(), noted);
        }
        try {
            organization(owner).update(current ->
                    current.with(content.get(), noted.apply(current.shelf(content.get()))));
        } catch (ModrinthException e) {
            messageKey = "error." + e.code();
            onChange.run();
            return false;
        }
        return true;
    }

    @Override
    public void history() {
        if (instance == null || pending > 0) {
            return;
        }
        editorRequest++;
        editor = null;
        dropCheck();
        var target = instance;
        var saved = new boolean[1];
        show(() -> {
            saved[0] = mark(target, History.Kind.OTHER, "");
            return read(target, null, false);
        }, made -> {
            past = made;
            if (!saved[0]) {
                messageKey = HISTORY_FAILED;
            }
        });
    }

    @Override
    public void check() {
        if (instance == null || pending > 0) {
            return;
        }
        // The fixes act on what is listed, so the list has to be the mods.
        kind(ContentKind.MOD);
        pastRequest++;
        past = null;
        editorRequest++;
        editor = null;
        check = new ModpacksState.Check(null);
        examine();
    }

    @Override
    public void closeCheck() {
        dropCheck();
        onChange.run();
    }

    @Override
    public void searchFor(String modId) {
        if (instance == null) {
            return;
        }
        dropCheck();
        searching = true;
        closePage();
        search(modId);
    }

    private void dropCheck() {
        checkRequest++;
        check = null;
    }

    private void examine() {
        var target = instance;
        var asked = ++checkRequest;
        run(() -> {
            var root = instances.folder().getParent();
            var mods = Library.list(target, ContentKind.MOD);
            var findings = Checkup.run(target, mods, PrismSetup.read(target, root, PrismSetup.totalMemory()),
                    PrismSetup.majors(target.minecraft(), root, meta), sums);
            return new ModpacksState.Check(findings, lastFailure(target, mods));
        }, made -> {
            if (asked == checkRequest) {
                check = made;
            }
        });
    }

    // What a failed run left behind can be anything; reading it must not take the rest of the check down.
    private static ModpacksState.Crash lastFailure(Instance target, List<Installed> mods) {
        try {
            return Crashes.latest(target).map(found -> crash(found, mods)).orElse(null);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static ModpacksState.Crash crash(Crashes.Evidence evidence, List<Installed> mods) {
        var diagnosis = CrashAnalyzer.analyze(evidence, mods);
        return new ModpacksState.Crash(evidence.file(), evidence.when(), evidence.modsChanged(), evidence.ranAgain(),
                diagnosis.causes(), diagnosis.excerpt());
    }

    @Override
    public void closeHistory() {
        pastRequest++;
        past = null;
        onChange.run();
    }

    @Override
    public void selectPoint(String id) {
        if (past != null && pending == 0) {
            showPast(id, past.withNow());
        }
    }

    @Override
    public void compareWithNow(boolean now) {
        if (past != null && pending == 0) {
            showPast(past.selected(), now);
        }
    }

    @Override
    public void saveVersion(String name) {
        if (past == null || pending > 0 || name.isBlank()) {
            return;
        }
        var target = instance;
        show(() -> {
            history.save(target, History.Kind.NAMED, name.strip());
            return read(target, null, false);
        }, made -> past = made);
    }

    @Override
    public void restore(String id) {
        if (past == null || pending > 0) {
            return;
        }
        var target = instance;
        var shown = past;
        show(() -> Restore.plan(target, history.read(target, id), history, planner),
                plan -> past = new ModpacksState.Past(shown.points(), id, shown.withNow(), shown.changes(), plan));
    }

    private void showPast(String selected, boolean withNow) {
        var target = instance;
        show(() -> read(target, selected, withNow), made -> past = made);
    }

    private <T> void show(Supplier<T> work, Consumer<T> done) {
        var asked = pastRequest;
        run(work, result -> {
            if (asked == pastRequest) {
                done.accept(result);
            }
        });
    }

    // The newest point where none is asked for.
    private ModpacksState.Past read(Instance target, String selected, boolean withNow) {
        var points = history.points(target);
        if (points.isEmpty()) {
            return new ModpacksState.Past(points, null, withNow, null, null);
        }
        var index = 0;
        for (var number = 0; number < points.size(); number++) {
            if (points.get(number).id().equals(selected)) {
                index = number;
            }
        }
        var snapshot = history.read(target, points.get(index).id());
        HistoryDiff.Changelog found = null;
        if (withNow) {
            found = HistoryDiff.between(snapshot, history.current(target));
        } else if (index + 1 < points.size()) {
            found = HistoryDiff.between(history.read(target, points.get(index + 1).id()), snapshot);
        }
        return new ModpacksState.Past(points, points.get(index).id(), withNow, found, null);
    }

    // What the undo button says after going back: the name of the point, or else when it was made.
    private static String named(ModpacksState.Past shown, String id) {
        return shown.points().stream()
                .filter(point -> point.id().equals(id))
                .map(point -> point.kind() == History.Kind.NAMED
                        ? point.detail()
                        : DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT)
                                .format(point.at().atZone(ZoneId.systemDefault())))
                .findFirst()
                .orElse("");
    }

    /** Takes back changes that a crash or a kill left halfway, without waiting for the tab to be opened. */
    public void recover() {
        background.execute(() -> {
            try {
                instances.list().forEach(this::recover);
            } catch (RuntimeException e) {
                e.printStackTrace();
            }
        });
    }

    private void recover(Instance found) {
        try {
            changes.recover(found);
        } catch (RuntimeException e) {
            // One instance that cannot be repaired now must not hide the others; the copies stay on disk.
            e.printStackTrace();
        }
    }

    private List<ModpacksState.Summary> summaries() {
        return instances.list().stream()
                .peek(this::recover)
                .map(this::summary)
                .toList();
    }

    private ModpacksState.Summary summary(Instance found) {
        try {
            var mods = Library.list(found, ContentKind.MOD);
            var enabled = mods.stream().filter(item -> item.enabled() && !item.directory()).count();
            return new ModpacksState.Summary(found, instances.icon(found), mods.size(), (int) enabled);
        } catch (UncheckedIOException e) {
            e.printStackTrace();
            return new ModpacksState.Summary(found, instances.icon(found), -1, 0);
        }
    }

    private void planUpdates(List<InstallPlan.Item> chosen) {
        if (instance == null || pending > 0 || chosen.isEmpty()) {
            return;
        }
        var target = instance;
        var content = kind;
        var present = installed;
        run(() -> planner.complete(target, content, chosen, joined(present, companions(target, content))),
                found -> plan = found);
    }

    static String label(List<String> titles) {
        return titles.size() < 3 ? String.join(", ", titles) : titles.getFirst() + " +" + (titles.size() - 1);
    }

    private void change(List<Changes.Step> steps, History.Kind after, String label) {
        var edited = instance;
        var content = kind;
        edit(() -> editing(edited, content,
                () -> recorded(edited, after, label, () -> changes.apply(edited, steps, label))));
    }

    // A point before, in case something changed outside, and one after. Returns the notice to show, if any.
    private String recorded(Instance target, History.Kind after, String label, Runnable change) {
        var before = mark(target, History.Kind.OTHER, "");
        change.run();
        return mark(target, after, label) && before ? null : HISTORY_FAILED;
    }

    // A history that cannot be written must not stop what the user asked for.
    private boolean mark(Instance target, History.Kind kind, String detail) {
        try {
            var first = kind == History.Kind.OTHER && history.points(target).isEmpty();
            history.save(target, first ? History.Kind.START : kind, detail);
            return true;
        } catch (RuntimeException e) {
            e.printStackTrace();
            return false;
        }
    }

    // A mod that changed outside means the list on screen is stale: it is read again and the reason shown.
    private Content editing(Instance target, ContentKind content, Supplier<String> edit) {
        String warning = null;
        try {
            warning = edit.get();
        } catch (ModrinthException e) {
            if (!e.code().equals("changed_outside")) {
                throw e;
            }
            var found = content(target, content);
            return new Content(found.installed(), found.companions(), found.undoable(), "error." + e.code(), found.organization(),
                    found.library());
        }
        return warned(content(target, content), warning);
    }

    private static Content warned(Content read, String warning) {
        return warning == null
                ? read
                : new Content(read.installed(), read.companions(), read.undoable(), warning, read.organization(), read.library());
    }

    /** Reads again what Prism may have changed, without holding the screen. */
    public void sync() {
        if (pending > 0 || draft != null || plan != null || !blocked.isEmpty()) {
            return;
        }
        var target = instance;
        var content = kind;
        var token = generation;
        var listed = installed;
        var known = summaries;
        background.execute(() -> {
            try {
                if (target == null) {
                    var found = summaries();
                    var groups = grouped();
                    ui.accept(() -> {
                        if (token == generation && pending == 0 && summaries == known
                                && (!found.equals(known) || !groups.equals(grouped))) {
                            summaries = found;
                            grouped = groups;
                            onChange.run();
                        }
                    });
                } else {
                    var found = content(target, content);
                    ui.accept(() -> {
                        if (token == generation && pending == 0 && installed == listed
                                && !fingerprint(found.installed()).equals(fingerprint(listed))) {
                            loaded(found);
                            onChange.run();
                        }
                    });
                }
            } catch (RuntimeException e) {
                e.printStackTrace();
            }
        });
    }

    // Records worked out from the sum are not on disk, so they do not count as a difference.
    private static List<String> fingerprint(List<Installed> list) {
        return list.stream()
                .map(item -> item.file() + "\n" + (item.recordFile().isPresent()
                        ? item.record().map(ModRecord::toToml).orElse("")
                        : ""))
                .sorted()
                .toList();
    }

    private void leave() {
        generation++;
        pageRequest++;
        installed = List.of();
        updates.clear();
        twins.clear();
        facts = Map.of();
        found = null;
        pager = null;
        latest.clear();
        searchRequest++;
        page = null;
        panel = null;
        closeChooser();
        plan = null;
        picked.clear();
        drop();
        warnings = List.of();
        warned = List.of();
        undoable = null;
        companions = List.of();
        organization = Organization.empty();
        past = null;
        editorRequest++;
        editor = null;
        dropCheck();
    }

    private void load() {
        var target = instance;
        var content = kind;
        run(() -> content(target, content), this::loaded);
    }

    // What sits in the other folders, which a dependency of these may already be.
    private static List<Installed> companions(Instance target, ContentKind content) {
        return Library.listAll(target).stream()
                .filter(item -> ContentKind.of(item).filter(content::equals).isEmpty())
                .toList();
    }

    private static List<Installed> joined(List<Installed> first, List<Installed> second) {
        return Stream.concat(first.stream(), second.stream()).toList();
    }

    private Content content(Instance target, ContentKind content) {
        recover(target);
        return new Content(Library.list(target, content), companions(target, content), changes.undoable(target).orElse(null), null,
                organization(target).load(), library.load());
    }

    private void loaded(Content content) {
        if (content.messageKey() != null) {
            messageKey = content.messageKey();
        }
        followPanel(content.installed());
        installed = content.installed();
        companions = content.companions();
        undoable = content.undoable();
        // Read on this thread again: a note may have been written since the background read it.
        organization = organization(instance).load().value();
        if (content.organization().damaged() && messageKey == null) {
            messageKey = "error.organize_damaged";
        }
        keep(content.library());
        var files = installed.stream().map(Installed::file).collect(Collectors.toSet());
        updates.keySet().retainAll(files);
        twins.keySet().retainAll(files);
        recall(installed);
        identify();
    }

    // A change renames files: the panel stays with the same mod, or closes when that mod is gone.
    private void followPanel(List<Installed> now) {
        if (panel == null || panel.file() == null || now.stream().anyMatch(item -> item.file().equals(panel.file()))) {
            return;
        }
        var before = installed.stream().filter(item -> item.file().equals(panel.file())).findFirst();
        var found = before.flatMap(old -> now.stream()
                        .filter(item -> old.record().isPresent() && item.record()
                                .filter(record -> record.ref().equals(old.record().get().ref())).isPresent())
                        .findFirst()
                        .or(() -> now.stream().filter(item -> item.filename().equals(old.filename())).findFirst()))
                .map(Installed::file);
        if (found.isPresent()) {
            panel = new ModpacksState.Panel(found.get(), panel.details(), panel.request());
        } else {
            pageRequest++;
            page = null;
            panel = null;
        }
    }

    private void identify() {
        var listed = installed;
        var token = generation;
        facts = insight(listed, Map.copyOf(twins));
        if (listed.stream().allMatch(Installed::directory)) {
            return;
        }
        identifier.execute(() -> {
            if (token != generation) {
                return;
            }
            var named = listed;
            Map<Path, ProjectRef> found = null;
            try {
                var identified = planner.identify(listed);
                named = named(listed, identified.records());
                found = identified.twins();
            } catch (RuntimeException e) {
                // Offline or unreadable: these files keep their own names.
            }
            var shown = named;
            var elsewhere = found;
            if (elsewhere != null) {
                ui.accept(() -> {
                    if (token == generation && installed == listed) {
                        installed = shown;
                        twins.clear();
                        twins.putAll(elsewhere);
                        learn(shown);
                        recall(shown);
                        facts = insight(shown, twins);
                        onChange.run();
                    }
                });
            }
            if (token != generation) {
                return;
            }
            try {
                describe(shown, elsewhere == null ? Map.of() : elsewhere);
            } catch (RuntimeException e) {
                e.printStackTrace();
            }
            ui.accept(() -> {
                if (token == generation && installed == (elsewhere == null ? listed : shown)) {
                    facts = insight(installed, twins);
                    onChange.run();
                }
            });
        });
    }

    // The other site of a mod seen before, so it counts even while that site does not answer.
    private void recall(List<Installed> list) {
        list.forEach(item -> item.record()
                .filter(record -> record.source() != ModRecord.Source.NONE)
                .flatMap(record -> user.twinOf(record.ref()))
                .ifPresent(ref -> twins.putIfAbsent(item.file(), ref)));
    }

    // Keeps what was marked while these files were not recognised. A damaged file is left alone.
    private void learn(List<Installed> list) {
        var known = list.stream()
                .flatMap(item -> ItemKeys.known(item, Optional.ofNullable(twins.get(item.file()))).stream())
                .toList();
        var content = kind;
        try {
            if (user.learn(known) != user && !library.load().damaged()) {
                user = library.update(current -> current.learn(known));
            }
            var shelf = organization.shelf(content);
            if (shelf.learn(known) != shelf && !organization(instance).load().damaged()) {
                organization = organization(instance)
                        .update(current -> current.with(content, current.shelf(content).learn(known)));
            }
        } catch (ModrinthException e) {
            messageKey = "error." + e.code();
        }
    }

    private Map<Path, Insight.Facts> insight(List<Installed> list, Map<Path, ProjectRef> elsewhere) {
        var needs = new HashMap<ProjectRef, List<ProjectVersion.Dependency>>();
        joined(list, companions).forEach(item -> item.record().ifPresent(record -> {
            var known = declared.get(new ProjectRef(record.source(), record.versionId()));
            if (known != null) {
                needs.put(record.ref(), known);
            }
        }));
        return Insight.of(joined(list, companions), needs, about, elsewhere);
    }

    private void describe(List<Installed> list, Map<Path, ProjectRef> elsewhere) {
        var records = list.stream()
                .flatMap(item -> item.record().stream())
                .filter(record -> record.source() != ModRecord.Source.NONE)
                .toList();
        try (var sites = Executors.newVirtualThreadPerTaskExecutor()) {
            catalogs.forEach((source, catalog) -> sites.execute(() -> describe(source, catalog, records, elsewhere)));
        }
    }

    private void describe(ModRecord.Source source, Catalog catalog, List<ModRecord> records,
            Map<Path, ProjectRef> elsewhere) {
        var versions = records.stream()
                .filter(record -> record.source() == source
                        && !declared.containsKey(new ProjectRef(source, record.versionId())))
                .map(ModRecord::versionId)
                .toList();
        try {
            if (!versions.isEmpty()) {
                catalog.versionsById(versions).forEach(version ->
                        declared.put(new ProjectRef(source, version.id()), version.dependencies()));
            }
            var projects = Stream.concat(
                            Stream.concat(records.stream().map(ModRecord::ref), elsewhere.values().stream()),
                            records.stream().filter(record -> record.source() == source)
                                    .flatMap(record -> declared.getOrDefault(
                                            new ProjectRef(source, record.versionId()), List.of()).stream())
                                    .filter(dependency -> dependency.projectId() != null)
                                    .map(dependency -> new ProjectRef(source, dependency.projectId())))
                    // Creators are asked for apart, so a list without them is asked again.
                    .filter(ref -> ref.source() == source
                            && (!about.containsKey(ref) || about.get(ref).creators().isEmpty()))
                    .map(ProjectRef::id)
                    .distinct()
                    .toList();
            if (!projects.isEmpty()) {
                catalog.about(projects).forEach((id, known) -> about.put(new ProjectRef(source, id), known));
            }
        } catch (RuntimeException e) {
            e.printStackTrace();
        }
    }

    private static List<Installed> named(List<Installed> listed, Map<Path, ModRecord> found) {
        var named = new ArrayList<Installed>();
        for (var item : listed) {
            var record = found.get(item.file());
            named.add(record == null
                    ? item
                    : new Installed(item.file(), item.enabled(), item.directory(), Optional.of(record),
                            Optional.empty()));
        }
        named.sort(Comparator.comparing(Installed::title, String.CASE_INSENSITIVE_ORDER));
        return List.copyOf(named);
    }

    private <T> void run(Supplier<T> work, Consumer<T> done) {
        run(work, done, null);
    }

    // What touched the files is reported even when the user has left the instance in the meantime.
    private void edit(Supplier<Content> work) {
        run(work, content -> {
            // Queued ahead of the lookups loaded() starts, which may wait on a site for a long time.
            if (past != null) {
                showPast(null, false);
            }
            if (editor != null && editor.selected() != null) {
                reread();
            }
            if (check != null) {
                examine();
            }
            loaded(content);
        }, content -> {
            if (content.messageKey() != null) {
                messageKey = content.messageKey();
            }
        });
    }

    private <T> void run(Supplier<T> work, Consumer<T> done, Consumer<T> left) {
        var token = generation;
        pending++;
        messageKey = null;
        messageSite = null;
        onChange.run();
        background.execute(() -> {
            T value = null;
            Throwable error = null;
            try {
                value = work.get();
            } catch (Throwable e) {
                error = e;
            }
            var result = value;
            var failure = error;
            ui.accept(() -> {
                pending--;
                var here = token == generation;
                if (failure != null) {
                    if (here || left != null) {
                        fail(failure);
                    }
                } else if (here) {
                    done.accept(result);
                } else if (left != null) {
                    left.accept(result);
                }
                onChange.run();
            });
        });
    }

    private void fail(Throwable error) {
        switch (error) {
            case ModrinthException e -> messageKey = "error." + e.code();
            case UncheckedIOException e -> messageKey = "error.disk_error";
            default -> {
                error.printStackTrace();
                messageKey = "error.server_error";
            }
        }
    }
}
