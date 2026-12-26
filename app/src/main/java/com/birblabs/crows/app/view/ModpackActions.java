package com.birblabs.crows.app.view;

import com.birblabs.crows.modpack.ContentKind;
import com.birblabs.crows.modpack.Installed;
import com.birblabs.crows.modpack.Instance;
import com.birblabs.crows.modpack.Loader;
import com.birblabs.crows.modpack.ProjectRef;
import java.nio.file.Path;
import java.util.Optional;

public interface ModpackActions {
    void refresh();

    void newInstance();

    void choose(String minecraft, Loader loader, String loaderVersion);

    void create(String name);

    void open(Instance instance);

    void close();

    void kind(ContentKind kind);

    void searching(boolean searching);

    void filter(String text);

    void search(String text);

    void more();

    void view(ProjectRef project, Optional<ProjectRef> other);

    /** Opens the side panel on an installed file. */
    void details(Path file);

    /** Offers every version of the project, to pick one to install. */
    void versions(ProjectRef project, Optional<ProjectRef> other);

    /** Shows the same mod as the other site has it. */
    void viewOther();

    void selectVersion(String versionId);

    void closePage();

    void install(ProjectRef project, String versionId);

    void scanDownloads();

    void supply(Path file);

    void confirm();

    void cancel();

    void checkUpdates();

    void update(Installed target);

    void updateAll();

    void remove(Installed target);

    void enable(Installed target, boolean enabled);

    void lock(Installed target, boolean locked);

    void undo();
}
