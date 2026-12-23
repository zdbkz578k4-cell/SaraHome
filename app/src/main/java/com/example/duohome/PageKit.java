package com.example.duohome;

import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The frame of the home's full pages (the memory, the Quran library, every app): the day's and the night's colours,
 * the head with its badge, title and round close button, the panel, a section's line and the hint at the foot.
 * Sizes are in the pages' design units: 1280 × 720, scaled to the screen.
 */
final class PageKit {
    static final int AMBER = 0, BLUE = 1, GREEN = 2, ROSE = 3, INDIGO = 4;

    final CarHome tv;

    PageKit(CarHome tv) {
        this.tv = tv;
    }

    int px(float v) {
        int w = tv.view.getWidth(), h = tv.view.getHeight();
        float u = w > 0 && h > 0 ? Math.min(w / 1280f, h / 720f) : 1f;
        return Math.round(v * u);
    }

    boolean light() {
        return tv.theme.light;
    }

    int ink() {
        return light() ? 0xFF0F172A : 0xFFFFFFFF;
    }

    int sub() {
        return light() ? 0xFF64748B : 0xFF9CC3D5;
    }

    int panel() {
        return light() ? 0xFFFFFFFF : 0xE0061E2F;
    }

    /** A tile on the panel: a row, a tab strip. */
    int tile() {
        return light() ? 0xFFF1F5F9 : 0x12FFFFFF;
    }

    int line() {
        return light() ? 0x120F172A : 0x14FFFFFF;
    }

    /** A count's or a tag's colour on its own soft ground: amber, blue, green, rose or indigo. */
    int tone(int which) {
        boolean d = light();
        switch (which) {
            case BLUE: return d ? 0xFF2563EB : 0xFF93C5FD;
            case GREEN: return d ? 0xFF16A34A : 0xFF86EFAC;
            case ROSE: return d ? 0xFFE11D48 : 0xFFFDA4AF;
            case INDIGO: return d ? 0xFF4F46E5 : 0xFFC7D2FE;
            default: return d ? 0xFFB45309 : 0xFFFCD34D;
        }
    }

    static int toneGround(int which) {
        switch (which) {
            case BLUE: return 0x243B82F6;
            case GREEN: return 0x2622C55E;
            case ROSE: return 0x24F43F5E;
            case INDIGO: return 0x29818CF8;
            default: return 0x24F59E0B;
        }
    }

    // ---------------------------------------------------------------- the page

