package com.example.duohome;

import android.util.Log;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * One place for the app's plain HTTP: connect/read timeouts, an overall deadline (a server that trickles bytes
 * cannot hold a thread for ever), a size limit that fails instead of silently cutting JSON in half, UTF-8, the
 * app's User-Agent, and http↔https redirects (which HttpURLConnection does not follow on its own).
 * Also the shared background executor for short network/disk jobs that used to start raw threads.
 * Never call {@link #get} on the main thread.
 */
final class Net {
    static final String TAG = "SaraNet";
    static final int CONNECT_MS = 8000;
    static final int READ_MS = 12000;
    /** Whole request, from connect to the last byte. */
    static final long DEADLINE_MS = 25000L;
    static final int MAX_REDIRECTS = 4;

    private static final AtomicInteger COUNT = new AtomicInteger();

    /**
     * Small shared pool (2 threads, idle ones die after 30 s) for background jobs: broadcast-receiver work
     * (with goAsync), geocoding, cache writes. Low priority so it never competes with the UI thread.
     */
    static final ExecutorService IO = newPool();

    private Net() {
    }

    private static ExecutorService newPool() {
        ThreadPoolExecutor pool = new ThreadPoolExecutor(2, 2, 30L, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), r -> {
            Thread t = new Thread(() -> {
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
                r.run();
            }, "sara-io-" + COUNT.incrementAndGet());
            t.setDaemon(true);
            return t;
        });
        pool.allowCoreThreadTimeOut(true);
        return pool;
    }

    /** Runs {@code job} on {@link #IO}; an exception it throws is logged, never lost silently. */
    static void background(final String tag, final Runnable job) {
        IO.execute(() -> {
            try {
                job.run();
            } catch (Throwable error) {
                Log.w(tag, "background job failed", error);
            }
        });
    }

    /** Logs a failure that is expected now and then (offline, server down) in one line, without a stack trace. */
    static void warn(String tag, String what, Throwable error) {
        Log.w(tag, what + ": " + (error == null ? "?" : error.getClass().getSimpleName() + " " + error.getMessage()));
    }

    static String getText(String address, int maxBytes) throws IOException {
        return new String(get(address, maxBytes, null), StandardCharsets.UTF_8);
    }

    static String getText(String address, int maxBytes, String accept) throws IOException {
        return new String(get(address, maxBytes, accept), StandardCharsets.UTF_8);
    }

    /**
     * The body of a 200 answer, at most {@code maxBytes} (more is an IOException, not a cut-off body).
     *
     * @param accept the Accept header, or null for none
     */
    static byte[] get(String address, int maxBytes, String accept) throws IOException {
        long deadline = System.currentTimeMillis() + DEADLINE_MS;
        String current = address;
        for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
            URL url = new URL(current);
            String scheme = url.getProtocol();
            if (!"https".equals(scheme) && !"http".equals(scheme)) {
                throw new IOException("unsupported scheme " + scheme);
            }
            HttpURLConnection c = (HttpURLConnection) url.openConnection();
            try {
                c.setConnectTimeout(CONNECT_MS);
                c.setReadTimeout(READ_MS);
                c.setInstanceFollowRedirects(false);
                c.setRequestProperty("User-Agent", "SaraHome/" + HomeActivity.VERSION_NAME + " (Android)");
                if (accept != null) {
                    c.setRequestProperty("Accept", accept);
                }
                int code = c.getResponseCode();
                if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                    String location = c.getHeaderField("Location");
                    if (location == null || location.isEmpty()) {
                        throw new IOException("HTTP " + code + " without Location");
                    }
                    current = new URL(url, location).toString();
                    continue;
                }
                if (code != 200) {
                    throw new IOException("HTTP " + code + " " + url.getHost());
                }
                long declared = c.getContentLengthLong();
                if (declared > maxBytes) {
                    throw new IOException("too large: " + declared + " bytes from " + url.getHost());
                }
                ByteArrayOutputStream buffer = new ByteArrayOutputStream(declared > 0 ? (int) declared : 16384);
                try (InputStream in = c.getInputStream()) {
                    byte[] chunk = new byte[16384];
                    int read;
                    while ((read = in.read(chunk)) != -1) {
                        if (buffer.size() + read > maxBytes) {
                            throw new IOException("too large: over " + maxBytes + " bytes from " + url.getHost());
                        }
                        if (System.currentTimeMillis() > deadline) {
                            throw new IOException("deadline passed for " + url.getHost());
                        }
                        buffer.write(chunk, 0, read);
                    }
                }
                return buffer.toByteArray();
            } finally {
                c.disconnect();
            }
        }
        throw new IOException("too many redirects for " + address);
    }
}
