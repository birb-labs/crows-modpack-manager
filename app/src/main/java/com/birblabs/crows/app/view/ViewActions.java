package com.birblabs.crows.app.view;

import com.birblabs.crows.app.UiPrefs;
import com.birblabs.crows.core.Settings;

public interface ViewActions {
    void select(Tab tab);

    void apply(Settings settings);

    void checkNow();

    void download();

    void prefs(UiPrefs changed);
}
