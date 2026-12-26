package com.birblabs.crows.modpack;

import java.net.URI;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/** Run in its own JVM: disables every mod and dies after the given number of steps, as a kill would. */
final class CrashingChange {
    public static void main(String[] args) {
        var dir = Path.of(args[0]);
        var instance = new Instance(dir.resolve("instance"), "A", "default", "1.20.1", Optional.of(Loader.FORGE), "47");
        var changes = new Changes(dir.resolve("undo"),
                new ModrinthClient(URI.create("http://127.0.0.1:1"), "tests"), target -> false);
        var left = new int[] {Integer.parseInt(args[1])};
        changes.step = () -> {
            if (--left[0] == 0) {
                Runtime.getRuntime().halt(9);
            }
        };
        List<Change> list = Library.list(instance, ContentKind.MOD).stream()
                .<Change>map(installed -> new Change.Toggle(installed, false))
                .toList();
        changes.apply(instance, ContentKind.MOD, list, "crash");
    }
}
