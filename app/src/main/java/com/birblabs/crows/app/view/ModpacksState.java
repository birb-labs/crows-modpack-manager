package com.birblabs.crows.app.view;

import com.birblabs.crows.modpack.ContentKind;
import com.birblabs.crows.modpack.InstallPlan;
import com.birblabs.crows.modpack.Installed;
import com.birblabs.crows.modpack.Instance;
import com.birblabs.crows.modpack.Loader;
import com.birblabs.crows.modpack.MetaClient;
import com.birblabs.crows.modpack.Project;
import com.birblabs.crows.modpack.ProjectVersion;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public record ModpacksState(List<Summary> instances, Open open, Draft draft, boolean busy, String messageKey) {
    /** The instance being created. */
    public record Draft(List<String> minecraftVersions, String minecraft, Optional<Loader> loader,
            List<MetaClient.LoaderVersion> loaderVersions, String loaderVersion) {}

    public record Summary(Instance instance, Optional<Path> icon, int mods) {}

    /** The instance being edited; updates are keyed by the file they replace. */
    public record Open(Instance instance, ContentKind kind, boolean searching, String filter,
            List<Installed> installed, Map<Path, InstallPlan.Item> updates, List<Project> results, Page page,
            InstallPlan pending, List<String> warnings, String undoable) {}

    public record Page(Project project, List<ProjectVersion> versions) {}
}
