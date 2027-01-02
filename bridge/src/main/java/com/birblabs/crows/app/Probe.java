package com.birblabs.crows.app;

/** What running the native program with {@code --probe} said. */
public enum Probe {
    OK, NO_WEBKIT, NO_WEBVIEW2, OTHER;

    static Probe classify(int code, String output, boolean windows) {
        if (code == 0) {
            return OK;
        }
        // The loader names only the first missing library, which may be one that WebKitGTK brings in.
        if (output.contains("libwebkit2gtk") || output.contains("libjavascriptcoregtk")
                || output.contains("error while loading shared libraries")
                        && output.contains("cannot open shared object file")) {
            return NO_WEBKIT;
        }
        return windows && code == 3 ? NO_WEBVIEW2 : OTHER;
    }
}