    /** The page itself: the soft sky of the day or the teal of the night, taking every touch. */
    FrameLayout page() {
        FrameLayout page = new FrameLayout(tv.home);
        page.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                light() ? new int[]{0xFFF3F6FA, 0xFFE6ECF3} : new int[]{0xFF0B3B5C, 0xFF0E7490}));
        page.setClickable(true);
        page.setLayoutDirection(L10n.dir());
        return page;
    }

    /** The page over the home, opening with the home's motion. */
    void show(FrameLayout page) {
        tv.view.addView(page, new FrameLayout.LayoutParams(-1, -1));
        SaraMotion.openFrom(page);
        page.setElevation(px(20));
    }

    /** Lets the shadows of a page's cards fall outside their rows, instead of being cut at the edge. */
    static void shadows(LinearLayout col) {
        col.setClipToPadding(false);
        col.setClipChildren(false);
    }

    /**
     * The head: the badge (an icon on a gradient), the title, a count when there is one, and the round close button.
     */
    LinearLayout head(int icon, int from, int to, String title, String count, int countTone, Runnable close) {
        LinearLayout head = new LinearLayout(tv.home);
        head.setGravity(Gravity.CENTER_VERTICAL);
        ImageView badge = new ImageView(tv.home);
        badge.setScaleType(ImageView.ScaleType.CENTER);
        badge.setImageDrawable(new DeckIcon(tv.home, icon, 0xFFFFFFFF, px(28)));
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{from, to});
        bg.setCornerRadius(px(16));
        badge.setBackground(bg);
        head.addView(badge, new LinearLayout.LayoutParams(px(48), px(48)));
        TextView t = label(title, 28, ink(), true);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-2, -2);
        tl.setMarginStart(px(14));
        head.addView(t, tl);
        if (count != null) {
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-2, px(28));
            cl.setMarginStart(px(12));
            head.addView(count(count, countTone), cl);
        }
        head.addView(new View(tv.home), new LinearLayout.LayoutParams(0, 1, 1f));
        ImageView x = new ImageView(tv.home);
        x.setScaleType(ImageView.ScaleType.CENTER);
        x.setImageDrawable(new DeckIcon(tv.home, DeckIcon.CLOSE, sub(), px(24)));
        x.setBackground(round(panel(), px(999)));
        if (light()) x.setElevation(px(3));
        x.setContentDescription(L10n.t("إغلاق"));
        x.setClickable(true);
        x.setOnClickListener(v -> close.run());
        CarUi.pressable(x, px(999));
        head.addView(x, new LinearLayout.LayoutParams(px(52), px(52)));
        return head;
    }

    /** The white (by day) or deep (by night) panel the lists sit on. */
    LinearLayout panelBox() {
        LinearLayout side = new LinearLayout(tv.home);
        side.setOrientation(LinearLayout.VERTICAL);
        side.setPadding(px(22), px(16), px(22), px(14));
        side.setBackground(round(panel(), px(30)));
        if (light()) side.setElevation(px(4));
        return side;
    }

    TextView count(String n, int tone) {
        TextView c = label(n, 15, tone(tone), true);
        c.setGravity(Gravity.CENTER);
        c.setMinWidth(px(30));
        c.setPadding(px(9), 0, px(9), 0);
        c.setBackground(round(toneGround(tone), px(999)));
        return c;
    }

    /** A section's line: its name, its count, and a note at the far side. */
    LinearLayout section(String name, int n, int tone, CharSequence note) {
        LinearLayout row = new LinearLayout(tv.home);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(label(name, 20, ink(), true));
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-2, px(28));
        cl.setMarginStart(px(10));
        row.addView(count(String.valueOf(n), tone), cl);
        row.addView(new View(tv.home), new LinearLayout.LayoutParams(0, 1, 1f));
        if (note != null) {
            TextView t = label(note, 15, sub(), false);
            t.setSingleLine(true);
            t.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(-2, -2);
            nl.setMarginStart(px(12));
            row.addView(t, nl);
        }
        return row;
    }

    /** The hint at the panel's foot, under a fine line. */
    TextView hint(LinearLayout panel, int icon, String text) {
        View rule = new View(tv.home);
        rule.setBackgroundColor(line());
        LinearLayout.LayoutParams ru = new LinearLayout.LayoutParams(-1, Math.max(1, px(1)));
        ru.topMargin = px(10);
        panel.addView(rule, ru);
        TextView hint = label(text, 15, sub(), false);
        hint.setSingleLine(true);
        hint.setEllipsize(TextUtils.TruncateAt.END);
        hint.setCompoundDrawablesRelative(sized(new DeckIcon(tv.home, icon, sub(), px(22))), null, null, null);
        hint.setCompoundDrawablePadding(px(10));
        hint.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(-1, -2);
        hl.topMargin = px(10);
        panel.addView(hint, hl);
        return hint;
    }

    // ---------------------------------------------------------------- pieces

    static GradientDrawable round(int color, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radius);
        return g;
    }

    static GradientDrawable gradient(int from, int to, int radius) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{from, to});
        g.setCornerRadius(radius);
        return g;
    }

    /** Cuts the view (and what it holds) to rounded corners. */
    static void clip(View v, final int radius) {
        v.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View view, android.graphics.Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
            }
        });
        v.setClipToOutline(true);
    }

    static DeckIcon sized(DeckIcon d) {
        d.setBounds(0, 0, d.getIntrinsicWidth(), d.getIntrinsicHeight());
        return d;
    }

    ImageView icon(int type, int color, float size) {
        ImageView iv = new ImageView(tv.home);
        iv.setScaleType(ImageView.ScaleType.CENTER);
        iv.setImageDrawable(new DeckIcon(tv.home, type, color, px(size)));
        return iv;
    }

    TextView label(CharSequence s, float size, int color, boolean bold) {
        TextView t = new TextView(tv.home);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, px(size));
        t.setTypeface(Fonts.of(bold ? 700 : 400));
        return t;
    }
}
