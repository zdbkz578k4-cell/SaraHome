package com.example.duohome;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.RemoteInput;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * 5.6.0-car: «رمز الربط»: Android shows its six digits in its settings and forgets them the moment that page is left, so
 * they are typed over it: in a small window with large keys, or, where the box does not let windows over its settings,
 * in a notification. Both wait together; the first answer links. The window tells which row of the settings is next.
 */
final class BoxPad {
    private static final String CHANNEL = "box_link";
    private static final int NOTE = 7311;
    private static final String CODE = "code";
    static final String ACTION = "com.example.duohome.BOX_CODE";

    private static BoxPad open;

    private final Context app;
    private final BoxLink box;
    private final WindowManager wm;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final BoxFinder finder;
    private final TextView[] cells = new TextView[6];
    private WindowManager.LayoutParams at;
    private LinearLayout pad;
    private TextView say;
    private String typed = "";
    private int port;
    private boolean busy;
    private long since;

    private BoxPad(Context c) {
        app = c.getApplicationContext();
        box = BoxLink.get(c);
        wm = (WindowManager) app.getSystemService(Context.WINDOW_SERVICE);
        finder = new BoxFinder(app, BoxFinder.PAIRING, p -> {
            boolean first = port == 0 && p > 0;
            port = p;
            guide();
            if (first && !busy) notice(null); // the digits are on the screen now: the notification shows itself again
        });
    }

    /** Shows the window (where Android allows it) and the notification, and listens for Android's pairing page. */
    static void show(Context c) {
        close();
        open = new BoxPad(c);
        open.start();
    }

    static void close() {
        if (open != null) open.stop();
        open = null;
    }

