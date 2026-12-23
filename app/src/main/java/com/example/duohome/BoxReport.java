package com.example.duohome;

import android.os.Build;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * 5.6.0-car: «تقرير عن حالة العلبة»: one text file with what tells why a box is slow or stops: its memory, its heat, what
 * works hardest, and the errors Android wrote down. Made only when asked for, kept on the box, and sent only by the
 * driver's hand. Addresses, places, networks' names and the box's own numbers are taken out before it is written.
 */
final class BoxReport {
    private static final String[][] PARTS = {
            {"النظام", "getprop ro.product.manufacturer; getprop ro.product.model; getprop ro.board.platform; getprop ro.build.version.release; getprop ro.build.display.id; getprop ro.build.type; uname -r; uptime"},
            {"الشاشة", "wm size; wm density; settings get global window_animation_scale; settings get global animator_duration_scale; cmd uimode night"},
            {"الذاكرة", "cat /proc/meminfo | head -20; cat /proc/swaps; getprop dalvik.vm.heapgrowthlimit; getprop ro.config.low_ram"},
            {"ما يستعمل الذاكرة", "dumpsys -t 20 meminfo | head -70"},
            {"ما يستعمل المعالج", "top -b -n 1 -m 25; cat /proc/loadavg"},
            {"التخزين", "df -h /data /system /sdcard"},
            {"الحرارة", "dumpsys thermalservice | head -60"},
            {"التطبيقات المتوقفة", "pm list packages -d"},
            {"تطبيقات العلبة", "pm list packages -s | sort"},
            {"التطبيقات المثبّتة", "pm list packages -3 | sort"},
            {"توقف التطبيقات وتجمّدها", "dumpsys dropbox | grep -E 'crash|anr|wtf|lowmem|watchdog|tombstone' | tail -40"},
            {"آخر الأعطال", "logcat -b crash -d -t 200"},
            {"آخر الأخطاء", "logcat -b main,system -d -t 400 '*:E'"},
    };

    private BoxReport() {
    }

    /** {@code done} gets the file, or null when the box could not be reached. */
    static void make(BoxLink box, Consumer<File> done) {
        box.run(b -> {
            StringBuilder s = new StringBuilder("تقرير حالة العلبة — سارة هوم ").append(HomeActivity.VERSION_NAME)
                    .append("\n").append(new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(new Date()))
                    .append(" · Android ").append(Build.VERSION.RELEASE).append("\n");
            for (String[] p : PARTS) {
                s.append("\n===== ").append(p[0]).append(" =====\n");
                try {
                    s.append(b.sh(p[1], 30000).out);
                } catch (java.net.SocketTimeoutException slow) {
                    s.append("(لم يُجب خلال 30 ثانية)\n");
                }
            }
            File f = new File(box.app.getCacheDir(), "sara-box-report.txt");
            try (FileOutputStream out = new FileOutputStream(f)) {
                out.write(clean(s.toString()).getBytes(StandardCharsets.UTF_8));
            }
            return f;
        }, done);
    }

    /** Without what names a person, a network or this very box. */
    static String clean(String s) {
        return s.replaceAll("[\\w.+-]+@[\\w-]+\\.[\\w.]+", "[بريد]")
                .replaceAll("(?i)\\b(?:[0-9a-f]{2}:){5}[0-9a-f]{2}\\b", "[عنوان جهاز]")
                .replaceAll("\\b\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\b", "[عنوان شبكة]")
                .replaceAll("(?i)\\b(?:fe80|f[cd][0-9a-f]{2}|2[0-9a-f]{3})::?[0-9a-f:]*:[0-9a-f]{1,4}\\b", "[عنوان شبكة]")
                .replaceAll("-?\\b\\d{1,3}\\.\\d{5,}\\b", "[موقع]")
                .replaceAll("(?i)((?:ssid|bssid|serial|imei|imsi|android_id|token|password|passwd)\\w*\\s*[=:]\\s*)(\"[^\"]*\"|\\S+)", "$1[محذوف]")
                .replaceAll("\\+?\\b\\d{9,15}\\b", "[رقم]");
    }
}
