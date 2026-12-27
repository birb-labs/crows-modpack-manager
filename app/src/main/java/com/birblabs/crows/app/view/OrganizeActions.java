package com.birblabs.crows.app.view;

import com.birblabs.crows.modpack.ContentKind;
import com.birblabs.crows.modpack.Installed;
import com.birblabs.crows.modpack.Instance;
import com.birblabs.crows.modpack.ModCollection;
import com.birblabs.crows.modpack.ProjectRef;
import com.birblabs.crows.modpack.Shelf;
import com.birblabs.crows.modpack.Tag;
import com.birblabs.crows.modpack.TagGroup;
import java.util.List;

/** What organises mods: folders, tags and collections. An empty folder is the top. */
public interface OrganizeActions {
    void createFolder(String parent, String name);

    /** A new folder at the top holding the items. */
    void moveToNewFolder(List<Installed> items, String name);

    void renameFolder(String id, String name);

    /** The name, look and rule of a folder, changed in one go; false where it could not be. */
    boolean styleFolder(String id, String name, String icon, String color, Shelf.Rule rule);

    void deleteFolder(String id);

    void moveFolder(String id, String parent);

    void moveToFolder(List<Installed> items, String folder);

    void openGroup(String group, boolean open);

    void enableAll(List<Installed> items, boolean enabled);

    /** A tag without an id is new. */
    void saveTag(Tag tag);

    /** Only what is given changes; a null keeps what the tag has. */
    void editTag(String id, String name, String group);

    /** A group without an id is new. */
    void saveGroup(TagGroup group);

    /** Its tags go to the general group, which cannot be deleted. */
    void deleteGroup(String id);

    void moveGroup(String id, int index);

    void deleteTag(String id);

    void tag(List<Installed> items, String tag, boolean on);

    /** An empty collection id makes a new one with the given name. */
    void collect(String collection, String newName, List<Installed> items);

    void collectProject(String collection, String newName, ProjectRef project, String name);

    void createCollection(String name);

    void renameCollection(String id, String name);

    void describeCollection(String id, String description);

    void removeFromCollection(String id, ModCollection.Entry entry);

    void deleteCollection(String id);

    /** Asks the sites for the pictures and titles of what the collection keeps. */
    void describeEntries(String id);

    /** Opens the instance on that kind with what would be installed waiting for confirmation. */
    void installCollection(String id, ContentKind kind, Instance instance);
}
