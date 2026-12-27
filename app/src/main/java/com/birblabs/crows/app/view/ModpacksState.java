package com.birblabs.crows.app.view;

import com.birblabs.crows.modpack.Catalog;
import com.birblabs.crows.modpack.Checkup;
import com.birblabs.crows.modpack.ContentKind;
import com.birblabs.crows.modpack.Discovery;
import com.birblabs.crows.modpack.History;
import com.birblabs.crows.modpack.HistoryDiff;
import com.birblabs.crows.modpack.Insight;
import com.birblabs.crows.modpack.InstallPlan;
import com.birblabs.crows.modpack.InstanceGroups;
import com.birblabs.crows.modpack.Installed;
import com.birblabs.crows.modpack.Instance;
import com.birblabs.crows.modpack.Loader;
import com.birblabs.crows.modpack.MetaClient;
import com.birblabs.crows.modpack.ModRecord;
import com.birblabs.crows.modpack.Project;
import com.birblabs.crows.modpack.ProjectRef;
import com.birblabs.crows.modpack.ProjectVersion;
import com.birblabs.crows.modpack.Restore;
import com.birblabs.crows.modpack.SearchFilters;
import com.birblabs.crows.modpack.SearchTag;
import com.birblabs.crows.modpack.Shelf;
import com.birblabs.crows.modpack.UserLibrary;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** The message site is set when the message is about one of the two sites. */
public record ModpacksState(List<Summary> instances, Open open, Draft draft, boolean busy, String messageKey,
        ModRecord.Source messageSite, UserLibrary library, String messageArg,
        Map<ProjectRef, Catalog.About> about, List<InstanceGroups.View> groups) {
    public ModpacksState(List<Summary> instances, Open open, Draft draft, boolean busy, String messageKey,
            ModRecord.Source messageSite, UserLibrary library, String messageArg,
            Map<ProjectRef, Catalog.About> about) {
        this(instances, open, draft, busy, messageKey, messageSite, library, messageArg, about, List.of());
    }

    /** The instance being created. */
    public record Draft(List<String> minecraftVersions, String minecraft, Optional<Loader> loader,
            List<MetaClient.LoaderVersion> loaderVersions, String loaderVersion, List<Start> starts, Start start,
            Map<String, Path> prismIcons) {
        public Draft(List<String> minecraftVersions, String minecraft, Optional<Loader> loader,
                List<MetaClient.LoaderVersion> loaderVersions, String loaderVersion, List<Start> starts,
                Start start) {
            this(minecraftVersions, minecraft, loader, loaderVersions, loaderVersion, starts, start, Map.of());
        }
    }

    /** Enabled counts the mods that would come along to another version. */
    public record Summary(Instance instance, Optional<Path> icon, int mods, int enabled) {
        public Summary(Instance instance, Optional<Path> icon, int mods) {
            this(instance, icon, mods, mods);
        }
    }

    /**
     * The instance being edited; updates and twins are keyed by the installed file. Missing names the sites
     * that did not answer the search, and blocked the files the user has to get from the site.
     */
    public record Open(Instance instance, ContentKind kind, boolean searching, String filter,
            List<Installed> installed, Map<Path, InstallPlan.Item> updates, List<Discovery.Listing> results,
            boolean further, Map<String, String> missing, Page page, InstallPlan pending, List<String> warnings,
            String undoable, Map<Path, ProjectRef> twins, List<Waiting> blocked, Map<Path, Insight.Facts> facts,
            Map<ProjectRef, Catalog.About> about, Map<ProjectRef, ProjectVersion> latest, Panel panel,
            Chooser chooser, Shelf shelf, Past past, Editor editor, Searching search, Check check,
            Map<ProjectRef, String> picked) {
        public Open(Instance instance, ContentKind kind, boolean searching, String filter, List<Installed> installed,
                Map<Path, InstallPlan.Item> updates, List<Discovery.Listing> results, boolean further,
                Map<String, String> missing, Page page, InstallPlan pending, List<String> warnings, String undoable,
                Map<Path, ProjectRef> twins, List<Waiting> blocked, Map<Path, Insight.Facts> facts,
                Map<ProjectRef, Catalog.About> about, Map<ProjectRef, ProjectVersion> latest, Panel panel,
                Chooser chooser, Shelf shelf, Past past, Editor editor, Searching search, Check check) {
            this(instance, kind, searching, filter, installed, updates, results, further, missing, page, pending,
                    warnings, undoable, twins, blocked, facts, about, latest, panel, chooser, shelf, past, editor,
                    search, check, Map.of());
        }
    }

    /**
     * What a search of the open instance asks for, and what there is to choose from; base is what the instance
     * asks for by itself.
     */
    public record Searching(SearchFilters filters, SearchFilters base, List<SearchTag> tags, List<String> versions,
            int page, int pages, int size) {
        public Searching(SearchFilters filters, List<SearchTag> tags, List<String> versions) {
            this(filters, tags, versions, 0, 1);
        }

        public Searching(SearchFilters filters, List<SearchTag> tags, List<String> versions, int page, int pages) {
            this(filters, filters, tags, versions, page, pages, 20);
        }
    }

    /**
     * The history of the open instance, newest first. Changes is what the selected point changed, or what is
     * different now, and null for the oldest; plan is the way back awaiting confirmation.
     */
    public record Past(List<History.Point> points, String selected, boolean withNow, HistoryDiff.Changelog changes,
            Restore.Plan plan) {}

    /** The settings files of the open instance; selected and text are null until one is read. */
    public record Editor(List<String> files, String selected, String text) {}

    /** What the check of the open instance found; findings are null until it answers, crash when none is known. */
    public record Check(List<Checkup.Finding> findings, Crash crash) {
        public Check(List<Checkup.Finding> findings) {
            this(findings, null);
        }
    }

    /** The last failure, as far as what it left behind says. */
    public record Crash(Path file, Instant when, boolean modsChanged, boolean ranAgain, List<Checkup.Finding> causes,
            String excerpt) {}

    /** Other is the same mod on the other site. */
    public record Page(Project project, Optional<ProjectRef> other) {}

    /**
     * The side panel: the installed file it is about, if any, and whether it was asked for from the list, which
     * starts it on the details. The request tells a new opening from a redraw.
     */
    public record Panel(Path file, boolean details, int request) {}

    /**
     * Every version of one project; changelogs holds those fetched one version at a time, empty for one that
     * could not be read.
     */
    public record Chooser(ProjectRef project, Optional<ProjectRef> other, String title,
            List<ProjectVersion> versions, Map<String, Optional<String>> changelogs) {}

    public record Waiting(InstallPlan.Item item, Optional<Path> found) {}
}
