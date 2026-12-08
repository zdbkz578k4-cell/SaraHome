package com.example.duohome;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.webkit.MimeTypeMap;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 4.16.1-tv: «استقبال الملفات». While its window is open the TV serves one small page on the home network; a phone
 * (iPhone or Android, no app) opens it from the QR code, types the four-digit code shown on the TV and sends files,
 * which land in the TV's Downloads (Download/SaraHome). Nothing listens once the window closes; ten wrong codes
 * close it too. No internet, no account: the files go straight from the phone to the TV.
 */
final class FileDrop {
    interface Listener {
        /** On the main thread: the list or the state changed. */
        void changed();
    }

    static final class Item {
        final String name;
        final long size;
        volatile long got;
        volatile boolean done;
        volatile boolean failed;
        Uri uri;   // Android 10+: the Downloads entry
        File file; // older Android: the file itself

        Item(String name, long size) {
            this.name = name;
            this.size = size;
        }

        boolean apk() {
            return name.toLowerCase(Locale.ROOT).endsWith(".apk");
        }
    }

    static final int FIRST_PORT = 8080;
    static final int MAX_WRONG = 10;
    static final String FOLDER = "SaraHome";

    private final Context app;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService pool = Executors.newFixedThreadPool(4);
    private final List<Item> items = Collections.synchronizedList(new ArrayList<>());
    final String pin;
    private ServerSocket server;
    private volatile boolean running;
    private volatile boolean locked;
    private int wrong;

    private FileDrop(Context context, Listener listener) {
        this.app = context.getApplicationContext();
        this.listener = listener;
        this.pin = newPin(new SecureRandom());
    }

    /** Pure: four digits, never all alike (a code that looks random to whoever reads the screen). */
    static String newPin(java.util.Random r) {
        while (true) {
            String p = String.format(Locale.US, "%04d", r.nextInt(10000));
            if (p.chars().distinct().count() > 1) return p;
        }
    }

    /** Opens the server on the first free port from 8080; throws when none of ten is free. */
    static FileDrop start(Context context, Listener listener) throws IOException {
        FileDrop d = new FileDrop(context, listener);
        IOException last = null;
        for (int port = FIRST_PORT; port < FIRST_PORT + 10; port++) {
            try {
                d.server = new ServerSocket(port);
                break;
            } catch (IOException e) {
                last = e;
            }
        }
        if (d.server == null) throw last != null ? last : new IOException("no port");
        d.running = true;
        Thread accept = new Thread(d::acceptLoop, "SaraFileDrop");
        accept.setDaemon(true);
        accept.start();
        return d;
    }

    int port() {
        return server == null ? 0 : server.getLocalPort();
    }

    boolean locked() {
        return locked;
    }

    List<Item> items() {
        synchronized (items) {
            return new ArrayList<>(items);
        }
    }

    /** The address a phone on the same network opens, or null without a home network. */
    String address() {
        String ip = localIp();
        return ip == null ? null : "http://" + ip + ":" + port() + "/";
    }

    void stop() {
        running = false;
        try {
            if (server != null) server.close();
        } catch (IOException quiet) {
            Quiet.log("FileDrop:stop", quiet);
        }
        pool.shutdownNow();
    }

