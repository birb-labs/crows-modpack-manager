package com.birblabs.crows.app;

public final class ParentWatch {
    private ParentWatch() {
    }

    public static void watch(long pid, Runnable onGone) {
        ProcessHandle.of(pid).ifPresentOrElse(parent -> parent.onExit().thenRun(onGone), onGone);
    }
}
