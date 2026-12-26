package com.birblabs.crows.app;

import com.birblabs.crows.app.view.ModpackActions;
import com.birblabs.crows.app.view.ModpacksState;
import com.birblabs.crows.modpack.Change;
import com.birblabs.crows.modpack.Changes;
import com.birblabs.crows.modpack.ContentKind;
import com.birblabs.crows.modpack.InstallPlan;
import com.birblabs.crows.modpack.Installed;
import com.birblabs.crows.modpack.Instance;
import com.birblabs.crows.modpack.Instances;
import com.birblabs.crows.modpack.Library;
import com.birblabs.crows.modpack.Loader;
import com.birblabs.crows.modpack.MetaClient;
import com.birblabs.crows.modpack.ModRecord;
import com.birblabs.crows.modpack.ModrinthClient;
import com.birblabs.crows.modpack.ModrinthException;
import com.birblabs.crows.modpack.NewInstance;
import com.birblabs.crows.modpack.Planner;
import com.birblabs.crows.modpack.Project;
import com.birblabs.crows.modpack.ProjectRef;
import com.birblabs.crows.modpack.SearchQuery;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Collectors;

public final class ModpacksController implements ModpackActions {
    private record Content(List<Installed> installed, String undoable, String messageKey) {}

    private record Created(Instance instance, List<ModpacksState.Summary> summaries) {}

    private final Instances instances;
    private final Planner planner;
    private final Changes changes;
    private final ModrinthClient client;
    private final MetaClient meta;
    private final Executor background;
    private final Consumer<Runnable> ui;
    private final Runnable onChange;

    private List<ModpacksState.Summary> summaries = List.of();
    private String messageKey;
    private int pending;

    private Instance instance;
    private ContentKind kind = ContentKind.MOD;
    private boolean searching;
    private String filter = "";
    private String query = "";
    private List<Installed> installed = List.of();
    private final Map<Path, InstallPlan.Item> updates = new LinkedHashMap<>();
    private List<Project> results = List.of();
    private ModpacksState.Page page;
    private InstallPlan plan;
    private List<String> warnings = List.of();
    private Path warned;
    private String undoable;
    private ModpacksState.Draft draft;

    // Replies that belong to an instance, or to a mod page, that was left are dropped.
    private int generation;
    private int pageRequest;

    public ModpacksController(Instances instances, Planner planner, Changes changes, ModrinthClient client,
            MetaClient meta, Executor background, Consumer<Runnable> ui, Runnable onChange) {
        this.instances = instances;
        this.planner = planner;
        this.changes = changes;
        this.client = client;
        this.meta = meta;
        this.background = background;
        this.ui = ui;
        this.onChange = onChange;
    }

    public ModpacksState state() {
        var open = instance == null ? null : new ModpacksState.Open(instance, kind, searching, filter, installed,
                new LinkedHashMap<>(updates), results, page, plan, warnings, undoable);
        return new ModpacksState(summaries, open, draft, pending > 0, messageKey);
    }

    @Override
    public void newInstance() {
        run(meta::minecraft, versions -> draft = new ModpacksState.Draft(versions,
                versions.isEmpty() ? "" : versions.getFirst(), Optional.empty(), List.of(), ""));
    }

    @Override
    public void choose(String minecraft, Loader loader, String loaderVersion) {
        if (draft == null) {
            return;
        }
        var chosen = Optional.ofNullable(loader);
        if (minecraft.equals(draft.minecraft()) && chosen.equals(draft.loader()) && loaderVersion != null) {
            draft = new ModpacksState.Draft(draft.minecraftVersions(), minecraft, chosen, draft.loaderVersions(),
                    loaderVersion);
            onChange.run();
            return;
        }
        draft = new ModpacksState.Draft(draft.minecraftVersions(), minecraft, chosen, List.of(), "");
        var wanted = draft;
        if (loader == null) {
            onChange.run();
            return;
        }
        run(() -> meta.versions(loader, minecraft), versions -> {
            if (draft == wanted) {
                draft = new ModpacksState.Draft(wanted.minecraftVersions(), minecraft, chosen, versions,
                        versions.isEmpty() ? "" : versions.getFirst().version());
            }
        });
    }

    @Override
    public void create(String name) {
        var wanted = draft;
        if (wanted == null || pending > 0 || wanted.loader().isPresent() && wanted.loaderVersion().isEmpty()) {
            return;
        }
        run(() -> {
            var created = NewInstance.create(instances.folder(), name, wanted.minecraft(), wanted.loader(),
                    wanted.loaderVersion());
            return new Created(created, summaries());
        }, done -> {
            draft = null;
            summaries = done.summaries();
            open(done.instance());
        });
    }

