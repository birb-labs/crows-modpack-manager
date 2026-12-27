package com.birblabs.crows.app.view;

import com.birblabs.crows.modpack.ContentKind;
import com.birblabs.crows.modpack.Installed;
import com.birblabs.crows.modpack.Instance;
import com.birblabs.crows.modpack.InstanceGroups;
import com.birblabs.crows.modpack.Loader;
import com.birblabs.crows.modpack.ProjectRef;
import com.birblabs.crows.modpack.SearchFilters;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

public interface ModpackActions extends OrganizeActions {
    void refresh();

    void newInstance();

    void choose(String minecraft, Loader loader, String loaderVersion);

    void startWith(Start start);

    void create(String name, String icon, String group, String subId);

    /** For the open instance, when its version has a list. */
    void addRecommended();

    void open(Instance instance);

    void close();

    void kind(ContentKind kind);

    void searching(boolean searching);

    void filter(String text);

    void search(String text);

    void resultsPage(int number);

    /** How many results a page holds. */
    void pageSize(int size);

    /** Searches again with these; null goes back to what suits the instance. */
    void filters(SearchFilters filters);

    void view(ProjectRef project, Optional<ProjectRef> other);

    void details(Path file);

    void versions(ProjectRef project, Optional<ProjectRef> other);

    /** Shows the same mod as the other site has it. */
    void viewOther();

    void selectVersion(String versionId);

    void closePage();

    /** Moves an instance in Prism's groups, and into a subgroup when an id is given; an empty group is none. */
    void moveInstance(Instance instance, String group, String subId);

    /** Creates a group for an empty name, or changes one. */
    void saveInstanceGroup(String name, String newName, String color, String icon);

    /** A subgroup with an empty id is a new one. */
    void saveSubgroup(InstanceGroups.Sub subgroup);

    void deleteInstanceGroup(String name);

    void deleteSubgroup(String id);

    /** Marks a search result to be installed together with others. */
    void pick(ProjectRef project, String title, boolean on);

    void clearPicked();

    void installPicked();

    void install(ProjectRef project, String versionId);

    void scanDownloads();

    void supply(Path file);

    void confirm();

    void cancel();

    void checkUpdates();

    void update(Installed target);

    /** Those among them with an update. */
    void update(List<Installed> targets);

    void updateAll();

    void remove(Installed target);

    void remove(List<Installed> targets);

    void enable(Installed target, boolean enabled);

    void lock(Installed target, boolean locked);

    void undo();

    void settings();

    void closeSettings();

    void openSetting(String path);

    /** Base is the text the change was made on, so a file changed meanwhile is not overwritten. */
    void saveSetting(String path, String base, String text);

    boolean note(Instance owner, Installed target, Optional<ProjectRef> twin, String text);

    void history();

    void closeHistory();

    /** Looks for what would keep the open instance from starting or running well. */
    void check();

    void closeCheck();

    /** Searches for a mod the instance is missing. */
    void searchFor(String modId);

    void selectPoint(String id);

    void compareWithNow(boolean now);

    /** Keeps the instance as it is under a name. */
    void saveVersion(String name);

    /** Plans the way back to the point; confirm carries it out. */
    void restore(String id);
}
