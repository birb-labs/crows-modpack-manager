package com.birblabs.crows.app.view;

import com.birblabs.crows.app.Drafts;
import com.birblabs.crows.app.Notice;
import com.birblabs.crows.app.UiPrefs;
import com.birblabs.crows.core.Messages;
import com.birblabs.crows.core.Settings;
import com.birblabs.crows.core.Version;
import java.util.List;
import java.util.Optional;

public record ViewState(Messages messages, Settings settings, Version running, Tab tab, Optional<Notice> notice,
        boolean busy, Version notesVersion, List<String> notes, boolean reimport, String lastChecked,
        AccountState account, Drafts drafts, UiPrefs prefs, boolean dark) {
    String upper(String key, Object... args) {
        return messages.get(key, args).toUpperCase(settings.language().locale());
    }
}
