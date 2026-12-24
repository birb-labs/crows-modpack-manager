package com.birblabs.crows.app.view;

import com.birblabs.crows.app.Notice;
import com.birblabs.crows.core.Messages;
import com.birblabs.crows.core.Settings;
import com.birblabs.crows.core.Version;
import java.util.List;
import java.util.Optional;

public record ViewState(Messages messages, Settings settings, Version running, Tab tab, Optional<Notice> notice,
        boolean busy, Version notesVersion, List<String> notes, boolean reimport, String lastChecked) {
}
