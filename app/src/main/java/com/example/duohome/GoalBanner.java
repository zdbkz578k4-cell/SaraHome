package com.example.duohome;

import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * 5.9.0-car: a goal in the own club's match (the approved mockup «ناديك أولًا»), at the top of whatever the home shows for
 * a few seconds: green for the own club's, grey for the other side's. A touch opens the matches.
 */
final class GoalBanner {
    private static final long SHOWN_MS = 12_000L;

    private final CarHome tv;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private View banner;
    private final Runnable hide = this::hide;

    GoalBanner(CarHome tv) {
        this.tv = tv;
    }

    private void hide() {
        handler.removeCallbacks(hide);
        View b = banner;
        banner = null;
        if (b != null) b.animate().translationY(-b.getHeight()).alpha(0f).setDuration(200L).withEndAction(() -> tv.view.removeView(b)).start();
    }

    void show(Matches.Match m, boolean home) {
        PageKit kit = new PageKit(tv);
        Matches.Club by = home ? m.home : m.away, other = home ? m.away : m.home;
        boolean own = tv.matches.mine(by);
        String name = tv.matches.small(by), minute = m.clock.equals("HT") || m.clock.isEmpty() ? "" : L10n.f("الدقيقة %s", m.clock.replace("'", "")) + " · ";

        LinearLayout box = new LinearLayout(tv.home);
        box.setLayoutDirection(L10n.dir());
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(kit.px(14), 0, kit.px(14), 0);
        box.setMinimumWidth(kit.px(540));
        GradientDrawable bg = PageKit.gradient(own ? 0xFF14532D : 0xFF1E293B, own ? 0xFF16A34A : 0xFF475569, kit.px(30));
        bg.setOrientation(L10n.rtl() ? GradientDrawable.Orientation.RIGHT_LEFT : GradientDrawable.Orientation.LEFT_RIGHT);
        bg.setStroke(Math.max(1, kit.px(2)), own ? 0x6686EFAC : 0x6694A3B8);
        box.setBackground(bg);
        box.addView(new Crest(tv.home, tv.matches, by, false), new LinearLayout.LayoutParams(kit.px(62), kit.px(62)));

        LinearLayout words = new LinearLayout(tv.home);
        words.setOrientation(LinearLayout.VERTICAL);
        words.addView(text(kit, L10n.isEnglish() ? "Goal for " + name : "هدف " + (name.startsWith("ال") ? "لل" + name.substring(2) : "ل" + name), 29, 0xFFFFFFFF, true));
        TextView when = text(kit, minute + L10n.t(Matches.LEAGUES[m.league]), 17, own ? 0xFFDCFCE7 : 0xFFE2E8F0, false);
        LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(-2, -2);
        wl.topMargin = kit.px(6);
        words.addView(when, wl);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(0, -2, 1f);
        sl.setMarginStart(kit.px(13));
        sl.setMarginEnd(kit.px(26));
        box.addView(words, sl);

        LinearLayout score = new LinearLayout(tv.home);
        score.setGravity(Gravity.CENTER_VERTICAL);
        for (String s : new String[]{home ? m.homeGoals : m.awayGoals, "–", home ? m.awayGoals : m.homeGoals}) {
            TextView t = text(kit, s, 42, 0xFFFFFFFF, true);
            if (s.equals("–")) {
                t.setAlpha(0.6f);
                t.setPadding(kit.px(11), 0, kit.px(11), 0);
            }
            score.addView(t);
        }
        box.addView(score, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout.LayoutParams ol = new LinearLayout.LayoutParams(-2, -2);
        ol.setMarginStart(kit.px(12));
        ol.setMarginEnd(kit.px(12));
        box.addView(text(kit, tv.matches.small(other), 19, 0xFFFFFFFF, true), ol);
        box.addView(new Crest(tv.home, tv.matches, other, true), new LinearLayout.LayoutParams(kit.px(42), kit.px(42)));

        handler.removeCallbacks(hide);
        if (banner != null) tv.view.removeView(banner);
        banner = box;
        box.setElevation(kit.px(40)); // over the pages and the full video
        box.setClickable(true);
        box.setOnClickListener(v -> {
            hide();
            if (!tv.deck.video.isFull()) tv.matchesPage.open();
        });
        FrameLayout.LayoutParams l = new FrameLayout.LayoutParams(-2, kit.px(88), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        l.topMargin = kit.px(10);
        tv.view.addView(box, l);
        box.setTranslationY(-kit.px(98));
        box.setAlpha(0f);
        box.animate().translationY(0f).alpha(1f).setDuration(280L).start();
        handler.postDelayed(hide, SHOWN_MS);
        android.util.Log.i("SaraHome", "goal: " + by.name + " " + m.homeGoals + "-" + m.awayGoals);
    }

    private TextView text(PageKit kit, String words, float size, int color, boolean bold) {
        TextView t = kit.label(words, size, color, bold);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setIncludeFontPadding(false);
        return t;
    }
}
