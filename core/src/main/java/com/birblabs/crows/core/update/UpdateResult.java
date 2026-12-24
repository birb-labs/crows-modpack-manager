package com.birblabs.crows.core.update;

public sealed interface UpdateResult {
    record Skipped() implements UpdateResult {
    }

    record UpToDate() implements UpdateResult {
    }

    record Available(Manifest manifest) implements UpdateResult {
    }

    record Downloaded(Manifest manifest, boolean notifyUser) implements UpdateResult {
    }

    record Reimport(Manifest manifest) implements UpdateResult {
    }

    record Offline() implements UpdateResult {
    }

    record Failed(String reason) implements UpdateResult {
    }
}
