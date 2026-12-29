package com.birblabs.crows.app;

/** What running the native program with {@code --probe} said. */
public enum Probe {
    OK, NO_WEBKIT, NO_WEBVIEW2, OTHER;

    static Probe classify(int code, String output, boolean windows) {
        if (code == 0) {
            return OK;
        }
        if (output.contains("libwebkit2gtk") || output.contains("libjavascriptcoregtk")) {
            return NO_WEBKIT;
        }
        return windows && code == 3 ? NO_WEBVIEW2 : OTHER;
    }
}
