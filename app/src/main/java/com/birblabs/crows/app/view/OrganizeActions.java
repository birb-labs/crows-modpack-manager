package com.birblabs.crows.app.view;

import com.birblabs.crows.modpack.Installed;
import com.birblabs.crows.modpack.Tag;
import java.util.List;

/** What organises the installed list. An empty folder is the top. */
public interface OrganizeActions {
    void createFolder(String parent, String name);

    /** A new folder at the top holding the items. */
    void moveToNewFolder(List<Installed> items, String name);

    void renameFolder(String id, String name);

    void deleteFolder(String id);

    void moveFolder(String id, String parent);

    void moveToFolder(List<Installed> items, String folder);

    void openGroup(String group, boolean open);

    void enableAll(List<Installed> items, boolean enabled);

    /** A tag without an id is new. */
    void saveTag(Tag tag);

    void deleteTag(String id);

    void tag(List<Installed> items, String tag, boolean on);
}