    static boolean mayNotify(Context c) {
        return ((NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).areNotificationsEnabled();
    }

    private void start() {
        since = System.currentTimeMillis();
        finder.start();
        if (Settings.canDrawOverlays(app)) build();
        notice(null);
        guide();
        main.postDelayed(watch, 1000);
    }

    private void stop() {
        finder.stop();
        main.removeCallbacksAndMessages(null);
        if (pad != null) {
            try {
                wm.removeView(pad);
            } catch (Exception ignored) {
            }
        }
        pad = null;
        notes().cancel(NOTE);
    }

    /** The guidance follows the settings; ten minutes with nothing typed and the window goes by itself. */
    private final Runnable watch = new Runnable() {
        @Override
        public void run() {
            if (System.currentTimeMillis() - since > 600000L) {
                close();
                return;
            }
            guide();
            main.postDelayed(this, 1000);
        }
    };

    private void guide() {
        if (busy || say == null || !typed.isEmpty()) return;
        say(port > 0 ? L10n.t("اكتب الأرقام الستة، ويبدأ الربط وحده.")
                : box.wirelessOn() ? L10n.t("افتح «تصحيح الأخطاء اللاسلكي»، ثم «إقران الجهاز باستخدام رمز الإقران»")
                : L10n.t("شغّل «تصحيح الأخطاء اللاسلكي» والعلبة على واي فاي، وعلّم خانة «دائمًا»"), 0xFFBFDDE9);
    }

    private void say(String text, int color) {
        if (say == null) return;
        say.setText(text);
        say.setTextColor(color);
    }

    // ---------------------------------------------------------------- typing

    private void key(int digit) {
        if (busy) return;
        since = System.currentTimeMillis();
        if (digit < 0) typed = typed.isEmpty() ? "" : typed.substring(0, typed.length() - 1);
        else if (typed.length() < 6) typed += digit;
        cells();
        guide();
        if (typed.length() == 6) link(typed);
    }

    private void cells() {
        for (int i = 0; i < 6; i++) {
            if (cells[i] == null) return;
            cells[i].setText(i < typed.length() ? typed.substring(i, i + 1) : "");
            GradientDrawable g = PageKit.round(0x9E061E2F, px(15));
            if (i == typed.length() && !busy) g.setStroke(px(2), 0xFF818CF8);
            cells[i].setBackground(g);
        }
    }

    private void link(String code) {
        if (busy) return;
        busy = true;
        say(L10n.t("جارٍ الربط…"), 0xFFC7D2FE);
        box.pair(code, port, answer -> {
            busy = false;
            typed = "";
            cells();
            if (answer == BoxLink.OK) {
                say(L10n.t("تم الربط ✓"), 0xFF86EFAC);
                linked();
                boolean returns = Settings.canDrawOverlays(app); // only then may it bring Sara Home to the front
                L10n.toast(app, L10n.t(returns ? "تم الربط ✓" : "تم الربط ✓ ارجع إلى سارة هوم"), Toast.LENGTH_LONG).show();
                main.postDelayed(() -> {
                    close();
                    back();
                }, 900);
                return;
            }
            String why = L10n.t(answer == BoxLink.WRONG_CODE ? "الرمز غير صحيح. اكتب الرمز الظاهر الآن في الإعدادات."
                    : "لم يظهر رمز الإقران. اترك صفحته مفتوحة وأعد كتابته.");
            say(why, 0xFFFDA4AF);
            notice(why);
            main.removeCallbacks(watch);
            main.postDelayed(watch, 6000); // the reason stays long enough to be read
        });
    }

    /** Back to Sara Home's page (Android allows it because of the window). */
    private void back() {
        try {
            app.startActivity(new Intent(app, HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception ignored) {
        }
    }

    // ---------------------------------------------------------------- the notification

    private NotificationManager notes() {
        return (NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE);
    }

    private void notice(String problem) {
        try {
            notes().createNotificationChannel(new NotificationChannel(CHANNEL, L10n.t("رمز الربط"), NotificationManager.IMPORTANCE_HIGH));
            PendingIntent reply = PendingIntent.getBroadcast(app, 0, new Intent(ACTION).setClass(app, Code.class),
                    PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0));
            Notification.Action write = new Notification.Action.Builder(Icon.createWithResource(app, R.drawable.ms_link),
                    L10n.t("اكتب الرمز"), reply)
                    .addRemoteInput(new RemoteInput.Builder(CODE).setLabel(L10n.t("ستة أرقام")).build()).build();
            notes().cancel(NOTE); // so that it comes down over the settings each time, and not only the first
            notes().notify(NOTE, new Notification.Builder(app, CHANNEL).setSmallIcon(R.drawable.ms_link)
                    .setContentTitle(L10n.t("رمز الربط"))
                    .setContentText(problem != null ? problem : L10n.t(port > 0 ? "اكتب الأرقام الستة التي على الشاشة"
                            : "افتح «إقران الجهاز باستخدام رمز الإقران»، ثم اكتبه هنا أو في النافذة"))
                    .addAction(write).setOngoing(true).build());
        } catch (Exception ignored) {
        }
    }

    /**
     * Android keeps a notification that was answered, with the answer in it, until the app has said something new in
     * it: so it says that it is linked, and goes.
     */
    private void linked() {
        try {
            notes().notify(NOTE, new Notification.Builder(app, CHANNEL).setSmallIcon(R.drawable.ms_link)
                    .setContentTitle(L10n.t("تم الربط ✓")).setOnlyAlertOnce(true).setTimeoutAfter(3000).build());
        } catch (Exception ignored) {
        }
    }

    /** The digits typed in the notification. */
    public static final class Code extends BroadcastReceiver {
        @Override
        public void onReceive(Context c, Intent i) {
            Bundle b = RemoteInput.getResultsFromIntent(i);
            CharSequence s = b == null ? null : b.getCharSequence(CODE);
            if (s == null) return;
            if (open == null) open = new BoxPad(c); // Android closed Sara Home meanwhile; the port is searched for
            StringBuilder digits = new StringBuilder();
            for (int k = 0; k < s.length(); k++) {
                int d = Character.digit(s.charAt(k), 10); // Arabic digits too
                if (d >= 0) digits.append(d);
            }
            if (digits.length() == 6) open.link(digits.toString());
            else open.notice(L10n.t("الرمز ستة أرقام"));
        }
    }

    // ---------------------------------------------------------------- the window

    private float unit = 1f;

    private int px(float v) {
        return Math.round(v * unit);
    }

    private void build() {
        DisplayMetrics dm = new DisplayMetrics();
        wm.getDefaultDisplay().getRealMetrics(dm);
        unit = Math.min(dm.widthPixels / 1280f, dm.heightPixels / 720f);
        pad = new LinearLayout(app);
        pad.setOrientation(LinearLayout.VERTICAL);
        pad.setLayoutDirection(L10n.dir());
        pad.setPadding(px(20), px(16), px(20), px(18));
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF0B3B5C, 0xFF0C566F});
        bg.setCornerRadius(px(30));
        pad.setBackground(bg);

        LinearLayout head = new LinearLayout(app);
        head.setGravity(Gravity.CENTER_VERTICAL);
        ImageView badge = icon(DeckIcon.LINK, 0xFFFFFFFF, 24);
        badge.setBackground(PageKit.gradient(0xFF818CF8, 0xFF4338CA, px(14)));
        head.addView(badge, new LinearLayout.LayoutParams(px(42), px(42)));
        TextView title = text(L10n.t("رمز الربط"), 21, 0xFFFFFFFF, true);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, -2, 1f);
        tl.setMarginStart(px(12));
        head.addView(title, tl);
        ImageView x = icon(DeckIcon.CLOSE, 0xFF9CC3D5, 22);
        x.setBackground(PageKit.round(0xB3061E2F, px(99)));
        x.setContentDescription(L10n.t("إغلاق"));
        x.setOnClickListener(v -> close());
        head.addView(x, new LinearLayout.LayoutParams(px(44), px(44)));
        head.setOnTouchListener(new Drag());
        pad.addView(head, new LinearLayout.LayoutParams(-1, -2));

