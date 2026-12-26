package com.birblabs.crows.modpack;

public sealed interface Change {
    record Put(InstallPlan.Item item) implements Change {}

    record Remove(Installed target) implements Change {}

    record Toggle(Installed target, boolean enabled) implements Change {}
}
