package com.example.duohome;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.BitmapFactory;
import android.util.Base64;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Saves every Sara Home setting to one JSON file and reads it back, with the files that go with them:
 * the icons picked for single apps and the photo wallpaper. Caches (news, weather, matches, crests) are
 * left out; they come back by themselves.
 */
final class Backup {
    static final int FORMAT = 2;
    static final int MAX_DOCUMENT_BYTES = 12_000_000;
    private static final long MOST_ICON = 512L * 1024;
    private static final long MOST_PHOTO = 6L * 1024 * 1024;

    private Backup() {
    }

    private static boolean skipped(String key) {
        return key.startsWith("news_") || key.equals("page") || key.startsWith("pending_") || key.startsWith("wx_")
                || key.equals("matches_json") || key.equals("matches_time") || key.endsWith("_alert_next")
                || key.equals("match_alert_id") || key.equals("system_wallpaper_stamp")
                || key.equals("match_told") || key.equals("match_watch_next") || key.startsWith("table_")
                // the moment's state: what was copied, where the car is, whether Sara silenced the phone, the children's lock
                || key.startsWith("clip_")
                // OTA state is per-device (downloaded file, timers), never restored
                || key.startsWith("ota_ready") || key.equals("ota_moving_at") || key.equals("ota_last_day")
                || key.equals("usage_places") || key.equals("audio_devices_seen")
                // where the car was last (privacy; the new device finds its own), the update source (fixed in the
                // code since 4.5.12-car), and the flag of the removed phone manager
                || key.startsWith("loc_") || key.equals(CarUpdater.PREF_UPDATE_REPO) || key.equals("tv_open_phone_qr")
                // the journey of the day (where it started, the road so far) and the clubs' standing kept for the
                // wide match card; the saved destinations («وجهاتي») are kept
                || key.startsWith("trip_") || key.startsWith("standing_") || key.startsWith("home_league_")
                || key.startsWith("sport_") || key.startsWith("valet_") || key.equals("greet_day");
    }

    static String export(SharedPreferences prefs) throws JSONException {
        JSONObject values = new JSONObject();
        for (Map.Entry<String, ?> entry : prefs.getAll().entrySet()) {
            if (skipped(entry.getKey())) {
                continue;
            }
            Object value = entry.getValue();
            JSONObject typed = new JSONObject();
            if (value instanceof Boolean) {
                typed.put("t", "b").put("v", value);
            } else if (value instanceof Integer) {
                typed.put("t", "i").put("v", value);
            } else if (value instanceof Long) {
                typed.put("t", "l").put("v", value);
            } else if (value instanceof Float) {
                typed.put("t", "f").put("v", ((Float) value).doubleValue());
            } else if (value instanceof String) {
                typed.put("t", "s").put("v", value);
            } else if (value instanceof Set) {
                JSONArray array = new JSONArray();
                for (Object item : (Set<?>) value) {
                    array.put(String.valueOf(item));
                }
                typed.put("t", "set").put("v", array);
            } else {
                continue;
            }
            values.put(entry.getKey(), typed);
        }
        return new JSONObject().put("app", "SaraHome").put("format", FORMAT).put("values", values).toString(2);
    }

    /** Settings plus the files they need: custom icons and the photo wallpaper (base64). */
    static String exportAll(Context context, SharedPreferences prefs) throws Exception {
        JSONObject root = new JSONObject(export(prefs));
        JSONObject files = new JSONObject();
        File icons = new File(context.getFilesDir(), "icons");
        File[] list = icons.listFiles();
        if (list != null) {
            for (File file : list) {
                if (file.isFile() && file.getName().endsWith(".png") && file.length() < MOST_ICON) {
                    files.put("icons/" + file.getName(), Base64.encodeToString(read(file), Base64.NO_WRAP));
                }
            }
        }
        File photo = new File(context.getFilesDir(), "tv_custom_bg.jpg");
        if (photo.isFile() && photo.length() < MOST_PHOTO) {
            files.put("tv_custom_bg.jpg", Base64.encodeToString(read(photo), Base64.NO_WRAP));
        }
        return root.put("files", files).toString();
    }

