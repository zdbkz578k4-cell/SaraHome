package com.example.duohome;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.util.LruCache;
import android.widget.ImageView;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * The videos' pictures on YouTube's page and on the full screen's «التالي»: fetched on four background threads (the
 * newest asked first, so the rows on screen come before those scrolled past), kept in memory while the page is used.
 */
final class TubeThumbs {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(12 * 1024 * 1024) {
        @Override
        protected int sizeOf(String key, Bitmap b) {
            return b.getByteCount();
        }
    };
    private static ExecutorService pool;

    private TubeThumbs() {
    }

    private static synchronized ExecutorService pool() {
        if (pool == null) {
            // LIFO: the last pictures asked for (the ones now on screen) are fetched first.
            ThreadPoolExecutor p = new ThreadPoolExecutor(4, 4, 30, TimeUnit.SECONDS, new LinkedBlockingDeque<Runnable>() {
                @Override
                public boolean offer(Runnable r) {
                    return offerFirst(r);
                }
            }, work -> {
                Thread t = new Thread(() -> {
                    Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
                    work.run();
                }, "SaraThumb");
                t.setDaemon(true);
                return t;
            });
            p.allowCoreThreadTimeOut(true);
            pool = p;
        }
        return pool;
    }

    /** Puts the picture at {@code url} in {@code view} (unless the view was given another picture meanwhile). */
    static void load(ImageView view, String url) {
        view.setTag(R.id.tube_thumb, url);
        Bitmap hit = url == null ? null : CACHE.get(url);
        view.setImageBitmap(hit);
        if (hit != null || url == null) return;
        pool().execute(() -> {
            if (!url.equals(view.getTag(R.id.tube_thumb))) return; // scrolled away, or the page was closed
            Bitmap b = null;
            try {
                byte[] data = Net.bytes(url, 8000, 10000, 600_000);
                b = BitmapFactory.decodeByteArray(data, 0, data.length);
            } catch (Exception e) {
                Net.warn("thumb", e);
            }
            if (b == null) return;
            CACHE.put(url, b);
            final Bitmap shown = b;
            MAIN.post(() -> {
                if (url.equals(view.getTag(R.id.tube_thumb))) view.setImageBitmap(shown);
            });
        });
    }
}