        say = text("", 16, 0xFFBFDDE9, false);
        say.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        say.setMaxLines(2);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, px(50));
        sl.topMargin = px(8);
        pad.addView(say, sl);

        LinearLayout row = row();
        for (int i = 0; i < 6; i++) {
            cells[i] = text("", 27, 0xFFFFFFFF, true);
            cells[i].setGravity(Gravity.CENTER);
            row.addView(cells[i], cell(i, px(8)));
        }
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, px(58));
        rl.topMargin = px(8);
        pad.addView(row, rl);
        cells();

        for (int r = 0; r < 4; r++) {
            row = row();
            for (int c = 0; c < 3; c++) {
                int n = r < 3 ? r * 3 + c + 1 : c == 1 ? 0 : -1;
                View k;
                if (r == 3 && c == 0) {
                    k = new View(app);
                } else {
                    if (n >= 0) {
                        k = text(String.valueOf(n), 27, 0xFFFFFFFF, true);
                        ((TextView) k).setGravity(Gravity.CENTER);
                    } else {
                        k = icon(DeckIcon.ERASE, 0xFFFDA4AF, 28);
                    }
                    k.setContentDescription(n >= 0 ? String.valueOf(n) : L10n.t("مسح"));
                    k.setBackground(PageKit.round(0x1FFFFFFF, px(18)));
                    k.setOnClickListener(v -> key(n));
                    CarUi.pressable(k, px(18));
                }
                row.addView(k, cell(c, px(9)));
            }
            LinearLayout.LayoutParams kl = new LinearLayout.LayoutParams(-1, 0, 1f);
            kl.topMargin = px(9);
            pad.addView(row, kl);
        }

        at = new WindowManager.LayoutParams(px(372), px(620), WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        at.gravity = Gravity.TOP | Gravity.LEFT;
        // At the far side of the reading: Android writes its digits at the near one.
        at.x = L10n.rtl() ? px(24) : dm.widthPixels - at.width - px(24);
        at.y = (dm.heightPixels - at.height) / 2;
        try {
            wm.addView(pad, at);
        } catch (Exception e) {
            pad = null;
            say = null;
        }
    }

    /** The window moves by its head, in case it covers the digits. */
    private final class Drag implements View.OnTouchListener {
        private float fromX, fromY;
        private int x, y;

        @Override
        public boolean onTouch(View v, MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                fromX = e.getRawX();
                fromY = e.getRawY();
                x = at.x;
                y = at.y;
            } else if (e.getActionMasked() == MotionEvent.ACTION_MOVE && pad != null) {
                at.x = x + Math.round(e.getRawX() - fromX);
                at.y = y + Math.round(e.getRawY() - fromY);
                wm.updateViewLayout(pad, at);
            }
            return true;
        }
    }

    /** Digits and keys run from the left in both languages. */
    private LinearLayout row() {
        LinearLayout r = new LinearLayout(app);
        r.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        return r;
    }

    private static LinearLayout.LayoutParams cell(int i, int gap) {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, -1, 1f);
        if (i > 0) l.leftMargin = gap;
        return l;
    }

    private ImageView icon(int type, int color, float size) {
        ImageView v = new ImageView(app);
        v.setScaleType(ImageView.ScaleType.CENTER);
        v.setImageDrawable(new DeckIcon(app, type, color, px(size)));
        return v;
    }

    private TextView text(String s, float size, int color, boolean bold) {
        TextView t = new TextView(app);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(size));
        t.setTypeface(Fonts.of(bold ? 700 : 400));
        return t;
    }
}
