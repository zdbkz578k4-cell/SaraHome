package com.example.duohome;

import android.os.Process;
import android.util.Log;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * One place for Sara Home's HTTP reads: connect/read timeouts, a size cap (an answer larger than the cap is an
 * error, never a silently cut document), the response code checked, UTF-8 by default, and the connection always
 * closed. Also a small shared pool of background threads for work that has no Activity to run it (receivers).
 * Every call blocks: never call it on the main thread.
 */
final class Net {
    static final String TAG = "SaraHome";

    static final int CONNECT_MS = 9000;
    static final int READ_MS = 12000;

    private static final AtomicInteger COUNT = new AtomicInteger();

    /** Background threads at background priority, so a slow server never competes with drawing the screen. */
    private static final ThreadFactory FACTORY = work -> {
        Thread thread = new Thread(() -> {
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
            work.run();
        }, "SaraNet-" + COUNT.incrementAndGet());
        thread.setDaemon(true);
        return thread;
    };

    /** At most three at once; idle threads end after 30 seconds, so nothing is kept alive for nothing. */
    static final ExecutorService IO = newPool();

    private static ExecutorService newPool() {
        ThreadPoolExecutor pool = new ThreadPoolExecutor(3, 3, 30, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), FACTORY);
        pool.allowCoreThreadTimeOut(true);
        return pool;
    }

    private Net() {
    }

    /** Runs {@code work} on the shared pool; anything it throws is logged rather than lost or crashing the app. */
    static void run(String what, Runnable work) {
        IO.execute(() -> {
            try {
                work.run();
            } catch (Throwable error) {
                Log.w(TAG, what + " failed", error);
            }
        });
    }

    /** Logs a failure that is handled (a fallback is used) but should not be invisible. */
    static void warn(String what, Throwable error) {
        Log.w(TAG, what + ": " + error);
    }

    static String userAgent() {
        return "SaraHome/" + HomeActivity.VERSION_NAME + " (Android)";
    }

    /** The body as text (charset from Content-Type, else UTF-8). Throws on a non-200 answer or one over {@code maxBytes}. */
    static String text(String address, int maxBytes) throws IOException {
        return text(address, maxBytes, null);
    }

    static String text(String address, int maxBytes, String accept) throws IOException {
        Response response = fetch(address, CONNECT_MS, READ_MS, maxBytes, accept);
        return new String(response.body, response.charset);
    }

    /** The body's bytes. Throws on a non-200 answer or one over {@code maxBytes}. */
    static byte[] bytes(String address, int connectMs, int readMs, int maxBytes) throws IOException {
        return fetch(address, connectMs, readMs, maxBytes, null).body;
    }

    /** Like {@link #bytes} but gives null on any failure (and logs it): for pictures and crests. */
    static byte[] bytesOrNull(String address, int connectMs, int readMs, int maxBytes) {
        try {
            return bytes(address, connectMs, readMs, maxBytes);
        } catch (Exception error) {
            warn("download " + shortUrl(address), error);
            return null;
        }
    }

    static final class Response {
        final byte[] body;
        final Charset charset;

        Response(byte[] body, Charset charset) {
            this.body = body;
            this.charset = charset;
        }
    }

    static Response fetch(String address, int connectMs, int readMs, int maxBytes, String accept) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(address).openConnection();
        try {
            connection.setConnectTimeout(connectMs);
            connection.setReadTimeout(readMs);
            connection.setInstanceFollowRedirects(true);
            connection.setUseCaches(false);
            connection.setRequestProperty("User-Agent", userAgent());
            if (accept != null) {
                connection.setRequestProperty("Accept", accept);
            }
            int code = connection.getResponseCode();
            if (code != HttpURLConnection.HTTP_OK) {
                throw new IOException("HTTP " + code);
            }
            long declared = connection.getContentLengthLong();
            if (declared > maxBytes) {
                throw new IOException("too large: " + declared + " bytes");
            }
            ByteArrayOutputStream buffer = new ByteArrayOutputStream(declared > 0 ? (int) declared : 16384);
            try (InputStream in = connection.getInputStream()) {
                byte[] chunk = new byte[16384];
                int read;
                while ((read = in.read(chunk)) != -1) {
                    if (buffer.size() + read > maxBytes) {
                        throw new IOException("too large: over " + maxBytes + " bytes");
                    }
                    buffer.write(chunk, 0, read);
                }
            }
            return new Response(buffer.toByteArray(), charset(connection.getContentType()));
        } finally {
            connection.disconnect();
        }
    }

    /** The charset named in a Content-Type header, or UTF-8 (also for a name the system doesn't know). */
    static Charset charset(String contentType) {
        if (contentType != null) {
            for (String part : contentType.split(";")) {
                String p = part.trim();
                if (p.toLowerCase(Locale.ROOT).startsWith("charset=")) {
                    try {
                        return Charset.forName(p.substring(8).replace("\"", "").trim());
                    } catch (Exception ignored) {
                        break; // an unknown name: UTF-8 is the best guess for Arabic sources
                    }
                }
            }
        }
        return StandardCharsets.UTF_8;
    }

    /** Host and path only, for logs (no query string). */
    static String shortUrl(String address) {
        if (address == null) return "";
        int q = address.indexOf('?');
        return q < 0 ? address : address.substring(0, q);
    }
}
