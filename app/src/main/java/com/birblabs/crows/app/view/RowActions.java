package com.birblabs.crows.app.view;

import com.birblabs.crows.modpack.Installed;
import com.birblabs.crows.modpack.ModRecord;
import java.util.ArrayList;
import java.util.List;

final class RowActions {
    private RowActions() {
    }

    static List<RowAction> of(Installed installed, boolean updateAvailable) {
        // Neither Prism nor the game can disable a folder: its name does not matter to them.
        if (installed.directory()) {
            return List.of(RowAction.REMOVE);
        }
        var actions = new ArrayList<RowAction>();
        installed.record().filter(record -> record.source() != ModRecord.Source.NONE).ifPresent(record -> {
            actions.add(RowAction.PAGE);
            actions.add(RowAction.CHANGE_VERSION);
            if (updateAvailable && !record.locked()) {
                actions.add(RowAction.UPDATE);
            }
            actions.add(record.locked() ? RowAction.UNLOCK : RowAction.LOCK);
        });
        actions.add(RowAction.REMOVE);
        actions.add(RowAction.TOGGLE);
        return actions;
    }
}
