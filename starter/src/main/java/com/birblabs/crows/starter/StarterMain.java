package com.birblabs.crows.starter;

import com.birblabs.crows.core.DataDirs;
import com.birblabs.crows.core.Messages;
import com.birblabs.crows.core.Os;
import com.birblabs.crows.core.Protocol;
import com.birblabs.crows.core.Settings;
import com.birblabs.crows.core.update.ChannelClient;
import com.birblabs.crows.core.update.HttpFetcher;
import com.birblabs.crows.core.update.Installer;
import com.birblabs.crows.core.update.Keys;
import java.net.URI;
import java.time.Duration;
import java.util.Locale;

public final class StarterMain {
    private StarterMain() {
    }

    public static void main(String[] args) {
        var code = Protocol.EXIT_BLOCK;
        try {
            code = run();
        } catch (Throwable error) {
            error.printStackTrace();
            new StarterLog(DataDirs.current()).error(error);
        } finally {
            System.exit(code);
        }
    }

    private static int run() {
        var dirs = DataDirs.current();
        var os = Os.current();
        var settings = Settings.load(dirs.settings(), Locale.getDefault());
        var messages = Messages.load(settings.language());
        var fetcher = new HttpFetcher(Duration.ofSeconds(5), Duration.ofSeconds(30));
        var key = Keys.embedded();
        var base = URI.create(System.getenv().getOrDefault(Protocol.CHANNEL_BASE_VARIABLE, Protocol.CHANNEL_BASE));
        return new StarterFlow(dirs, new ChannelClient(fetcher, base, key), new Installer(dirs, fetcher, os, key),
                new AppRunner(dirs, os), new SwingStarterUi(messages), messages, settings).run();
    }
}
