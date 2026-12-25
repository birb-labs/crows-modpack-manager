package com.birblabs.crows.account;

import com.birblabs.crows.core.Os;
import java.net.URI;
import java.util.List;

public final class Browser {
    private Browser() {}

    public static List<String> command(Os os, URI url) {
        return os == Os.WINDOWS
                ? List.of("rundll32", "url.dll,FileProtocolHandler", url.toString())
                : List.of("xdg-open", url.toString());
    }
}