    @Override
    public void refresh() {
        run(this::summaries, listed -> {
            summaries = listed;
            if (instance != null) {
                load();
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
        if (value && results.isEmpty()) {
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
            results = List.of();
            messageKey = "error.no_loader";
            onChange.run();
            return;
        }
        var wanted = new SearchQuery(text, kind, instance.minecraft(), instance.loader(), 0);
        run(() -> client.search(wanted), found -> results = found);
    }

    @Override
    public void more() {
        if (instance == null || results.isEmpty() || pending > 0) {
            return;
        }
        var shown = results;
        var wanted = new SearchQuery(query, kind, instance.minecraft(), instance.loader(), shown.size());
        run(() -> client.search(wanted), found -> {
            var all = new LinkedHashMap<String, Project>();
            shown.forEach(project -> all.put(project.id(), project));
            found.forEach(project -> all.putIfAbsent(project.id(), project));
            results = List.copyOf(all.values());
        });
    }

    @Override
    public void view(String projectId) {
        if (instance == null) {
            return;
        }
        var request = ++pageRequest;
        var loaders = ModrinthClient.loaderIds(kind, instance.loader());
        var minecraft = Optional.of(instance.minecraft());
        run(() -> new ModpacksState.Page(client.project(projectId), client.versions(projectId, loaders, minecraft)),
                found -> {
                    if (request == pageRequest) {
                        page = found;
                    }
                });
    }

    @Override
    public void closePage() {
        pageRequest++;
        page = null;
        onChange.run();
    }

    @Override
    public void install(String projectId, String versionId) {
        if (instance == null || pending > 0) {
            return;
        }
        var target = instance;
        var content = kind;
        var present = installed;
        run(() -> planner.install(target, content, new ProjectRef(ModRecord.Source.MODRINTH, projectId),
                Optional.ofNullable(versionId), present),
                found -> plan = found);
    }

    @Override
    public void confirm() {
        if (plan == null || plan.items().isEmpty() || pending > 0) {
            return;
        }
        var items = plan.items();
        plan = null;
        change(items.stream().<Change>map(Change.Put::new).toList(),
                label(items.stream().map(item -> item.project().title()).toList()));
    }

    @Override
    public void cancel() {
        draft = null;
        plan = null;
        warnings = List.of();
        warned = null;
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
        run(() -> planner.updates(target, content, present), found -> {
            updates.clear();
            found.items().forEach(item -> item.current().ifPresent(current -> updates.put(current.file(), item)));
            if (found.failure().isPresent()) {
                messageKey = "error." + found.failure().get();
            } else if (found.items().isEmpty()) {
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
    public void remove(Installed target) {
        if (instance == null || pending > 0) {
            return;
        }
        var needing = Planner.dependents(installed, target, Optional.empty());
        if (!needing.isEmpty() && !target.file().equals(warned)) {
            warnings = needing;
            warned = target.file();
            onChange.run();
            return;
        }
        warnings = List.of();
        warned = null;
        change(List.of(new Change.Remove(target)), target.title());
    }

    @Override
    public void enable(Installed target, boolean enabled) {
        if (instance == null || pending > 0) {
            return;
        }
        change(List.of(new Change.Toggle(target, enabled)), target.title());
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
        edit(() -> editing(edited, content, () -> changes.lock(edited, content, target, locked)));
    }

    @Override
    public void undo() {
        if (instance == null || pending > 0) {
            return;
        }
        var edited = instance;
        var content = kind;
        updates.clear();
        edit(() -> {
            changes.undo(edited);
            return content(edited, content);
        });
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
                .map(found -> new ModpacksState.Summary(found, instances.icon(found), mods(found)))
                .toList();
    }

    private static int mods(Instance found) {
        try {
            return Library.list(found, ContentKind.MOD).size();
        } catch (UncheckedIOException e) {
            e.printStackTrace();
            return -1;
        }
    }

    private void planUpdates(List<InstallPlan.Item> chosen) {
        if (instance == null || pending > 0 || chosen.isEmpty()) {
            return;
        }
        var target = instance;
        var content = kind;
        var present = installed;
        run(() -> planner.complete(target, content, chosen, present), found -> plan = found);
    }

    static String label(List<String> titles) {
        return titles.size() < 3 ? String.join(", ", titles) : titles.getFirst() + " +" + (titles.size() - 1);
    }

    private void change(List<Change> list, String label) {
        var edited = instance;
        var content = kind;
        edit(() -> editing(edited, content, () -> changes.apply(edited, content, list, label)));
    }

    // A mod that changed outside means the list on screen is stale: it is read again and the reason shown.
    private Content editing(Instance target, ContentKind content, Runnable edit) {
        try {
            edit.run();
        } catch (ModrinthException e) {
            if (!e.code().equals("changed_outside")) {
                throw e;
            }
            var found = content(target, content);
            return new Content(found.installed(), found.undoable(), "error." + e.code());
        }
        return content(target, content);
    }

    /** Reads again what Prism may have changed, without holding the screen. */
    public void sync() {
        if (pending > 0 || draft != null || plan != null) {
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
                    ui.accept(() -> {
                        if (token == generation && pending == 0 && summaries == known && !found.equals(known)) {
                            summaries = found;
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
        results = List.of();
        page = null;
        plan = null;
        warnings = List.of();
        warned = null;
        undoable = null;
    }

    private void load() {
        var target = instance;
        var content = kind;
        run(() -> content(target, content), this::loaded);
    }

    private Content content(Instance target, ContentKind content) {
        recover(target);
        return new Content(Library.list(target, content), changes.undoable(target).orElse(null), null);
    }

    private void loaded(Content content) {
        if (content.messageKey() != null) {
            messageKey = content.messageKey();
        }
        installed = content.installed();
        undoable = content.undoable();
        var files = installed.stream().map(Installed::file).collect(Collectors.toSet());
        updates.keySet().retainAll(files);
        identify();
    }

    // Names files that have no record, without holding the screen for the network.
    private void identify() {
        var listed = installed;
        var token = generation;
        if (listed.stream().allMatch(item -> item.directory() || item.record().isPresent())) {
            return;
        }
        background.execute(() -> {
            try {
                var found = planner.identify(listed).records();
                ui.accept(() -> {
                    if (token == generation && installed == listed) {
                        installed = named(listed, found);
                        onChange.run();
                    }
                });
            } catch (RuntimeException e) {
                // Offline or unreadable: these files keep their own names.
            }
        });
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
        run(work, this::loaded, content -> {
            if (content.messageKey() != null) {
                messageKey = content.messageKey();
            }
        });
    }

    private <T> void run(Supplier<T> work, Consumer<T> done, Consumer<T> left) {
        var token = generation;
        pending++;
        messageKey = null;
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
