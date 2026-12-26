package com.birblabs.crows.modpack;

import java.nio.file.Path;
import java.util.Optional;

public sealed interface Change {
    /** A local file stands in for one only the site can give; the state and the record may be imposed. */
    record Put(InstallPlan.Item item, Optional<Path> local, Optional<Boolean> enabled, Optional<ModRecord> record)
            implements Change {
        public Put(InstallPlan.Item item, Optional<Path> local) {
            this(item, local, Optional.empty(), Optional.empty());
        }

        public Put(InstallPlan.Item item) {
            this(item, Optional.empty());
        }
    }

    /** A file of the instance that is not content of its own, such as a setting. */
    record Write(Path file, byte[] content) implements Change {}

    record Remove(Installed target) implements Change {}

    record Toggle(Installed target, boolean enabled) implements Change {}
}
