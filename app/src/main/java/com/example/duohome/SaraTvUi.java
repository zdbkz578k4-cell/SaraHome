package com.example.duohome;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * [agent-tv-features] Shared 10-foot UI pieces for the TV features (screensaver, adhan overlay, OTA dialog):
 * the Sara identity (purple gradient #120F2B → #3A1A4F, coral and cobalt glows, glass cards, white Arabic type),
 * RTL by default and D-pad focus states that read from across the room.
 */
final class SaraTvUi {
    static final int BG_TOP = 0xFF120F2B;
    static final int BG_BOTTOM = 0xFF3A1A4F;
    static final int CORAL = 0xFFFF7A6B;
    static final int COBALT = 0xFF3D6BFF;
    static final int GOLD = 0xFFF0C66E;
    static final int WHITE = 0xFFFFFFFF;
    static final int WHITE_SOFT = 0xCCFFFFFF;
    static final int WHITE_DIM = 0x8CFFFFFF;

    private SaraTvUi() {
    }

    static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics()));
    }

    /** Western digits → Eastern-Arabic digits (٠–٩); everything else is kept. */
    static String digits(String value) {
        if (value == null) return "";
        StringBuilder out = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            out.append(ch >= '0' && ch <= '9' ? (char) ('٠' + (ch - '0')) : ch);
        }
        return out.toString();
    }

    static String digits(long value) {
        return digits(String.valueOf(value));
    }

    /** The night backdrop: the purple gradient with a coral glow (top-start) and a cobalt glow (bottom-end). */
    static android.graphics.drawable.Drawable backdrop(boolean dim) {
        GradientDrawable base = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                dim ? new int[]{0xFF07060F, 0xFF140A1D} : new int[]{BG_TOP, BG_BOTTOM});
        GradientDrawable coral = new GradientDrawable();
        coral.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        coral.setColors(new int[]{dim ? 0x14FF7A6B : 0x33FF7A6B, 0x00FF7A6B});
        coral.setGradientCenter(0.82f, 0.18f); // RTL: the "start" corner is on the right
        coral.setGradientRadius(900f);
        GradientDrawable cobalt = new GradientDrawable();
        cobalt.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        cobalt.setColors(new int[]{dim ? 0x123D6BFF : 0x2E3D6BFF, 0x003D6BFF});
        cobalt.setGradientCenter(0.15f, 0.85f);
        cobalt.setGradientRadius(1000f);
        return new LayerDrawable(new android.graphics.drawable.Drawable[]{base, coral, cobalt});
    }

    /** A glassmorphic card: translucent white fill, a hairline light border, large radius. */
    static GradientDrawable glass(Context c, float radiusDp) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0x26FFFFFF, 0x0FFFFFFF});
        g.setCornerRadius(dp(c, radiusDp));
        g.setStroke(Math.max(1, dp(c, 1)), 0x33FFFFFF);
        return g;
    }

    static TextView text(Context c, CharSequence value, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(value);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(Fonts.of(bold ? 700 : 400));
        t.setTextDirection(Lang.textDir());
        t.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        t.setGravity(Gravity.CENTER);
        t.setIncludeFontPadding(true);
        return t;
    }

    /**
     * A big remote-friendly button: glass at rest, gold ring + slight lift when focused (visible from 3 m).
     * The primary one is filled with coral.
     */
    static TextView button(final Context c, String label, boolean primary, View.OnClickListener click) {
        final TextView b = text(c, label, 20, WHITE, true);
        b.setMinWidth(dp(c, 180));
        b.setMinHeight(dp(c, 56));
        b.setPaddingRelative(dp(c, 28), dp(c, 10), dp(c, 28), dp(c, 10));
        final GradientDrawable idle = primary ? fill(c, 0xCCFF7A6B, 0) : glass(c, 28);
        idle.setCornerRadius(dp(c, 28));
        final GradientDrawable focused = primary ? fill(c, 0xFFFF7A6B, 0) : fill(c, 0x40FFFFFF, 0);
        focused.setCornerRadius(dp(c, 28));
        focused.setStroke(dp(c, 3), GOLD);
        b.setBackground(idle);
        b.setFocusable(true);
        b.setFocusableInTouchMode(true);
        b.setClickable(true);
        b.setOnClickListener(click);
        b.setOnFocusChangeListener((v, has) -> {
            v.setBackground(has ? focused : idle);
            v.animate().scaleX(has ? 1.06f : 1f).scaleY(has ? 1.06f : 1f).setDuration(140).start();
            v.setElevation(has ? dp(c, 10) : 0);
        });
        return b;
    }

    private static GradientDrawable fill(Context c, int color, int stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        if (stroke != 0) g.setStroke(dp(c, 2), stroke);
        return g;
    }

    /** Handle returned by {@link #dialog}: the message can be changed (progress) and the dialog closed. */
    static final class Panel {
        Dialog dialog;
        TextView title;
        TextView message;
        LinearLayout buttons;

        void setMessage(CharSequence m) {
            if (message != null) message.setText(m);
        }

        void dismiss() {
            try {
                if (dialog != null && dialog.isShowing()) dialog.dismiss();
            } catch (Exception quiet) {
                Quiet.log("SaraTvUi:144", quiet);
            }
        }
    }

    /**
     * A full-width glass dialog for the remote: title, message and up to two buttons (primary focused first).
     * Pass null labels to show no buttons (a progress panel); BACK always closes unless {@code cancelable} is false.
     */
    static Panel dialog(Activity a, String title, CharSequence message, String primaryLabel, final Runnable primary,
                        String secondaryLabel, final Runnable secondary, boolean cancelable) {
        final Panel p = new Panel();
        final Dialog d = new Dialog(a);
        p.dialog = d;
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        d.setCancelable(cancelable);

        FrameLayout scrim = new FrameLayout(a);
        scrim.setLayoutDirection(Lang.dir());
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setLayoutDirection(Lang.dir());
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xF21C1638, 0xF22A1640});
        bg.setCornerRadius(dp(a, 28));
        bg.setStroke(dp(a, 1), 0x40FFFFFF);
        card.setBackground(bg);
        card.setPaddingRelative(dp(a, 36), dp(a, 28), dp(a, 36), dp(a, 28));

        p.title = text(a, title, 26, WHITE, true);
        card.addView(p.title, new LinearLayout.LayoutParams(-1, -2));
        View glow = new View(a);
        GradientDrawable line = new GradientDrawable(GradientDrawable.Orientation.RIGHT_LEFT, new int[]{CORAL, COBALT});
        line.setCornerRadius(dp(a, 2));
        glow.setBackground(line);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(a, 120), dp(a, 3));
        lp.topMargin = dp(a, 10);
        lp.bottomMargin = dp(a, 18);
        card.addView(glow, lp);
        p.message = text(a, message, 19, WHITE_SOFT, false);
        p.message.setLineSpacing(0, 1.25f);
        card.addView(p.message, new LinearLayout.LayoutParams(-1, -2));

        p.buttons = new LinearLayout(a);
        p.buttons.setGravity(Gravity.CENTER);
        p.buttons.setLayoutDirection(Lang.dir());
        TextView first = null;
        if (primaryLabel != null) {
            first = button(a, primaryLabel, true, v -> {
                p.dismiss();
                if (primary != null) primary.run();
            });
            p.buttons.addView(first);
        }
        if (secondaryLabel != null) {
            TextView second = button(a, secondaryLabel, false, v -> {
                p.dismiss();
                if (secondary != null) secondary.run();
            });
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-2, -2);
            sp.setMarginStart(dp(a, 20));
            p.buttons.addView(second, sp);
        }
        if (p.buttons.getChildCount() > 0) {
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, -2);
            bp.topMargin = dp(a, 26);
            card.addView(p.buttons, bp);
        }
        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(Math.min(dp(a, 720),
                (int) (a.getResources().getDisplayMetrics().widthPixels * 0.8f)), -2, Gravity.CENTER);
        scrim.addView(card, cp);
        d.setContentView(scrim, new ViewGroup.LayoutParams(-1, -1));
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(-1, -1);
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            w.setDimAmount(0.6f);
        }
        if (secondary != null && cancelable) {
            d.setOnCancelListener(x -> secondary.run());
        }
        d.setOnKeyListener((dlg, code, ev) -> code == KeyEvent.KEYCODE_BACK && !cancelable);
        final TextView focus = first;
        d.setOnShowListener(x -> {
            if (focus != null) focus.requestFocus();
        });
        try {
            if (!a.isFinishing() && !a.isDestroyed()) d.show();
        } catch (Exception quiet) {
            Quiet.log("SaraTvUi:234", quiet);
        }
        return p;
    }
}
