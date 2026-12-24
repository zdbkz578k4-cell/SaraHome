package com.example.duohome;

import android.content.Context;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Surahs saved on the box for the road («حفظ للرحلة»), so a highway without coverage doesn't cut the recitation.
 * Kept in the app's own music folder, one folder per reciter; the player plays the file when it is there.
 */
final class SurahDownloads {
    interface Progress {
        /** 0..100, or -1 when it failed. Called on the download thread. */
        void onProgress(int percent);
    }

    private SurahDownloads() {
    }

    static File folder(Context context, String server) {
        File base = context.getExternalFilesDir(android.os.Environment.DIRECTORY_MUSIC);
        if (base == null) base = new File(context.getFilesDir(), "music");
        String name = server.replaceAll("^https?://", "").replaceAll("[^0-9A-Za-z]+", "_");
        return new File(new File(base, "quran"), name);
    }

    static File file(Context context, String server, int surah) {
        return new File(folder(context, server), String.format(Locale.US, "%03d.mp3", surah));
    }

    static boolean saved(Context context, String server, int surah) {
        return file(context, server, surah).exists();
    }

    /** Every reciter's saved files, the one being downloaded among them. */
    private static List<File> all(Context context) {
        List<File> all = new ArrayList<>();
        File[] reciters = folder(context, "x").getParentFile().listFiles();
        for (int i = 0; reciters != null && i < reciters.length; i++) {
            File[] files = reciters[i].listFiles();
            if (files != null) Collections.addAll(all, files);
        }
        return all;
    }

    static int count(Context context) {
        int n = 0;
        for (File f : all(context)) if (f.getName().endsWith(".mp3")) n++;
        return n;
    }

    /** All saved surahs of all reciters, in bytes. */
    static long totalBytes(Context context) {
        long total = 0;
        for (File f : all(context)) total += f.length();
        return total;
    }

    static void deleteAll(Context context) {
        for (File f : all(context)) {
            f.delete();
            f.getParentFile().delete(); // the reciter's folder, with its last file
        }
    }

    static boolean delete(Context context, String server, int surah) {
        return file(context, server, surah).delete();
    }

    /** Downloads one surah to a temporary name, then renames it, so a cut-off download never plays. Off the main thread. */
    static boolean download(Context context, String server, int surah, Progress progress) {
        File target = file(context, server, surah);
        File folder = target.getParentFile();
        if (folder != null && !folder.exists() && !folder.mkdirs()) {
            progress.onProgress(-1);
            return false;
        }
        File temp = new File(target.getPath() + ".part");
        String address = server + String.format(Locale.US, "%03d.mp3", surah);
        try {
            HttpURLConnection connection = (HttpURLConnection) new URL(address).openConnection();
            connection.setInstanceFollowRedirects(true);
            connection.setConnectTimeout(10000);
            connection.setReadTimeout(20000);
            try {
                if (connection.getResponseCode() != 200) {
                    progress.onProgress(-1);
                    return false;
                }
                long length = connection.getContentLengthLong();
                long read = 0;
                int last = -1;
                try (InputStream in = connection.getInputStream(); FileOutputStream out = new FileOutputStream(temp)) {
                    byte[] chunk = new byte[64 * 1024];
                    int n;
                    while ((n = in.read(chunk)) > 0) {
                        out.write(chunk, 0, n);
                        read += n;
                        int percent = length > 0 ? (int) (read * 100 / length) : 50;
                        if (percent != last) {
                            last = percent;
                            progress.onProgress(Math.min(99, percent));
                        }
                    }
                }
                if (length > 0 && read < length) {
                    temp.delete();
                    progress.onProgress(-1);
                    return false;
                }
            } finally {
                connection.disconnect();
            }
            if (!temp.renameTo(target)) {
                temp.delete();
                progress.onProgress(-1);
                return false;
            }
            progress.onProgress(100);
            return true;
        } catch (Exception e) {
            temp.delete();
            progress.onProgress(-1);
            return false;
        }
    }
}
