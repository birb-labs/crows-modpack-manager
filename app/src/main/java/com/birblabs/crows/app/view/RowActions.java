package com.birblabs.crows.app.view;

import com.birblabs.crows.modpack.Installed;
import com.birblabs.crows.modpack.ModRecord;
import java.util.ArrayList;
import java.util.List;

final class RowActions {
    private RowActions() {
    }

    static List<RowAction> of(Installed installed, boolean updateAvailable) {
        if (installed.directory()) {
            return List.of();
        }
        var actions = new ArrayList<RowAction>();
        installed.record().filter(record -> record.source() == ModRecord.Source.MODRINTH).ifPresent(record -> {
            if (updateAvailable && !record.locked()) {
                actions.add(RowAction.UPDATE);
            }
            actions.add(RowAction.VERSION);
            actions.add(record.locked() ? RowAction.UNLOCK : RowAction.LOCK);
        });
        actions.add(RowAction.REMOVE);
        actions.add(RowAction.TOGGLE);
        return actions;
    }
}
