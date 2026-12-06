package com.example.duohome;

import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * The page of a headline (4.6.1-car), in the manner of the home's own windows («إلى أين؟»): the source in gold, the day,
 * hour and age under it, the headline and the summary the source sends, its picture, and big buttons. Opened only while
 * the car stands.
 */
final class NewsPage {
    private final CarHome tv;
    private final HomeActivity home;
    private final List<NewsFeed.Item> items;
    private int at;
    private AlertDialog dialog;
    private TextView source;
    private TextView when;
    private TextView title;
    private TextView summary;
    private FrameLayout picFrame;
    private ImageView pic;
    private CarUi.WormDots dots;

    private NewsPage(CarHome tv, List<NewsFeed.Item> items, int at) {
        this.tv = tv;
        this.home = tv.home;
        this.items = items;
        this.at = at;
    }

    static void open(CarHome tv, List<NewsFeed.Item> items, int at) {
        if (items.isEmpty()) return;
        new NewsPage(tv, items, Math.max(0, Math.min(at, items.size() - 1))).build();
    }

    private int px(float dp) {
        return tv.dpx(dp);
    }

    private void build() {
        MenuStyle.refresh(home);
        LinearLayout root = new LinearLayout(home);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(L10n.dir());
        root.setPadding(px(20), px(16), px(20), px(14));
        root.setBackground(tv.glassBox(MenuStyle.c(0xF5101829), MenuStyle.c(0x55FFD27A), px(22)));

        FrameLayout head = new FrameLayout(home);
        source = tv.dtext("", 18f, MenuStyle.c(0xFFFFD27A), 700);
        head.addView(source, new FrameLayout.LayoutParams(-2, -2, Gravity.START | Gravity.CENTER_VERTICAL));
        dots = new CarUi.WormDots(home);
        dots.setColors(MenuStyle.c(0xFFF5D07A), MenuStyle.c(0x44FFFFFF));
        head.addView(dots, new FrameLayout.LayoutParams(px(110), px(9), Gravity.END | Gravity.CENTER_VERTICAL));
        root.addView(head, new LinearLayout.LayoutParams(-1, -2));
        when = tv.dtext("", 12.5f, MenuStyle.c(0xFFC3CAD6), 600);
        when.setPadding(0, px(2), 0, px(10));
        root.addView(when);

        LinearLayout body = new LinearLayout(home);
        body.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout texts = new LinearLayout(home);
        texts.setOrientation(LinearLayout.VERTICAL);
        title = tv.dtext("", 19f, MenuStyle.ink(0xFFFFFFFF), 700);
        title.setLineSpacing(px(3), 1f);
        texts.addView(title);
        summary = tv.dtext("", 13.5f, MenuStyle.c(0xFFD5DBE5), 500);
        summary.setLineSpacing(px(5), 1f);
        summary.setPadding(0, px(10), 0, 0);
        summary.setMaxLines(7);
        summary.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(summary);
        body.addView(texts, new LinearLayout.LayoutParams(0, -2, 1.6f));
        picFrame = new FrameLayout(home);
        picFrame.setBackground(tv.glassBox(MenuStyle.c(0x14FFFFFF), MenuStyle.c(0x33FFFFFF), px(16)));
        picFrame.setClipToOutline(true);
        pic = new ImageView(home);
        pic.setScaleType(ImageView.ScaleType.CENTER_CROP);
        picFrame.addView(pic, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(0, px(170), 1f);
        pl.setMarginStart(px(16));
        body.addView(picFrame, pl);
        root.addView(body, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout buttons = new LinearLayout(home);
        buttons.setGravity(Gravity.CENTER_VERTICAL);
        if (tv.newsVoice != null && tv.newsVoice.available()) {
            buttons.addView(tv.drive.dialogButton(Glyphs.SPEAKER_LOUD, L10n.t("اسمعه"), true, true, v -> tv.speakOne(items.get(at))),
                    new LinearLayout.LayoutParams(0, px(48), 1.3f));
        }
        View prev = tv.drive.dialogButton(Glyphs.CHEVRON_RIGHT, L10n.t("السابق"), false, true, v -> show(at - 1));
        buttons.addView(prev, gap(new LinearLayout.LayoutParams(0, px(48), 1f), buttons));
        View next = tv.drive.dialogButton(Glyphs.CHEVRON_LEFT, L10n.t("التالي"), false, true, v -> show(at + 1));
        buttons.addView(next, gap(new LinearLayout.LayoutParams(0, px(48), 1f), buttons));
        View close = tv.drive.dialogButton(-1, L10n.t("إغلاق"), false, v -> dialog.dismiss());
        buttons.addView(close, gap(new LinearLayout.LayoutParams(0, px(48), 0.7f), buttons));
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-1, -2);
        bl.topMargin = px(16);
        root.addView(buttons, bl);
        swipe(root);

        show(at);
        dialog = new AlertDialog.Builder(home).setView(root).create();
        dialog.setOnDismissListener(d -> {
            if (tv.newsVoice != null && tv.newsVoice.speaking()) tv.newsVoice.stop();
        });
        home.tvDialog = dialog;
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().setLayout(px(820), WindowManager.LayoutParams.WRAP_CONTENT);
        }
    }

