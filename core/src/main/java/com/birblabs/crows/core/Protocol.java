package com.birblabs.crows.core;

public final class Protocol {
    public static final String READY = "CROWS_READY";
    public static final int STARTER = 1;
    public static final int EXIT_BLOCK = 1;
    public static final String PARENT_PID = "crows.parentPid";
    public static final String VERSION = "crows.version";
    public static final String CHANNEL_BASE_VARIABLE = "CROWS_CHANNEL_BASE";
    public static final String CHANNEL_BASE =
            "https://github.com/birb-labs/crows-modpack-manager/releases/download/channels/";

    private Protocol() {
    }
}
