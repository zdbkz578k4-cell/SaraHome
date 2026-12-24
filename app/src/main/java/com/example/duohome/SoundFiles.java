package com.example.duohome;

import android.Manifest;
import android.content.BroadcastReceiver;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.UriPermission;
import android.content.pm.PackageManager;
import android.content.res.AssetFileDescriptor;
import android.database.ContentObserver;
import android.database.Cursor;
import android.hardware.usb.UsbConstants;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbManager;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.widget.Toast;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 5.7.0-car: «ملفات الصوت»: the sound files (only sound, never a video) the box can reach. 5.7.1: every kind Android
 * plays by itself, not MP3 alone.
 *
 * - The box's own memory and a memory card come from Android's list of sounds (MediaStore), by themselves.
 * - A USB drive: Android 13 mounts it but shows it to apps only when the maker marked it so (StorageManagerService,
 *   onVolumeCreatedLocked: «adoptable» disks). Otherwise the driver allows it once in Android's own folder window; the
 *   permission is kept by Android and names that drive, so it is read by itself each time it is plugged in.
 * - Any other folder is added in the same window.
 *
 * All reading is off the main thread; what it finds is handed over whole on the main thread.
 */
final class SoundFiles {
    /**
     * The kinds, by the end of the name: those of Android's own list of what it plays, and their other usual names (m4b,
     * oga, opus). Not mp4, 3gp, mkv and webm, which are mostly video, nor wma, which Android does not play.
     */
    private static final Set<String> KINDS = new HashSet<>(java.util.Arrays.asList(
            "mp3", "m4a", "m4b", "aac", "wav", "ogg", "oga", "opus", "flac", "amr"));
    /** Where a file is, in the page's order. */
    static final int USB = 0, CARD = 1, BOX = 2;
    static final int REQUEST_FOLDER = 1003, REQUEST_READ = 1004;
    /** The read permission was asked for once with the home's first questions. */
    static final String PREF_ASKED = "sound_files_asked";
    /** USB drives the driver did not want read (maker:product), so the home stops offering them. */
    private static final String PREF_IGNORED = "sound_usb_ignored";
    private static final String FOLDERS = "com.android.externalstorage.documents";
    private static final int MOST = 5000, DEEPEST = 8;

    /** One sound file. Its name is the file's own, as the driver named it, not what is written inside it. */
    static final class Track {
        /** The same for the same file whatever way it was found: the volume and the path on it. */
        final String key;
        final String uri;
        final String title;
        /** The folder it is in; empty at the root of a drive. */
        final String folder;
        final int place;
        private final String order;
        /** Its length in milliseconds; 0 until it is known. */
        long ms;

        Track(String key, String uri, String fileName, String folder, int place, String path, long ms) {
            this.key = key;
            this.uri = uri;
            this.title = tidy(fileName);
            this.folder = folder;
            this.place = place;
            this.order = path.toLowerCase(Locale.ROOT);
            this.ms = ms;
        }

        /** «قصص مسموعة · الفلاش», or only where it is. */
        String note() {
            return folder.isEmpty() ? placeName(place) : folder + " · " + placeName(place);
        }
    }

    private final HomeActivity home;
    private final Runnable changed;
    /** A file's length became known. */
    Runnable lengthKnown;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final ExecutorService lengths = Executors.newSingleThreadExecutor();
    private final SharedPreferences kept;
    private final Set<String> asked = new HashSet<>();

    private List<Track> tracks = Collections.emptyList();
    private Map<String, Integer> places = new HashMap<>();
    private boolean scanned, scanning, again, gone;
    /** When a drive was last plugged in; how long one may take before it answers. */
    private long pluggedAt;
    private static final long READY_MS = 12000L;
    /** A USB drive is plugged in that Android does not show and that was not allowed yet; null for none. */
    private String newDrive;
    /** The folder just added, until the scan tells what is in it. */
    private String justAdded;

    SoundFiles(HomeActivity home, Runnable changed) {
        this.home = home;
        this.changed = changed;
        this.kept = home.getSharedPreferences("sound_lengths", Context.MODE_PRIVATE);
    }

    // ================================================================ what there is

    /** Every file, by place, then folder, then name («الجزء 2» before «الجزء 10»). */
    List<Track> tracks() {
        return tracks;
    }

    boolean scanned() {
        return scanned;
    }

    boolean hasNewDrive() {
        return newDrive != null;
    }

    int indexOf(String key) {
        Integer i = key == null ? null : places.get(key);
        return i == null ? -1 : i;
    }

    Track byKey(String key) {
        int i = indexOf(key);
        return i < 0 ? null : tracks.get(i);
    }

