package com.example.duohome;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.View;
import android.webkit.MimeTypeMap;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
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
 * 4.10.1-car: «استقبال الملفات». A wireless drop that needs no app on the phone (iPhone or Android): the car
 * listens on its own network address while this page is open and shows a QR code; the phone scans it, opens a
 * small page in its browser, picks files, and they arrive in «التنزيلات/SaraHome» on the box.
 * The phone and the car must be on the same network: the car on the phone's hotspot, or both on one Wi-Fi.
 * The address carries a random key made anew each time the page opens, and the listener stops when it closes,
 * so no one else on the network can send to the car.
 */
final class FileDrop {
    private static final int PORT = 8765;
    private static final String FOLDER = "SaraHome";

    private final CarHome tv;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private FrameLayout page;
    private LinearLayout list;
    private TextView status, address;
    private ImageView qr;
    private volatile ServerSocket server;
    private ExecutorService pool;
    private String key;
    /** 5.6.0-car: a file of the box offered to the phone (the box's report), or null. */
    private File offered;
    private final List<Received> received = new ArrayList<>();

    private static final class Received {
        final String name;
        final long size;
        final Uri uri;
        final String mime;

        Received(String name, long size, Uri uri, String mime) {
            this.name = name;
            this.size = size;
            this.uri = uri;
            this.mime = mime;
        }
    }

    FileDrop(CarHome tv) {
        this.tv = tv;
    }

    private int px(float v) {
        int w = tv.view.getWidth(), h = tv.view.getHeight();
        float u = w > 0 && h > 0 ? Math.min(w / 1280f, h / 720f) : 1f;
        return Math.round(v * u);
    }

    private boolean light() {
        return tv.theme.light;
    }

    private int ink() {
        return light() ? 0xFF1B1915 : 0xFFF4F1EA;
    }

    private int sub() {
        return light() ? 0xFF6C665B : 0xFF9AA6BD;
    }

    private int gold() {
        return light() ? 0xFF8A5A2E : 0xFFF2C46D;
    }

    boolean showing() {
        return page != null;
    }

    // ---------------------------------------------------------------- the page

    void open() {
        if (page != null) close();
        page = new FrameLayout(tv.home);
        page.setBackgroundColor(light() ? 0xFFF4EFE6 : 0xFF0A0F1A);
        page.setClickable(true);
        page.setLayoutDirection(L10n.dir());
        LinearLayout col = new LinearLayout(tv.home);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(px(28), px(20), px(28), px(20));

        LinearLayout head = new LinearLayout(tv.home);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(label(L10n.t("استقبال الملفات"), 30, ink(), true, Gravity.START), new LinearLayout.LayoutParams(0, -2, 1f));
        head.addView(pill(L10n.t("إغلاق"), false, v -> close()), new LinearLayout.LayoutParams(-2, px(52)));
        col.addView(head, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout main = new LinearLayout(tv.home);
        main.setPadding(0, px(16), 0, 0);

        // The code side.
        LinearLayout left = new LinearLayout(tv.home);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setGravity(Gravity.CENTER_HORIZONTAL);
        left.setPadding(px(20), px(18), px(20), px(18));
        left.setBackground(card());
        qr = new ImageView(tv.home);
        qr.setScaleType(ImageView.ScaleType.FIT_CENTER);
        GradientDrawable qbg = new GradientDrawable();
        qbg.setColor(0xFFFFFFFF);
        qbg.setCornerRadius(px(18));
        qr.setBackground(qbg);
        qr.setPadding(px(8), px(8), px(8), px(8));
        qr.setClipToOutline(true);
        left.addView(qr, new LinearLayout.LayoutParams(px(290), px(290)));
        address = label("", 17, gold(), true, Gravity.CENTER);
        address.setTextDirection(View.TEXT_DIRECTION_LTR);
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(-1, -2);
        al.topMargin = px(12);
        left.addView(address, al);
        status = label("", 15, sub(), false, Gravity.CENTER);
        LinearLayout.LayoutParams stl = new LinearLayout.LayoutParams(-1, -2);
        stl.topMargin = px(6);
        left.addView(status, stl);
        main.addView(left, new LinearLayout.LayoutParams(px(400), -1));

        // The steps and what came.
        LinearLayout right = new LinearLayout(tv.home);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setPadding(px(22), px(18), px(22), px(16));
        right.setBackground(card());
        right.addView(label(L10n.t("من جوالك، بلا تطبيق:"), 20, gold(), true, Gravity.START));
        String[] steps = {
                L10n.t("1. وصّل السيارة بنقطة اتصال جوالك، أو بنفس الواي فاي"),
                L10n.t("2. صوّر الرمز بكاميرا الجوال وافتح الرابط"),
                L10n.t("3. اختر الصور أو الأغاني أو الملفات واضغط «أرسل»"),
        };
        for (String s : steps) {
            TextView t = label(L10n.local(s), 17, ink(), false, Gravity.START);
            t.setPadding(0, px(8), 0, 0);
            right.addView(t);
        }
        TextView inbox = label(L10n.t("وصل إلى السيارة"), 18, gold(), true, Gravity.START);
        inbox.setPadding(0, px(18), 0, px(4));
        right.addView(inbox);
        ScrollView scroll = new ScrollView(tv.home);
        list = new LinearLayout(tv.home);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list, new FrameLayout.LayoutParams(-1, -2));
        right.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        LinearLayout.LayoutParams ril = new LinearLayout.LayoutParams(0, -1, 1f);
        ril.setMarginStart(px(16));
        main.addView(right, ril);
        col.addView(main, new LinearLayout.LayoutParams(-1, 0, 1f));

        page.addView(col, new FrameLayout.LayoutParams(-1, -1));
        tv.view.addView(page, new FrameLayout.LayoutParams(-1, -1));
        SaraMotion.openFrom(page);
        page.setElevation(px(20));
        fillList();
        start();
    }

