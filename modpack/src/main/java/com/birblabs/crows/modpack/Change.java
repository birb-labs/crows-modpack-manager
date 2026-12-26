package com.birblabs.crows.modpack;

import java.nio.file.Path;
import java.util.Optional;

public sealed interface Change {
    /** A local file stands in for one only the site can give. */
    record Put(InstallPlan.Item item, Optional<Path> local) implements Change {
        public Put(InstallPlan.Item item) {
            this(item, Optional.empty());
        }
    }

    record Remove(Installed target) implements Change {}

    record Toggle(Installed target, boolean enabled) implements Change {}
}
