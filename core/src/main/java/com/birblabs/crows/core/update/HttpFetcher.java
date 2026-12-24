package com.birblabs.crows.core.update;

import java.io.FileNotFoundException;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public final class HttpFetcher implements Fetcher {
    private final HttpClient client;
    private final Duration stall;
    private final ScheduledExecutorService watchdog = Executors.newSingleThreadScheduledExecutor(task -> {
        var thread = new Thread(task, "download-watchdog");
        thread.setDaemon(true);
        return thread;
    });

    public HttpFetcher(Duration connect, Duration stall) {
        this.client = HttpClient.newBuilder()
                .connectTimeout(connect)
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
        this.stall = stall;
    }

    @Override
    public InputStream open(URI uri) throws IOException {
        var response = send(uri);
        if (response.statusCode() != 200) {
            response.body().close();
            if (response.statusCode() == 404) {
                throw new FileNotFoundException(uri.toString());
            }
            throw new IOException("HTTP " + response.statusCode() + " for " + uri);
        }
        return new StallGuard(response.body());
    }

    // HttpRequest.timeout also covers the body since JDK 26, so only the headers are timed here.
    private HttpResponse<InputStream> send(URI uri) throws IOException {
        var request = HttpRequest.newBuilder(uri)
                .header("User-Agent", "crows-modpack-manager")
                .build();
        var pending = client.sendAsync(request, HttpResponse.BodyHandlers.ofInputStream());
        try {
            return pending.get(stall.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            pending.cancel(true);
            Thread.currentThread().interrupt();
            throw new InterruptedIOException(uri.toString());
        } catch (TimeoutException e) {
            pending.cancel(true);
            throw new HttpTimeoutException("No answer from " + uri);
        } catch (ExecutionException e) {
            if (e.getCause() instanceof IOException cause) {
                throw cause;
            }
            throw new IOException(e.getCause());
        }
    }

    private final class StallGuard extends FilterInputStream {
        private volatile boolean stalled;

        private StallGuard(InputStream body) {
            super(body);
        }

        @Override
        public int read() throws IOException {
            var single = new byte[1];
            return read(single, 0, 1) < 0 ? -1 : single[0] & 0xff;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            var alarm = watchdog.schedule(this::abort, stall.toMillis(), TimeUnit.MILLISECONDS);
            try {
                var count = super.read(buffer, offset, length);
                if (stalled) {
                    throw new IOException("Download stalled");
                }
                return count;
            } finally {
                alarm.cancel(false);
            }
        }

        private void abort() {
            stalled = true;
            try {
                in.close();
            } catch (IOException ignored) {
                stalled = true;
            }
        }
    }
}