    /** 5.6.0-car: the page opened to give the phone one file: its page then starts with a download button. */
    void give(File f) {
        open();
        offered = f;
    }

    void close() {
        stop();
        offered = null;
        if (page == null) return;
        tv.view.removeView(page);
        page = null;
        list = null;
    }

    private void showAddress() {
        if (page == null) return;
        String ip = ownAddress();
        ServerSocket s = server;
        if (ip == null || s == null) {
            qr.setImageDrawable(null);
            address.setText("");
            status.setText(L10n.t("السيارة غير متصلة بشبكة: شغّل نقطة الاتصال في جوالك ووصّل السيارة بها"));
            handler.postDelayed(this::showAddress, 3000L); // waits for the network, then shows the code
            return;
        }
        String url = "http://" + ip + ":" + s.getLocalPort() + "/" + key;
        Bitmap b = QrCode.bitmap(url, px(274));
        qr.setImageBitmap(b);
        address.setText(url);
        status.setText(L10n.t(offered != null ? "صوّر الرمز، ثم اضغط «نزّل التقرير» في جوالك" : "جاهز للاستقبال · يتوقف عند إغلاق الصفحة"));
    }

    private void fillList() {
        if (list == null) return;
        list.removeAllViews();
        if (received.isEmpty()) {
            list.addView(label(L10n.t("لا شيء بعد"), 16, sub(), false, Gravity.START));
            return;
        }
        for (int i = received.size() - 1; i >= 0; i--) {
            final Received r = received.get(i);
            LinearLayout row = new LinearLayout(tv.home);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, px(6), 0, px(6));
            TextView name = label(icon(r.mime) + "  " + r.name, 17, ink(), true, Gravity.START);
            name.setSingleLine(true);
            name.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
            row.addView(name, new LinearLayout.LayoutParams(0, -2, 1f));
            TextView size = label(L10n.local(RamCleaner.size(r.size)), 15, sub(), false, Gravity.END);
            size.setPadding(px(12), 0, px(12), 0);
            row.addView(size);
            if (r.uri != null) row.addView(pill(L10n.t("افتح"), true, v -> openFile(r)), new LinearLayout.LayoutParams(-2, px(46)));
            list.addView(row, new LinearLayout.LayoutParams(-1, -2));
        }
    }

    private static String icon(String mime) {
        if (mime == null) return "📄";
        if (mime.startsWith("image/")) return "🖼";
        if (mime.startsWith("audio/")) return "🎵";
        if (mime.startsWith("video/")) return "🎬";
        if (mime.equals("application/vnd.android.package-archive")) return "📦";
        return "📄";
    }

    private void openFile(Received r) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW).setDataAndType(r.uri, r.mime == null ? "*/*" : r.mime)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            tv.home.startActivity(i);
        } catch (Exception e) {
            L10n.toast(tv.home, L10n.t("لا يوجد في العلبة تطبيق يفتح هذا الملف؛ تجده في التنزيلات/SaraHome"),
                    android.widget.Toast.LENGTH_LONG).show();
        }
    }

    // ---------------------------------------------------------------- the listener

    private void start() {
        stop();
        byte[] k = new byte[6];
        new SecureRandom().nextBytes(k);
        StringBuilder sb = new StringBuilder();
        for (byte b : k) sb.append(String.format(Locale.US, "%02x", b & 0xFF));
        key = sb.toString();
        pool = Executors.newFixedThreadPool(3);
        final ExecutorService p = pool;
        new Thread(() -> {
            ServerSocket s;
            try {
                try {
                    s = new ServerSocket(PORT);
                } catch (Exception busy) {
                    s = new ServerSocket(0);
                }
            } catch (Exception e) {
                handler.post(() -> {
                    if (status != null) status.setText(L10n.t("تعذّر تشغيل الاستقبال"));
                });
                return;
            }
            server = s;
            handler.post(this::showAddress);
            while (!s.isClosed()) {
                try {
                    final Socket c = s.accept();
                    p.execute(() -> serve(c));
                } catch (Exception e) {
                    break;
                }
            }
        }, "FileDrop").start();
    }

    private void stop() {
        handler.removeCallbacksAndMessages(null);
        ServerSocket s = server;
        server = null;
        if (s != null) try { s.close(); } catch (Exception ignored) { }
        if (pool != null) pool.shutdownNow();
        pool = null;
    }

    private void serve(Socket c) {
        try {
            c.setSoTimeout(30000);
            InputStream in = c.getInputStream();
            OutputStream out = c.getOutputStream();
            String line = readLine(in);
            if (line == null) return;
            String[] parts = line.split(" ");
            if (parts.length < 2) return;
            String method = parts[0], target = parts[1];
            long length = -1;
            String h;
            while ((h = readLine(in)) != null && !h.isEmpty()) {
                int colon = h.indexOf(':');
                if (colon > 0 && h.substring(0, colon).trim().equalsIgnoreCase("content-length")) {
                    try { length = Long.parseLong(h.substring(colon + 1).trim()); } catch (Exception ignored) { }
                }
            }
            String path = target, query = "";
            int q = target.indexOf('?');
            if (q >= 0) {
                path = target.substring(0, q);
                query = target.substring(q + 1);
            }
            String k = key;
            if ("GET".equals(method) && path.equals("/" + k)) {
                send(out, "200 OK", "text/html; charset=utf-8", phonePage().getBytes(StandardCharsets.UTF_8));
            } else if ("GET".equals(method) && path.equals("/" + k + "/report") && offered != null) {
                out.write("HTTP/1.1 200 OK\r\nContent-Type: text/plain; charset=utf-8\r\nContent-Disposition: attachment; filename=\"".getBytes(StandardCharsets.US_ASCII));
                out.write((offered.getName() + "\"\r\nContent-Length: " + offered.length() + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                java.nio.file.Files.copy(offered.toPath(), out);
                out.flush();
            } else if ("POST".equals(method) && path.equals("/" + k + "/up") && length >= 0) {
                String name = "file";
                for (String kv : query.split("&")) {
                    if (kv.startsWith("name=")) name = URLDecoder.decode(kv.substring(5), "UTF-8");
                }
                boolean ok = save(clean(name), in, length);
                send(out, ok ? "200 OK" : "500 Error", "text/plain; charset=utf-8", (ok ? "ok" : "error").getBytes(StandardCharsets.UTF_8));
            } else {
                send(out, "404 Not Found", "text/plain; charset=utf-8", "not found".getBytes(StandardCharsets.UTF_8));
            }
        } catch (Exception ignored) {
        } finally {
            try { c.close(); } catch (Exception ignored) { }
        }
    }

    private static String readLine(InputStream in) throws java.io.IOException {
        StringBuilder sb = new StringBuilder();
        int b, n = 0;
        while ((b = in.read()) != -1) {
            if (b == '\n') return sb.toString();
            if (b != '\r') sb.append((char) b);
            if (++n > 8192) return null;
        }
        return sb.length() == 0 ? null : sb.toString();
    }

    private static void send(OutputStream out, String code, String type, byte[] body) throws java.io.IOException {
        String head = "HTTP/1.1 " + code + "\r\nContent-Type: " + type + "\r\nContent-Length: " + body.length
                + "\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n";
        out.write(head.getBytes(StandardCharsets.US_ASCII));
        out.write(body);
        out.flush();
    }

    /** Only the name itself: no folders, no hidden files, no control characters. */
    private static String clean(String name) {
        String n = name.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").trim();
        while (n.startsWith(".")) n = n.substring(1);
        if (n.isEmpty()) n = "file";
        return n.length() > 120 ? n.substring(n.length() - 120) : n;
    }

    private static String mimeOf(String name) {
        int dot = name.lastIndexOf('.');
        if (dot < 0) return "application/octet-stream";
        String ext = name.substring(dot + 1).toLowerCase(Locale.US);
        if (ext.equals("apk")) return "application/vnd.android.package-archive";
        String m = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
        return m == null ? "application/octet-stream" : m;
    }

    private boolean save(final String name, InputStream in, long length) {
        final String mime = mimeOf(name);
        Uri uri = null;
        OutputStream os = null;
        ContentResolver cr = tv.home.getContentResolver();
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues v = new ContentValues();
                v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                v.put(MediaStore.MediaColumns.MIME_TYPE, mime);
                v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + FOLDER);
                v.put(MediaStore.MediaColumns.IS_PENDING, 1);
                uri = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                if (uri == null) return false;
                os = cr.openOutputStream(uri);
            } else {
                File dir = new File(tv.home.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), FOLDER);
                if (!dir.isDirectory() && !dir.mkdirs()) return false;
                os = new FileOutputStream(new File(dir, name));
            }
            if (os == null) return false;
            os = new BufferedOutputStream(os, 64 * 1024);
            byte[] buf = new byte[64 * 1024];
            long left = length, done = 0, shown = 0;
            while (left > 0) {
                int n = in.read(buf, 0, (int) Math.min(buf.length, left));
                if (n < 0) throw new java.io.EOFException();
                os.write(buf, 0, n);
                left -= n;
                done += n;
                if (done - shown > 512 * 1024 || left == 0) {
                    shown = done;
                    final int pct = length > 0 ? (int) (done * 100 / length) : 100;
                    handler.post(() -> {
                        if (status != null) status.setText(L10n.local(L10n.t("يستقبل: ") + name + " · " + pct + "%"));
                    });
                }
            }
            os.close();
            os = null;
            if (uri != null) {
                ContentValues done2 = new ContentValues();
                done2.put(MediaStore.MediaColumns.IS_PENDING, 0);
                cr.update(uri, done2, null, null);
            }
            final Received r = new Received(name, length, uri, mime);
            handler.post(() -> {
                received.add(r);
                fillList();
                if (status != null) status.setText(L10n.t("وصل ✓ ") + name);
            });
            return true;
        } catch (Exception e) {
            if (os != null) try { os.close(); } catch (Exception ignored) { }
            if (uri != null) try { cr.delete(uri, null, null); } catch (Exception ignored) { }
            return false;
        }
    }

    /** Keeps a copy of a file in «التنزيلات/SaraHome» and gives its address for other apps; null where that fails. */
    static Uri keep(android.content.Context c, File f, String mime) {
        if (Build.VERSION.SDK_INT < 29) return null;
        ContentResolver cr = c.getContentResolver();
        try {
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.DISPLAY_NAME, f.getName());
            v.put(MediaStore.MediaColumns.MIME_TYPE, mime);
            v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + FOLDER);
            Uri uri = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
            if (uri == null) return null;
            try (OutputStream os = cr.openOutputStream(uri)) {
                java.nio.file.Files.copy(f.toPath(), os);
            }
            return uri;
        } catch (Exception e) {
            return null;
        }
    }

    /** The car's IPv4 address on Wi-Fi or on a hotspot (wlan first). */
    private static String ownAddress() {
        String best = null;
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                String n = ni.getName() == null ? "" : ni.getName();
                for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                    if (!(a instanceof Inet4Address) || !a.isSiteLocalAddress()) continue;
                    if (n.startsWith("wlan") || n.startsWith("ap") || n.startsWith("swlan")) return a.getHostAddress();
                    if (best == null && !n.startsWith("rmnet") && !n.startsWith("ccmni")) best = a.getHostAddress();
                }
            }
        } catch (Exception ignored) {
        }
        return best;
    }

    // ---------------------------------------------------------------- the phone's page

    private String phonePage() {
        return "<!doctype html><html lang=ar dir=rtl><head><meta charset=utf-8>"
                + "<meta name=viewport content='width=device-width,initial-scale=1'><title>سارة هوم</title><style>"
                + "body{margin:0;font-family:system-ui,-apple-system,'Segoe UI',Tahoma,sans-serif;background:#0A0F1A;color:#F4F1EA;"
                + "display:flex;min-height:100vh;align-items:center;justify-content:center}"
                + ".c{width:min(92vw,440px);padding:28px 22px;border-radius:26px;background:#141B2B;box-shadow:0 20px 60px #0008}"
                + "h1{margin:0 0 4px;font-size:24px}h1 b{color:#F2C46D}p{margin:0 0 20px;color:#9AA6BD;font-size:15px}"
                + "label{display:block;padding:34px 12px;border:2px dashed #F2C46D66;border-radius:20px;text-align:center;font-size:18px;cursor:pointer}"
                + "input{display:none}button{margin-top:16px;width:100%;padding:16px;border:0;border-radius:999px;background:#F2C46D;"
                + "color:#1A1408;font-size:18px;font-weight:700}button:disabled{opacity:.45}"
                + ".f{display:flex;justify-content:space-between;gap:10px;padding:10px 2px;border-bottom:1px solid #ffffff12;font-size:15px}"
                + ".f span:first-child{overflow:hidden;text-overflow:ellipsis;white-space:nowrap}.ok{color:#7BD88F}.er{color:#FF8A80}"
                + "</style></head><body><div class=c><h1>أرسل إلى <b>سارة هوم</b></h1><p>اختر ما تريد وسيصل إلى السيارة مباشرة</p>"
                + (offered == null ? "" : "<a href='" + key + "/report' download style='display:block;margin:0 0 16px;padding:16px;"
                + "border-radius:999px;background:#22C55E;color:#052E16;text-align:center;font-weight:700;font-size:18px;"
                + "text-decoration:none'>⬇ نزّل تقرير العلبة</a>")
                + "<label for=i>📁 اختر الملفات</label><input id=i type=file multiple><div id=l></div>"
                + "<button id=b disabled>أرسل</button></div><script>"
                + "var i=document.getElementById('i'),l=document.getElementById('l'),b=document.getElementById('b'),rows=[];"
                + "i.onchange=function(){l.innerHTML='';rows=[];for(var k=0;k<i.files.length;k++){var d=document.createElement('div');"
                + "d.className='f';d.innerHTML='<span></span><span>—</span>';d.firstChild.textContent=i.files[k].name;l.appendChild(d);rows.push(d)}"
                + "b.disabled=!i.files.length};"
                + "function up(k){if(k>=i.files.length){b.disabled=false;b.textContent='أرسل المزيد';return}"
                + "var f=i.files[k],s=rows[k].lastChild,x=new XMLHttpRequest();"
                + "x.open('POST',location.pathname+'/up?name='+encodeURIComponent(f.name));"
                + "x.upload.onprogress=function(e){if(e.lengthComputable)s.textContent=Math.round(e.loaded*100/e.total)+'%'};"
                + "x.onload=function(){s.textContent=x.status==200?'✓':'✗';s.className=x.status==200?'ok':'er';up(k+1)};"
                + "x.onerror=function(){s.textContent='✗';s.className='er';up(k+1)};x.send(f)}"
                + "b.onclick=function(){b.disabled=true;b.textContent='جارٍ الإرسال…';up(0)};"
                + "</script></body></html>";
    }

    // ---------------------------------------------------------------- views

    private GradientDrawable card() {
        GradientDrawable g = new GradientDrawable();
        g.setColor(light() ? 0xB3FFFFFF : 0x14FFFFFF);
        g.setCornerRadius(px(24));
        return g;
    }

    private TextView label(String s, float size, int color, boolean bold, int gravity) {
        TextView t = new TextView(tv.home);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, px(size));
        t.setTypeface(Fonts.of(bold ? 700 : 400));
        t.setGravity(gravity);
        return t;
    }

    private TextView pill(String s, boolean primary, View.OnClickListener click) {
        TextView t = label(s, 17, primary ? (light() ? 0xFFFFFFFF : 0xFF1A1408) : ink(), true, Gravity.CENTER);
        t.setPadding(px(20), 0, px(20), 0);
        GradientDrawable g = new GradientDrawable();
        g.setColor(primary ? gold() : (light() ? 0x14000000 : 0x1AFFFFFF));
        g.setCornerRadius(px(999));
        t.setBackground(g);
        t.setClickable(true);
        t.setOnClickListener(click);
        CarUi.pressable(t, px(999));
        return t;
    }
}