    static String placeName(int place) {
        return L10n.t(place == USB ? "الفلاش" : place == CARD ? "بطاقة الذاكرة" : "ملفات العلبة");
    }

    /** «42 ملفًا» with the noun as the number asks for it. */
    static String count(int n) {
        if (L10n.isEnglish()) return n + (n == 1 ? " file" : " files");
        if (n == 1) return "ملف واحد";
        if (n == 2) return "ملفان";
        int r = n % 100;
        return n + (r >= 3 && r <= 10 ? " ملفات" : r >= 11 ? " ملفًا" : " ملف");
    }

    private static String tidy(String fileName) {
        String s = fileName;
        if (sound(s)) s = s.substring(0, s.lastIndexOf('.'));
        s = s.replace('_', ' ').replaceAll("\\s+", " ").trim();
        return s.isEmpty() ? fileName : s;
    }

    private static boolean sound(String name) {
        return name != null && KINDS.contains(name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT));
    }

    // ================================================================ life

    private final Runnable scan = this::scanNow;
    /** The look that settles whether a plugged drive is new; no other look takes its place. */
    private final Runnable last = this::scanNow;

    private final BroadcastReceiver plugs = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (UsbManager.ACTION_USB_DEVICE_ATTACHED.equals(intent.getAction())) {
                plugged();
            } else {
                rescan(600L);
            }
        }
    };

    /** A drive takes a few seconds to be ready: it is looked for until then, and called new only after that. */
    private void plugged() {
        pluggedAt = SystemClock.elapsedRealtime();
        for (long wait : new long[]{2500L, 6000L}) main.postDelayed(scan, wait);
        main.removeCallbacks(last);
        main.postDelayed(last, READY_MS + 1000L);
    }

    /** Android reads a new card file by file and says so each time: one look a while after the first word. */
    private boolean soon;
    private final Runnable look = () -> {
        soon = false;
        scanNow();
    };
    private final ContentObserver sounds = new ContentObserver(main) {
        @Override
        public void onChange(boolean self) {
            if (soon) return;
            soon = true;
            main.postDelayed(look, 1500L);
        }
    };

    void start() {
        IntentFilter volumes = new IntentFilter();
        for (String a : new String[]{Intent.ACTION_MEDIA_MOUNTED, Intent.ACTION_MEDIA_EJECT, Intent.ACTION_MEDIA_UNMOUNTED,
                Intent.ACTION_MEDIA_REMOVED, Intent.ACTION_MEDIA_BAD_REMOVAL}) {
            volumes.addAction(a);
        }
        volumes.addDataScheme("file");
        IntentFilter usb = new IntentFilter(UsbManager.ACTION_USB_DEVICE_ATTACHED);
        usb.addAction(UsbManager.ACTION_USB_DEVICE_DETACHED);
        for (IntentFilter f : new IntentFilter[]{volumes, usb}) {
            if (Build.VERSION.SDK_INT >= 33) home.registerReceiver(plugs, f, Context.RECEIVER_NOT_EXPORTED);
            else home.registerReceiver(plugs, f);
        }
        home.getContentResolver().registerContentObserver(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, sounds);
        rescan(1200L);
        plugged(); // a drive may have been in the box before the home started
    }

    void destroy() {
        gone = true;
        main.removeCallbacksAndMessages(null);
        try {
            home.unregisterReceiver(plugs);
        } catch (Exception ignored) {
        }
        home.getContentResolver().unregisterContentObserver(sounds);
        io.shutdownNow();
        lengths.shutdownNow();
    }

    void rescan(long wait) {
        main.removeCallbacks(scan);
        main.postDelayed(scan, wait);
    }

    // ================================================================ the read permission

    static String permission() {
        return Build.VERSION.SDK_INT >= 33 ? Manifest.permission.READ_MEDIA_AUDIO : Manifest.permission.READ_EXTERNAL_STORAGE;
    }

    boolean permitted() {
        return home.checkSelfPermission(permission()) == PackageManager.PERMISSION_GRANTED;
    }

    /** «اسمح بقراءة ملفات الصوت» on the page. */
    void askToRead() {
        home.requestPermissions(new String[]{permission()}, REQUEST_READ);
    }

    /** Refused for good earlier: Android no longer asks, so its own page for the app opens. */
    void readAnswered() {
        if (permitted()) {
            rescan(0L);
        } else if (!home.shouldShowRequestPermissionRationale(permission())) {
            try {
                home.startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", home.getPackageName(), null)));
            } catch (Exception e) {
                Net.warn("sound files: settings", e);
            }
        }
    }

    // ================================================================ folders and drives the driver allows

    /** The folder window was opened for the new drive («فلاش جديد»), not for another folder. */
    private boolean forDrive;

    /** Android's own folder window: for a drive that was just plugged in, or for any folder. */
    void askFolder(boolean drive) {
        forDrive = drive;
        // A folder in the drive, not the drive itself: Android may refuse a whole drive («Can't use this folder»), as it
        // does with a memory card.
        String how = drive
                ? "اختر الفلاش من القائمة الجانبية، ثم المجلد الذي فيه الملفات، ثم «استخدام هذا المجلد»، ثم «السماح»"
                : "اختر المجلد، ثم «استخدام هذا المجلد»، ثم «السماح»";
        try {
            home.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION), REQUEST_FOLDER);
            L10n.toast(home, L10n.t(how), Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Net.warn("sound files: no folder window", e);
            L10n.toast(home, L10n.t("ليس في العلبة نافذة لاختيار المجلدات. استعمل بطاقة ذاكرة أو «استقبال ملفات» من القائمة."),
                    Toast.LENGTH_LONG).show();
            if (drive) ignoreDrive();
        }
    }

    void folderAnswered(int result, Intent data) {
        Uri tree = result == android.app.Activity.RESULT_OK && data != null ? data.getData() : null;
        if (tree == null) {
            if (!forDrive || newDrive == null) return;
            ignoreDrive();
            L10n.toast(home, L10n.t("لن يُعرض هذا الفلاش. لإضافته لاحقًا: القائمة، ثم «ملفات الصوت»، ثم «أضف مجلدًا»."),
                    Toast.LENGTH_LONG).show();
            return;
        }
        try {
            home.getContentResolver().takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            justAdded = tree.toString();
        } catch (Exception e) {
            Net.warn("sound files: folder", e);
        }
        rescan(0L);
    }

    private void ignoreDrive() {
        if (newDrive == null) return;
        Set<String> all = new HashSet<>(home.prefs.getStringSet(PREF_IGNORED, Collections.emptySet()));
        all.add(newDrive);
        home.prefs.edit().putStringSet(PREF_IGNORED, all).apply();
        newDrive = null;
        changed.run();
    }

    /** The folders the driver added: the name shown, and the address to take one out with. */
    Map<String, Uri> folders() {
        Map<String, Uri> out = new LinkedHashMap<>();
        for (UriPermission p : home.getContentResolver().getPersistedUriPermissions()) {
            if (!p.isReadPermission() || !DocumentsContract.isTreeUri(p.getUri())) continue;
            String id = DocumentsContract.getTreeDocumentId(p.getUri());
            String path = id.substring(id.indexOf(':') + 1);
            String name = path.isEmpty() ? L10n.t("الفلاش") + " " + id.replace(":", "") : path.substring(path.lastIndexOf('/') + 1);
            while (out.containsKey(name)) name += " ";
            out.put(name, p.getUri());
        }
        return out;
    }

    void removeFolder(Uri tree) {
        try {
            home.getContentResolver().releasePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (Exception e) {
            Net.warn("sound files: release", e);
        }
        rescan(0L);
    }

    // ================================================================ reading

    private void scanNow() {
        if (scanning) {
            again = true;
            return;
        }
        scanning = true;
        final boolean ready = SystemClock.elapsedRealtime() - pluggedAt > READY_MS;
        final String added = justAdded;
        justAdded = null;
        final Set<String> ignored = new HashSet<>(home.prefs.getStringSet(PREF_IGNORED, Collections.emptySet()));
        io.execute(() -> {
            final Map<String, Track> found = new LinkedHashMap<>();
            final Map<String, Integer> volumes = volumes();
            boolean driveKnown = volumes.containsValue(USB);
            fromAndroid(found, volumes);
            int inAdded = -1;
            for (UriPermission p : home.getContentResolver().getPersistedUriPermissions()) {
                Uri tree = p.getUri();
                if (!p.isReadPermission() || !DocumentsContract.isTreeUri(tree)) continue;
                int before = found.size();
                int seen = fromFolder(tree, found, volumes);
                if (seen >= 0 && FOLDERS.equals(tree.getAuthority()) && placeOf(volume(tree), volumes) == USB) driveKnown = true;
                if (tree.toString().equals(added)) inAdded = Math.max(seen, found.size() - before);
            }
            final List<Track> all = new ArrayList<>(found.values());
            Collections.sort(all, (a, b) -> a.place != b.place ? Integer.compare(a.place, b.place) : natural(a.order, b.order));
            final Map<String, Integer> index = new HashMap<>();
            for (int i = 0; i < all.size(); i++) index.put(all.get(i).key, i);
            final String drive = driveKnown || !ready ? null : pluggedDrive(ignored);
            final int addedCount = inAdded;
            main.post(() -> {
                if (gone) return;
                scanning = false;
                tracks = Collections.unmodifiableList(all);
                places = index;
                newDrive = drive;
                scanned = true;
                android.util.Log.i("SaraHome", "sound files: " + all.size() + ", new drive: " + drive);
                if (addedCount == 0) {
                    L10n.toast(home, L10n.t("لا توجد ملفات صوتية في هذا المجلد"), Toast.LENGTH_LONG).show();
                }
                changed.run();
                if (again) {
                    again = false;
                    rescan(300L);
                }
            });
        });
    }

    /** The volumes Android shows to apps now, by their id: a USB drive or a card (its own memory is not listed). */
    private Map<String, Integer> volumes() {
        Map<String, Integer> out = new HashMap<>();
        try {
            StorageManager m = home.getSystemService(StorageManager.class);
            for (StorageVolume v : m.getStorageVolumes()) {
                if (v.isPrimary() || v.getUuid() == null || !Environment.MEDIA_MOUNTED.equals(v.getState())) continue;
                String name = String.valueOf(v.getDescription(home)).toUpperCase(Locale.ROOT);
                out.put(v.getUuid().toLowerCase(Locale.ROOT), name.contains("USB") ? USB : CARD);
            }
        } catch (Exception e) {
            Net.warn("sound files: volumes", e);
        }
        return out;
    }

    /** A drive that only the folder window reaches is a USB one: Android shows the cards itself. */
    private static int placeOf(String volume, Map<String, Integer> volumes) {
        if (volume.equals("primary") || volume.equals("home")) return BOX;
        Integer known = volumes.get(volume);
        return known != null ? known : USB;
    }

    private static String volume(Uri tree) {
        String id = DocumentsContract.getTreeDocumentId(tree);
        int colon = id.indexOf(':');
        return (colon < 0 ? id : id.substring(0, colon)).toLowerCase(Locale.ROOT);
    }

    /** What Android's list of sounds has: the box's memory, a card, and a drive where the maker shows it. */
    @SuppressWarnings("deprecation") // the path is only read here, and tells the volume, the folder and the name at once
    private void fromAndroid(Map<String, Track> found, Map<String, Integer> volumes) {
        Uri base = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
        String[] columns = {MediaStore.Audio.Media._ID, MediaStore.Audio.Media.DATA, MediaStore.Audio.Media.DURATION};
        try (Cursor c = home.getContentResolver().query(base, columns, null, null, null)) {
            while (c != null && c.moveToNext() && found.size() < MOST) {
                String path = c.getString(1);
                if (!sound(path) || !path.startsWith("/storage/")) continue;
                // The apps' own folders and Android's tones are not the driver's files.
                if (path.contains("/Android/") || path.contains("/Ringtones/") || path.contains("/Notifications/")
                        || path.contains("/Alarms/")) continue;
                String rest = path.substring("/storage/".length());
                int cut = rest.indexOf('/');
                if (cut < 0) continue;
                String volume = rest.substring(0, cut).toLowerCase(Locale.ROOT);
                String inside = rest.substring(cut + 1);
                if (volume.equals("emulated")) {
                    volume = "primary";
                    inside = inside.substring(inside.indexOf('/') + 1); // the user's number
                }
                add(found, volume, inside, ContentUris.withAppendedId(base, c.getLong(0)).toString(), volumes, c.getLong(2));
            }
        } catch (Exception e) {
            Net.warn("sound files: list", e);
        }
    }

    private void add(Map<String, Track> found, String volume, String inside, String uri, Map<String, Integer> volumes, long ms) {
        String key = volume + ":" + inside;
        if (found.containsKey(key)) return;
        int slash = inside.lastIndexOf('/');
        String parent = slash < 0 ? "" : inside.substring(0, slash);
        found.put(key, new Track(key, uri, inside.substring(slash + 1), parent.substring(parent.lastIndexOf('/') + 1),
                placeOf(volume, volumes), inside, ms > 0 ? ms : kept.getLong(key, 0L)));
    }

    /** The files under an allowed folder; how many it holds, or -1 when it is not there now (the drive is out). */
    private int fromFolder(Uri tree, Map<String, Track> found, Map<String, Integer> volumes) {
        String root = DocumentsContract.getTreeDocumentId(tree);
        boolean files = FOLDERS.equals(tree.getAuthority());
        String volume = files ? volume(tree) : "primary";
        ArrayDeque<String[]> todo = new ArrayDeque<>();
        todo.add(new String[]{root, "", "0"});
        int seen = -1;
        while (!todo.isEmpty() && found.size() < MOST) {
            String[] at = todo.poll();
            int depth = Integer.parseInt(at[2]);
            try (Cursor c = home.getContentResolver().query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, at[0]),
                    new String[]{DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                            DocumentsContract.Document.COLUMN_MIME_TYPE}, null, null, null)) {
                if (c == null) continue;
                if (seen < 0) seen = 0;
                while (c.moveToNext()) {
                    String id = c.getString(0), name = c.getString(1);
                    if (id == null || name == null || name.startsWith(".")) continue;
                    String inside = at[1].isEmpty() ? name : at[1] + "/" + name;
                    if (DocumentsContract.Document.MIME_TYPE_DIR.equals(c.getString(2))) {
                        if (depth < DEEPEST && !name.equals("Android")) todo.add(new String[]{id, inside, String.valueOf(depth + 1)});
                    } else if (sound(name)) {
                        seen++;
                        // The path on the volume, so a file Android listed too is not shown twice.
                        String whole = files ? id.substring(id.indexOf(':') + 1) : inside;
                        add(found, volume, whole, DocumentsContract.buildDocumentUriUsingTree(tree, id).toString(), volumes, 0L);
                    }
                }
            } catch (Exception e) {
                // The drive is not plugged in, or was taken out while it was read.
                if (at[0].equals(root)) return -1;
            }
        }
        return seen;
    }

    /** A USB storage device plugged in now, as maker:product; null when there is none or the driver said no to it. */
    private String pluggedDrive(Set<String> ignored) {
        // The screenshot harness only: the emulator has no USB drive to plug in.
        String demo = home.prefs.getString("usb_demo", null);
        if (demo != null && !ignored.contains(demo)) return demo;
        try {
            for (UsbDevice d : home.getSystemService(UsbManager.class).getDeviceList().values()) {
                for (int i = 0; i < d.getInterfaceCount(); i++) {
                    if (d.getInterface(i).getInterfaceClass() != UsbConstants.USB_CLASS_MASS_STORAGE) continue;
                    String id = d.getVendorId() + ":" + d.getProductId();
                    if (!ignored.contains(id)) return id;
                }
            }
        } catch (Exception e) {
            Net.warn("sound files: usb", e);
        }
        return null;
    }

    /** Whether the file can still be opened (its drive may have been taken out). Off the main thread. */
    boolean opens(String uri) {
        try (AssetFileDescriptor f = home.getContentResolver().openAssetFileDescriptor(Uri.parse(uri), "r")) {
            return f != null;
        } catch (Exception e) {
            return false;
        }
    }

    /** Asks for a file's length when its row shows without one: read once from the file, then kept. */
    void wantLength(final Track t) {
        if (t.ms > 0 || !asked.add(t.key) || lengths.isShutdown()) return;
        lengths.execute(() -> {
            long ms = 0;
            MediaMetadataRetriever r = new MediaMetadataRetriever();
            try {
                r.setDataSource(home, Uri.parse(t.uri));
                String d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
                if (d != null) ms = Long.parseLong(d);
            } catch (Exception ignored) {
                // Not a sound after all, or its drive is out: the row stays without a length.
            } finally {
                try { r.release(); } catch (Exception ignored) {}
            }
            final long known = ms;
            if (known <= 0) return;
            if (kept.getAll().size() > MOST) kept.edit().clear().apply();
            kept.edit().putLong(t.key, known).apply();
            main.post(() -> {
                t.ms = known;
                if (lengthKnown != null) lengthKnown.run();
            });
        });
    }

    /** Names in the order people expect: the numbers in them by their value. */
    static int natural(String a, String b) {
        int i = 0, j = 0;
        while (i < a.length() && j < b.length()) {
            char x = a.charAt(i), y = b.charAt(j);
            if (Character.isDigit(x) && Character.isDigit(y)) {
                long n = 0, m = 0;
                while (i < a.length() && Character.isDigit(a.charAt(i))) n = Math.min(n * 10 + Character.digit(a.charAt(i++), 10), 1L << 50);
                while (j < b.length() && Character.isDigit(b.charAt(j))) m = Math.min(m * 10 + Character.digit(b.charAt(j++), 10), 1L << 50);
                if (n != m) return Long.compare(n, m);
            } else {
                if (x != y) {
                    // A folder's files stand together: its end comes before any letter.
                    return x == '/' ? -1 : y == '/' ? 1 : Character.compare(x, y);
                }
                i++;
                j++;
            }
        }
        return Integer.compare(a.length() - i, b.length() - j);
    }
}