    /**
     * Validates the backup before replacing any settings or existing assets. A picture in it that can't be used is
     * left out on its own; it no longer cancels the whole restore.
     */
    static void restoreAll(Context context, SharedPreferences prefs, String json) throws Exception {
        JSONObject root = new JSONObject(json);
        String app = root.optString("app");
        if (!"SaraHome".equals(app) && !"DuoHome".equals(app)) {
            throw new JSONException("Not a Sara Home backup");
        }
        Map<String, ?> previous = prefs.getAll();
        SharedPreferences.Editor editor = restoreEditor(prefs, previous, root.getJSONObject("values"));
        JSONObject files = root.isNull("files") ? null : root.getJSONObject("files");
        if (files == null || files.length() == 0) {
            commitSettings(prefs, previous, editor);
            return;
        }

        Path destination = context.getFilesDir().toPath();
        Path staging = Files.createTempDirectory(destination, "backup-restore-");
        List<RestoreFile> assets = new ArrayList<>();
        int installed = 0;
        boolean rollbackFailed = false;
        try {
            stageAssets(files, destination, staging, assets);
            for (RestoreFile asset : assets) {
                Files.move(asset.staged, asset.target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                installed++;
            }
            commitSettings(prefs, previous, editor);
        } catch (Exception failure) {
            for (int i = installed - 1; i >= 0; i--) {
                RestoreFile asset = assets.get(i);
                try {
                    if (asset.original == null) {
                        Files.deleteIfExists(asset.target);
                    } else {
                        Files.move(asset.original, asset.target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                    }
                } catch (IOException rollbackFailure) {
                    rollbackFailed = true;
                    failure.addSuppressed(rollbackFailure);
                }
            }
            throw failure;
        } finally {
            if (!rollbackFailed) {
                File[] temporary = staging.toFile().listFiles();
                if (temporary != null) {
                    for (File file : temporary) {
                        file.delete();
                    }
                }
                staging.toFile().delete();
            }
        }
    }

    private static void stageAssets(JSONObject files, Path destination, Path staging, List<RestoreFile> assets)
            throws IOException, JSONException {
        Iterator<String> names = files.keys();
        while (names.hasNext()) {
            String name = names.next();
            boolean icon = name.startsWith("icons/") && name.endsWith(".png") && !name.contains("..") && name.indexOf('/', 6) < 0;
            if (!icon && !"tv_custom_bg.jpg".equals(name)) {
                continue;
            }
            Object encoded = files.get(name);
            if (!(encoded instanceof String)) {
                continue;
            }
            byte[] data;
            try {
                data = Base64.decode((String) encoded, Base64.DEFAULT);
            } catch (IllegalArgumentException badBase64) {
                continue;
            }
            if (data.length == 0 || data.length >= (icon ? MOST_ICON : MOST_PHOTO)) {
                continue;
            }
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, bounds);
            // The wallpaper used to be saved exactly as uploaded from the phone, so a PNG can sit under the .jpg name.
            boolean usable = icon ? "image/png".equals(bounds.outMimeType)
                    : "image/jpeg".equals(bounds.outMimeType) || "image/png".equals(bounds.outMimeType);
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0 || !usable) {
                continue;
            }

            Path target = destination.resolve(name);
            Files.createDirectories(target.getParent());
            Path original = null;
            if (Files.exists(target)) {
                if (!Files.isRegularFile(target)) {
                    continue;
                }
                original = staging.resolve(assets.size() + ".original");
                Files.copy(target, original);
            }
            Path staged = staging.resolve(assets.size() + ".restored");
            Files.write(staged, data);
            assets.add(new RestoreFile(staged, target, original));
        }
    }

    private static final class RestoreFile {
        final Path staged;
        final Path target;
        final Path original;

        RestoreFile(Path staged, Path target, Path original) {
            this.staged = staged;
            this.target = target;
            this.original = original;
        }
    }

    private static byte[] read(File file) throws IOException {
        try (java.io.InputStream in = new java.io.FileInputStream(file)) {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] chunk = new byte[16384];
            int count;
            while ((count = in.read(chunk)) > 0) {
                out.write(chunk, 0, count);
            }
            return out.toByteArray();
        }
    }

    private static SharedPreferences.Editor restoreEditor(SharedPreferences prefs, Map<String, ?> previous,
            JSONObject values) throws JSONException {
        SharedPreferences.Editor editor = prefs.edit();
        for (String key : previous.keySet()) {
            if (!skipped(key)) {
                editor.remove(key);
            }
        }
        Iterator<String> keys = values.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            if (skipped(key)) {
                continue;
            }
            JSONObject typed = values.getJSONObject(key);
            String type = typed.getString("t");
            switch (type) {
                case "b":
                    editor.putBoolean(key, typed.getBoolean("v"));
                    break;
                case "i":
                    editor.putInt(key, typed.getInt("v"));
                    break;
                case "l":
                    editor.putLong(key, typed.getLong("v"));
                    break;
                case "f":
                    editor.putFloat(key, (float) typed.getDouble("v"));
                    break;
                case "s":
                    editor.putString(key, typed.getString("v"));
                    break;
                case "set": {
                    JSONArray array = typed.getJSONArray("v");
                    HashSet<String> set = new HashSet<>();
                    for (int i = 0; i < array.length(); i++) {
                        set.add(array.getString(i));
                    }
                    editor.putStringSet(key, set);
                    break;
                }
                default:
                    break;
            }
        }
        editor.putInt("config_stamp", prefs.getInt("config_stamp", 0) + 1);
        return editor;
    }

    private static void commitSettings(SharedPreferences prefs, Map<String, ?> previous,
            SharedPreferences.Editor editor) throws IOException {
        if (editor.commit()) {
            return;
        }

        // Android also updates the in-memory preferences when writing to disk fails.
        SharedPreferences.Editor rollback = prefs.edit();
        for (String key : prefs.getAll().keySet()) {
            if (!skipped(key) && !previous.containsKey(key)) {
                rollback.remove(key);
            }
        }
        for (Map.Entry<String, ?> entry : previous.entrySet()) {
            if (!skipped(entry.getKey())) {
                putPrevious(rollback, entry.getKey(), entry.getValue());
            }
        }
        IOException failure = new IOException("Could not save restored settings");
        if (!rollback.commit()) {
            failure.addSuppressed(new IOException("Could not persist previous settings"));
        }
        throw failure;
    }

    @SuppressWarnings("unchecked") // SharedPreferences only stores sets of strings.
    private static void putPrevious(SharedPreferences.Editor editor, String key, Object value) {
        if (value instanceof Boolean) {
            editor.putBoolean(key, (Boolean) value);
        } else if (value instanceof Integer) {
            editor.putInt(key, (Integer) value);
        } else if (value instanceof Long) {
            editor.putLong(key, (Long) value);
        } else if (value instanceof Float) {
            editor.putFloat(key, (Float) value);
        } else if (value instanceof Set) {
            editor.putStringSet(key, (Set<String>) value);
        } else if (value instanceof String) {
            editor.putString(key, (String) value);
        }
    }
}
