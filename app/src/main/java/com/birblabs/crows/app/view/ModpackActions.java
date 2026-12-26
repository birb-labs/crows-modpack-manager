package com.birblabs.crows.app.view;

import com.birblabs.crows.modpack.ContentKind;
import com.birblabs.crows.modpack.Installed;
import com.birblabs.crows.modpack.Instance;
import com.birblabs.crows.modpack.Loader;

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

    void view(String projectId);

    void closePage();

    void install(String projectId, String versionId);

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
