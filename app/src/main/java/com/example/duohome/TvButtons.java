package com.example.duohome;

import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The buttons of the home's windows (news page, radio page...): a glass pill with a glyph and a label, focusable
 * with the TV focus ring. Kept from the car edition's drive screen, the only part of it the TV edition still uses.
 */
final class TvButtons {
    private final TvHome tv;

    TvButtons(TvHome tv) {
        this.tv = tv;
    }

    View dialogButton(int glyph, String label, boolean gold, View.OnClickListener click) {
        return dialogButton(glyph, label, gold, false, click);
    }

    /** sideways: the icon beside the label (a low button) instead of above it (a tall one). */
    View dialogButton(int glyph, String label, boolean gold, boolean sideways, View.OnClickListener click) {
        View b = face(glyph, label, gold, sideways, click);
        TvFocus.decorate(b, tv.dpx(18));
        return b;
    }

    /** 4.8.3-tv: the 4.7 button exactly: Android's own focus highlight on the glass, no TV ring, no growth. */
    View plainDialogButton(String label, View.OnClickListener click) {
        View b = face(-1, label, false, false, click);
        b.setFocusable(true);
        return b;
    }

    private View face(int glyph, String label, boolean gold, boolean sideways, View.OnClickListener click) {
        LinearLayout b = new LinearLayout(tv.home);
        b.setOrientation(sideways ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        b.setGravity(Gravity.CENTER);
        b.setPaddingRelative(tv.dpx(6), tv.dpx(4), tv.dpx(6), tv.dpx(4));
        GradientDrawable face = tv.glassBox(gold ? 0xFFF0C66E : 0xE60E1424, gold ? 0xFFF0C66E : 0x66F0C66E, tv.dpx(18));
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(gold ? 0x66FFFFFF : 0x55F0C66E), face, null));
        b.setClickable(true);
        b.setContentDescription(label);
        b.setOnClickListener(click);
        if (glyph >= 0) {
            ImageView icon = new ImageView(tv.home);
            icon.setImageDrawable(new Glyphs(glyph, gold ? 0xFF1B2233 : 0xFFF0C66E, tv.dpx(sideways ? 22 : 28)));
            LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(tv.dpx(sideways ? 24 : 30), tv.dpx(sideways ? 24 : 30));
            if (sideways) il.setMarginEnd(tv.dpx(8));
            b.addView(icon, il);
        }
        TextView t = tv.dtext(label, 14f, gold ? 0xFF1B2233 : 0xFFF5F7FF, 700);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        b.addView(t, new LinearLayout.LayoutParams(-2, -2));
        return b;
    }
}