    /** The TV's IPv4 address on the home network (Wi-Fi or cable), the private ranges first. */
    static String localIp() {
        String fallback = null;
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback() || ni.isVirtual()) continue;
                for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                    if (!(a instanceof Inet4Address) || a.isLoopbackAddress()) continue;
                    if (a.isSiteLocalAddress()) return a.getHostAddress();
                    if (fallback == null) fallback = a.getHostAddress();
                }
            }
        } catch (Exception e) {
            Quiet.log("FileDrop:ip", e);
        }
        return fallback;
    }

    private void acceptLoop() {
        while (running) {
            try {
                final Socket s = server.accept();
                pool.execute(() -> serve(s));
            } catch (Exception e) {
                if (running) Quiet.log("FileDrop:accept", e);
            }
        }
    }

    private void changed() {
        main.post(listener::changed);
    }

    // ---------------------------------------------------------------- HTTP

    private void serve(Socket s) {
        try (Socket socket = s) {
            socket.setSoTimeout(30000);
            InputStream in = new BufferedInputStream(socket.getInputStream(), 64 * 1024);
            OutputStream out = socket.getOutputStream();
            String requestLine = line(in);
            if (requestLine == null) return;
            long length = -1;
            for (String h = line(in); h != null && !h.isEmpty(); h = line(in)) {
                int c = h.indexOf(':');
                if (c > 0 && h.substring(0, c).trim().equalsIgnoreCase("Content-Length")) {
                    try {
                        length = Long.parseLong(h.substring(c + 1).trim());
                    } catch (NumberFormatException ignored) {
                        length = -1;
                    }
                }
            }
            String[] parts = requestLine.split(" ");
            if (parts.length < 2) return;
            String method = parts[0];
            String target = parts[1];
            String path = target.contains("?") ? target.substring(0, target.indexOf('?')) : target;
            String query = target.contains("?") ? target.substring(target.indexOf('?') + 1) : "";
            if ("GET".equals(method) && ("/".equals(path) || "/index.html".equals(path))) {
                send(out, 200, "text/html; charset=utf-8", page().getBytes(StandardCharsets.UTF_8));
            } else if ("POST".equals(method) && "/check".equals(path)) {
                boolean ok = pinOk(param(query, "pin"));
                send(out, ok ? 200 : 403, "application/json", (ok ? "{\"ok\":true}" : "{\"ok\":false}").getBytes(StandardCharsets.UTF_8));
            } else if ("POST".equals(method) && "/up".equals(path)) {
                upload(in, out, param(query, "pin"), param(query, "name"), length);
            } else {
                send(out, 404, "text/plain", "not found".getBytes(StandardCharsets.UTF_8));
            }
        } catch (Exception e) {
            Quiet.log("FileDrop:serve", e);
        }
    }

    private synchronized boolean pinOk(String given) {
        if (locked) return false;
        if (pin.equals(given)) return true;
        wrong++;
        if (wrong >= MAX_WRONG) {
            locked = true;
            running = false;
            try {
                server.close();
            } catch (IOException quiet) {
                Quiet.log("FileDrop:lock", quiet);
            }
            changed();
        }
        return false;
    }

    private void upload(InputStream in, OutputStream out, String givenPin, String rawName, long length) throws IOException {
        if (!pinOk(givenPin)) {
            send(out, 403, "application/json", "{\"ok\":false,\"why\":\"pin\"}".getBytes(StandardCharsets.UTF_8));
            return;
        }
        if (length < 0) {
            send(out, 411, "application/json", "{\"ok\":false}".getBytes(StandardCharsets.UTF_8));
            return;
        }
        Item item = new Item(safeName(rawName), length);
        items.add(0, item);
        changed();
        boolean ok = false;
        try (OutputStream file = open(item)) {
            byte[] buf = new byte[64 * 1024];
            long left = length;
            long lastShown = 0;
            while (left > 0) {
                int n = in.read(buf, 0, (int) Math.min(buf.length, left));
                if (n < 0) break;
                file.write(buf, 0, n);
                left -= n;
                item.got += n;
                if (item.got - lastShown > 512 * 1024) {
                    lastShown = item.got;
                    changed();
                }
            }
            ok = left == 0;
        } catch (Exception e) {
            Quiet.log("FileDrop:upload", e);
        }
        finish(item, ok);
        item.done = ok;
        item.failed = !ok;
        changed();
        send(out, ok ? 200 : 500, "application/json", ("{\"ok\":" + ok + "}").getBytes(StandardCharsets.UTF_8));
    }

    /** Android 10+: a pending Downloads entry (shown to other apps once complete); older: the Downloads folder. */
    private OutputStream open(Item item) throws IOException {
        if (Build.VERSION.SDK_INT >= 29) {
            ContentResolver cr = app.getContentResolver();
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.DISPLAY_NAME, item.name);
            v.put(MediaStore.MediaColumns.MIME_TYPE, mime(item.name));
            v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + FOLDER);
            v.put(MediaStore.MediaColumns.IS_PENDING, 1);
            item.uri = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
            if (item.uri == null) throw new IOException("no Downloads entry");
            OutputStream o = cr.openOutputStream(item.uri);
            if (o == null) throw new IOException("no stream");
            return o;
        }
        File dir = publicFolder(app);
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("no folder");
        item.file = unique(dir, item.name);
        return new FileOutputStream(item.file);
    }

    /** Android 9 and older: the shared Downloads with the storage permission, else the app's own Downloads. */
    static File publicFolder(Context c) {
        boolean shared = Build.VERSION.SDK_INT < 29 && c.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                == android.content.pm.PackageManager.PERMISSION_GRANTED;
        File base = shared ? Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                : c.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
        return new File(base == null ? c.getFilesDir() : base, FOLDER);
    }

    private void finish(Item item, boolean ok) {
        if (item.uri != null) {
            ContentResolver cr = app.getContentResolver();
            try {
                if (ok) {
                    ContentValues v = new ContentValues();
                    v.put(MediaStore.MediaColumns.IS_PENDING, 0);
                    cr.update(item.uri, v, null, null);
                } else {
                    cr.delete(item.uri, null, null);
                }
            } catch (Exception e) {
                Quiet.log("FileDrop:finish", e);
            }
        } else if (!ok && item.file != null && !item.file.delete()) {
            Quiet.log("FileDrop:finish", new IOException("left a part file"));
        }
    }

    static File unique(File dir, String name) {
        File f = new File(dir, name);
        int dot = name.lastIndexOf('.');
        String stem = dot > 0 ? name.substring(0, dot) : name;
        String ext = dot > 0 ? name.substring(dot) : "";
        for (int i = 2; f.exists(); i++) f = new File(dir, stem + " (" + i + ")" + ext);
        return f;
    }

    /** Pure: a file name with no folders and no characters a file system refuses; «ملف» when nothing is left. */
    static String safeName(String raw) {
        String n = raw == null ? "" : raw;
        int slash = Math.max(n.lastIndexOf('/'), n.lastIndexOf('\\'));
        if (slash >= 0) n = n.substring(slash + 1);
        n = n.replaceAll("[\\x00-\\x1F:*?\"<>|]", "_").trim();
        while (n.startsWith(".")) n = n.substring(1);
        if (n.length() > 120) {
            int dot = n.lastIndexOf('.');
            String ext = dot > 0 && n.length() - dot <= 10 ? n.substring(dot) : "";
            n = n.substring(0, 120 - ext.length()) + ext;
        }
        return n.isEmpty() ? "ملف" : n;
    }

    static String mime(String name) {
        int dot = name.lastIndexOf('.');
        String ext = dot >= 0 ? name.substring(dot + 1).toLowerCase(Locale.ROOT) : "";
        if ("apk".equals(ext)) return "application/vnd.android.package-archive";
        String m = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
        return m == null ? "application/octet-stream" : m;
    }

    /** Pure: one parameter of a query string, decoded (null when absent). */
    static String param(String query, String key) {
        for (String kv : query.split("&")) {
            int eq = kv.indexOf('=');
            String k = eq >= 0 ? kv.substring(0, eq) : kv;
            if (k.equals(key)) {
                try {
                    return URLDecoder.decode(eq >= 0 ? kv.substring(eq + 1) : "", "UTF-8");
                } catch (Exception e) {
                    return null;
                }
            }
        }
        return null;
    }

    private static String line(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        int c;
        while ((c = in.read()) >= 0) {
            if (c == '\n') break;
            if (c != '\r') b.write(c);
            if (b.size() > 8192) throw new IOException("header too long");
        }
        if (c < 0 && b.size() == 0) return null;
        return b.toString("UTF-8");
    }

    private static void send(OutputStream out, int code, String type, byte[] body) throws IOException {
        String head = "HTTP/1.1 " + code + " " + (code == 200 ? "OK" : "Error") + "\r\n"
                + "Content-Type: " + type + "\r\nContent-Length: " + body.length
                + "\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n";
        out.write(head.getBytes(StandardCharsets.UTF_8));
        out.write(body);
        out.flush();
    }

    /**
     * A received APK: Android's installer asks to confirm (and, the first time, to allow Sara Home to install apps);
     * the result comes to SaraOtaReceiver as {@link SaraOtaReceiver#ACTION_DROP}.
     */
    static void install(final Context context, final Item item) {
        android.widget.Toast.makeText(context, Lang.t("جارٍ التثبيت…"), android.widget.Toast.LENGTH_SHORT).show();
        Thread t = new Thread(() -> installNow(context.getApplicationContext(), item), "SaraFileDropInstall");
        t.start();
    }

    /** Off the screen's thread: a big app takes seconds to copy into the installer. */
    private static void installNow(final Context context, Item item) {
        android.content.pm.PackageInstaller.Session session = null;
        try {
            android.content.pm.PackageInstaller installer = context.getPackageManager().getPackageInstaller();
            android.content.pm.PackageInstaller.SessionParams params = new android.content.pm.PackageInstaller.SessionParams(
                    android.content.pm.PackageInstaller.SessionParams.MODE_FULL_INSTALL);
            params.setSize(item.size);
            int id = installer.createSession(params);
            session = installer.openSession(id);
            try (InputStream in = item.uri != null ? context.getContentResolver().openInputStream(item.uri)
                    : new java.io.FileInputStream(item.file);
                 OutputStream out = session.openWrite("base.apk", 0, item.size)) {
                if (in == null) throw new IOException("no stream");
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                session.fsync(out);
            }
            android.content.Intent status = new android.content.Intent(context, SaraOtaReceiver.class)
                    .setAction(SaraOtaReceiver.ACTION_DROP);
            int flags = android.app.PendingIntent.FLAG_UPDATE_CURRENT
                    | (Build.VERSION.SDK_INT >= 31 ? android.app.PendingIntent.FLAG_MUTABLE : 0);
            session.commit(android.app.PendingIntent.getBroadcast(context, id, status, flags).getIntentSender());
        } catch (Exception e) {
            Quiet.log("FileDrop:install", e);
            if (session != null) {
                try {
                    session.abandon();
                } catch (Exception quiet) {
                    Quiet.log("FileDrop:abandon", quiet);
                }
            }
            new Handler(Looper.getMainLooper()).post(() -> android.widget.Toast.makeText(context, Lang.t("تعذر بدء التثبيت"),
                    android.widget.Toast.LENGTH_LONG).show());
        } finally {
            if (session != null) session.close();
        }
    }

    /** Opens a received picture, video or document with the app Android chooses (Android 10+: the Downloads entry). */
    static void open(Context context, Item item) {
        try {
            Uri uri = item.uri;
            if (uri == null) {
                android.widget.Toast.makeText(context, Lang.t("الملف في مجلد التنزيلات: ") + item.name,
                        android.widget.Toast.LENGTH_LONG).show();
                return;
            }
            android.content.Intent view = new android.content.Intent(android.content.Intent.ACTION_VIEW)
                    .setDataAndType(uri, mime(item.name))
                    .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION | android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(view);
        } catch (Exception e) {
            Quiet.log("FileDrop:open", e);
            android.widget.Toast.makeText(context, Lang.t("لا يوجد تطبيق يفتح هذا الملف؛ تجده في التنزيلات"),
                    android.widget.Toast.LENGTH_LONG).show();
        }
    }

    /** The phone's page: Arabic, right to left, the code first, then the files with their progress. */
    static String page() {
        return "<!doctype html><html lang=ar dir=rtl><head><meta charset=utf-8>"
                + "<meta name=viewport content='width=device-width,initial-scale=1'><title>سارة هوم</title><style>"
                + "body{font-family:system-ui,-apple-system,sans-serif;background:#0f1626;color:#f5f7ff;margin:0;padding:22px}"
                + "h1{font-size:22px;color:#ffd27a;margin:0 0 6px}p{color:#aab3c5;font-size:15px;line-height:1.7;margin:0 0 14px}"
                + "input#pin{direction:ltr;font-size:30px;letter-spacing:12px;text-align:center;width:100%;box-sizing:border-box;"
                + "border:0;border-radius:14px;padding:12px;margin:4px 0 14px}"
                + "label.b,button{display:block;width:100%;box-sizing:border-box;background:#1a73e8;color:#fff;border:0;"
                + "border-radius:14px;padding:16px;font-size:18px;text-align:center}"
                + "label.b.off{background:#3a4258;color:#8a93a8}input[type=file]{display:none}"
                + ".f{background:#1a2338;border-radius:12px;padding:10px 12px;margin-top:10px;font-size:14px}"
                + ".bar{height:6px;background:#2c3650;border-radius:4px;margin-top:8px;overflow:hidden}"
                + ".bar b{display:block;height:100%;width:0;background:#4f9bff}.ok{color:#81c995}.no{color:#f28b82}"
                + "</style></head><body><h1>📺 أرسل إلى سارة هوم</h1>"
                + "<p>اكتب الرمز الظاهر على التلفاز، ثم اختر الصور أو الفيديو أو أي ملف.</p>"
                + "<input id=pin inputmode=numeric maxlength=4 autocomplete=off placeholder='····'>"
                + "<p id=hint></p><label class='b off' id=pick for=files>اختر الملفات</label><input type=file id=files multiple>"
                + "<div id=list></div><script>"
                + "var pin=document.getElementById('pin'),pick=document.getElementById('pick'),files=document.getElementById('files'),"
                + "list=document.getElementById('list');"
                + "var good=false,hint=document.getElementById('hint');"
                + "pin.oninput=function(){good=false;pick.className='b off';hint.textContent='';if(pin.value.length!=4)return;"
                + "var c=new XMLHttpRequest();c.open('POST','/check?pin='+encodeURIComponent(pin.value));"
                + "c.onload=function(){good=c.status==200;pick.className=good?'b':'b off';"
                + "hint.className=good?'ok':'no';hint.textContent=good?'✓ الرمز صحيح':'الرمز غير صحيح';};c.send();};"
                + "pick.onclick=function(e){if(!good){e.preventDefault();pin.focus();}};"
                + "files.onchange=function(){var q=[].slice.call(files.files);files.value='';next(q);};"
                + "function mb(n){return (n/1048576).toFixed(1)+' MB';}"
                + "function next(q){if(!q.length)return;var f=q.shift(),row=document.createElement('div');row.className='f';"
                + "row.innerHTML='<div></div><div class=bar><b></b></div><div class=s></div>';row.firstChild.textContent=f.name;"
                + "list.insertBefore(row,list.firstChild);var bar=row.querySelector('b'),st=row.querySelector('.s');"
                + "var x=new XMLHttpRequest();x.open('POST','/up?pin='+encodeURIComponent(pin.value)+'&name='+encodeURIComponent(f.name));"
                + "x.upload.onprogress=function(e){if(e.lengthComputable){bar.style.width=(100*e.loaded/e.total)+'%';"
                + "st.textContent='\\u2066'+mb(e.loaded)+' / '+mb(e.total)+'\\u2069';}};"
                + "x.onload=function(){if(x.status==200){bar.style.width='100%';st.className='s ok';st.textContent='✓ وصل إلى التلفاز';}"
                + "else{st.className='s no';st.textContent=x.status==403?'الرمز غير صحيح':'لم يكتمل الإرسال';}next(q);};"
                + "x.onerror=function(){st.className='s no';st.textContent='انقطع الاتصال بالتلفاز';next(q);};x.send(f);}"
                + "</script></body></html>";
    }
}
