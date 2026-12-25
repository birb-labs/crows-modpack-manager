package com.birblabs.crows.modpack;

import java.util.regex.Pattern;

// A name from the network must stay one plain file, on Linux and on Windows.
public final class SafeName {
    private static final Pattern FORBIDDEN = Pattern.compile("[/\\\\:*?\"<>|\\p{Cntrl}]");
    private static final Pattern DEVICE =
            Pattern.compile("(?i)(con|prn|aux|nul|com\\d|lpt\\d)(\\..*)?");

    private SafeName() {
    }

    public static String check(String name) {
        if (name == null || name.isBlank() || name.length() > 200 || name.startsWith(".") || name.endsWith(".")
                || name.endsWith(" ") || FORBIDDEN.matcher(name).find() || DEVICE.matcher(name).matches()) {
            throw new ModrinthException("unsafe_name");
        }
        return name;
    }
}