    private LinearLayout.LayoutParams gap(LinearLayout.LayoutParams lp, LinearLayout row) {
        if (row.getChildCount() > 0) lp.setMarginStart(px(8));
        return lp;
    }

    private void swipe(View target) {
        final android.view.GestureDetector g = new android.view.GestureDetector(home, new android.view.GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                return true;
            }

            @Override
            public boolean onFling(MotionEvent a, MotionEvent b, float vx, float vy) {
                if (a == null || Math.abs(vx) < Math.abs(vy) * 1.5f || Math.abs(b.getX() - a.getX()) < px(30)) return false;
                show(at + (b.getX() > a.getX() ? 1 : -1));
                return true;
            }
        });
        target.setOnTouchListener((v, e) -> g.onTouchEvent(e));
    }

    private void show(int index) {
        at = ((index % items.size()) + items.size()) % items.size();
        final NewsFeed.Item item = items.get(at);
        long now = System.currentTimeMillis();
        source.setText(NewsSources.name(item.source));
        when.setText(day(item.time, now) + " · " + NewsFeed.age(home, item.time, now));
        title.setText(home.localDigits(item.title));
        summary.setText(NewsFeed.hasSummary(item) ? home.localDigits(item.summary) : "");
        summary.setVisibility(NewsFeed.hasSummary(item) ? View.VISIBLE : View.GONE);
        dots.setCount(items.size());
        dots.setPosition(at);
        picture(item);
    }

    private String day(long time, long now) {
        if (time <= 0L) return "";
        Calendar a = Calendar.getInstance();
        a.setTimeInMillis(time);
        Calendar b = Calendar.getInstance();
        b.setTimeInMillis(now);
        String d;
        int days = (b.get(Calendar.YEAR) - a.get(Calendar.YEAR)) * 366 + b.get(Calendar.DAY_OF_YEAR) - a.get(Calendar.DAY_OF_YEAR);
        if (days == 0) d = L10n.t("اليوم");
        else if (days == 1) d = L10n.t("أمس");
        else d = new SimpleDateFormat("EEEE", Locale.getDefault()).format(new Date(time));
        return d + " " + home.localDigits(android.text.format.DateFormat.getTimeFormat(home).format(new Date(time)));
    }

    /** The source's picture, fetched when the page opens and kept only in memory; no picture, no frame. */
    private void picture(final NewsFeed.Item item) {
        pic.setImageDrawable(null);
        if (item.image == null || item.image.isEmpty()) {
            picFrame.setVisibility(View.GONE);
            return;
        }
        picFrame.setVisibility(View.VISIBLE);
        Bitmap kept = tv.newsPictures.get(item.image);
        if (kept != null) {
            pic.setImageBitmap(kept);
            return;
        }
        final String want = item.image;
        loadPicture(tv, want, px(420), bmp -> {
            if (bmp != null && items.get(at).image.equals(want)) pic.setImageBitmap(bmp);
            else if (bmp == null && items.get(at).image.equals(want)) picFrame.setVisibility(View.GONE);
        });
    }

    interface Got {
        void bitmap(Bitmap b);
    }

    /** Downloads a news picture off the main thread, scaled down to about {@code width}, into the card's memory. */
    static void loadPicture(final CarHome tv, final String address, final int width, final Got got) {
        tv.home.background(() -> {
            Bitmap bmp = null;
            try {
                byte[] data = Net.bytesOrNull(address, 8000, 10000, 2_000_000);
                if (data != null) {
                    BitmapFactory.Options o = new BitmapFactory.Options();
                    o.inJustDecodeBounds = true;
                    BitmapFactory.decodeByteArray(data, 0, data.length, o);
                    int sample = 1;
                    while (width > 0 && o.outWidth / (sample * 2) >= width) sample *= 2;
                    o = new BitmapFactory.Options();
                    o.inSampleSize = sample;
                    bmp = BitmapFactory.decodeByteArray(data, 0, data.length, o);
                }
            } catch (Exception | OutOfMemoryError error) {
                Net.warn("news picture", error);
            }
            final Bitmap done = bmp;
            tv.home.runOnUiThread(() -> {
                if (done != null) tv.newsPictures.put(address, done);
                got.bitmap(done);
            });
        });
    }
}
