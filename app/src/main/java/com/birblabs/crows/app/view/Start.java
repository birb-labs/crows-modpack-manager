package com.birblabs.crows.app.view;

import com.birblabs.crows.modpack.Instance;

/** What a new instance is filled with. */
public sealed interface Start {
    record None() implements Start {}

    record Recommended(int mods) implements Start {}

    record Copy(Instance source) implements Start {}
}
