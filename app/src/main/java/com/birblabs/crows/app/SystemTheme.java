package com.birblabs.crows.app;

import com.birblabs.crows.core.Os;
import com.birblabs.crows.core.Theme;
import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

public final class SystemTheme {
    private static final List<String> LINUX_QUERY = List.of("gdbus", "call", "--session",
            "--dest", "org.freedesktop.portal.Desktop",
            "--object-path", "/org/freedesktop/portal/desktop",
            "--method", "org.freedesktop.portal.Settings.Read",
            "org.freedesktop.appearance", "color-scheme");
    private static final List<String> WINDOWS_QUERY = List.of("reg", "query",
            "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize", "/v", "AppsUseLightTheme");

    private SystemTheme() {
    }

    public static Theme detect(Os os, Function<List<String>, Optional<String>> runner) {
        var light = os == Os.WINDOWS ? "0x1" : "uint32 2";
        var answer = runner.apply(os == Os.WINDOWS ? WINDOWS_QUERY : LINUX_QUERY);
        return answer.filter(output -> output.contains(light)).isPresent() ? Theme.LIGHT : Theme.DARK;
    }

    public static Optional<String> run(List<String> command) {
        try {
            var process = new ProcessBuilder(command).redirectErrorStream(true).start();
            if (!process.waitFor(2, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                return Optional.empty();
            }
            var output = new String(process.getInputStream().readAllBytes());
            return process.exitValue() == 0 ? Optional.of(output) : Optional.empty();
        } catch (IOException e) {
            return Optional.empty();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        }
    }
}
