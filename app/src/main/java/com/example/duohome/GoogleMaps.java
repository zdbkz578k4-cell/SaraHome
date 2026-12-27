package com.example.duohome;

import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.widget.Toast;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Google Maps on the box: what the home opens in it, and what it says of the way while it guides. */
final class GoogleMaps {
    static final String PKG = "com.google.android.apps.maps";

    private GoogleMaps() {
    }

    // ================================================================ opened from the home

    /** Its guidance to a place, which begins as it opens. */
    static Intent to(double lat, double lng) {
        return open(String.format(Locale.US, "google.navigation:q=%.6f,%.6f", lat, lng));
    }

    /** Its own search near a place, for the words given. */
    static Intent find(String words, double lat, double lng) {
        return open(String.format(Locale.US, "geo:%.6f,%.6f?q=", lat, lng) + Uri.encode(words));
    }

    private static Intent open(String what) {
        return new Intent(Intent.ACTION_VIEW, Uri.parse(what)).setPackage(PKG).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    static boolean here(Context context) {
        return to(0, 0).resolveActivity(context.getPackageManager()) != null;
    }

    /** It was opened from the home: from now on its turns may be asked for ({@link #asks}). */
    private static boolean opened;

    static void opened(String pkg) {
        opened |= PKG.equals(pkg);
    }

    /** False, with a word to the driver, when it did not open. */
    static boolean go(HomeActivity home, Intent i) {
        try {
            home.startActivity(i);
        } catch (Exception e) {
            L10n.toast(home, L10n.t("تعذر فتح ") + L10n.t("خرائط قوقل"), Toast.LENGTH_SHORT).show();
            return false;
        }
        opened(PKG);
        return true;
    }

    /** Google Maps itself, in front, as the driver left it. */
    static void front(HomeActivity home) {
        Intent i = home.getPackageManager().getLaunchIntentForPackage(PKG);
        if (i != null) go(home, i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    // ================================================================ its guidance

    /**
     * 5.9.0-car: Google gives no other app its turns; what it writes in its own notice while it guides is all there is
     * (SaraMediaListener reads it): how far the turn is, the street, «14 min · 7.9 km · 9:08 PM ETA» and the arrow.
     */
    static final class Way {
        /** To the next turn, «950 م»; empty at the turn itself. */
        String far = "";
        /** What comes there, in Google's own words: a street, or what to do. */
        String street = "";
        /** «9:58». */
        String arrival = "";
        /** «16 د · 7.4 كم». */
        String left = "";
        /** Its arrow, white; null while it has no turn to show: it looks for the way again, or for the car. */
        Drawable arrow;
    }

    private static Way way;
    private static Runnable told;

    /** Its last word while it guides; null when it does not. */
    static Way way(HomeActivity home) {
        String demo = home.prefs.getString("nav_google", null);
        return demo == null ? way : demo(home, demo);
    }

    private static final String PREF_ASKED = "google_asked";

    /** Its turns would show here, but the home may not read its notice; said until it is touched once. */
    static boolean asks(HomeActivity home) {
        return opened && !home.prefs.getBoolean(PREF_ASKED, false) && !NowPlaying.permitted(home);
    }

    static void allow(HomeActivity home) {
        home.prefs.edit().putBoolean(PREF_ASKED, true).apply();
        try {
            home.startActivity(NowPlaying.grantIntent(home));
        } catch (Exception e) {
            Net.warn("google's notice grant", e);
        }
    }

    static void says(Way now) {
        way = now;
        if (told != null) told.run();
    }

    /** Told at each word of it, while the home shows. */
    static void follow(Runnable listener) {
        told = listener;
    }

    private static final Pattern CLOCK = Pattern.compile("(\\d{1,2}):(\\d{2})");

    /** The three lines of its notice; null before it has a way. */
    static Way read(CharSequence far, CharSequence street, CharSequence rest) {
        Way w = new Way();
        w.street = plain(street);
        if (w.street.isEmpty()) return null;
        String f = measure(plain(far));
        if (f.matches("\\d.*") && !f.startsWith("0 ")) w.far = f;
        for (String part : plain(rest).split("[·•]")) {
            Matcher clock = CLOCK.matcher(part);
            if (clock.find()) {
                int h = Integer.parseInt(clock.group(1)) % 12;
                w.arrival = (h == 0 ? 12 : h) + ":" + clock.group(2);
            } else if (!part.trim().isEmpty()) {
                w.left += (w.left.isEmpty() ? "" : " · ") + measure(part.trim());
            }
        }
        return w;
    }

    /** Its words without the marks of their direction, in the home's digits. */
    private static String plain(CharSequence words) {
        if (words == null) return "";
        StringBuilder b = new StringBuilder();
        for (char c : words.toString().toCharArray()) {
            if (Character.isDigit(c)) b.append((char) ('0' + Character.digit(c, 10)));
            else if (c == '٫') b.append('.');
            else if (Character.isSpaceChar(c)) b.append(' ');
            else if (Character.getType(c) != Character.FORMAT) b.append(c);
        }
        return b.toString().replaceAll(" {2,}", " ").trim();
    }

    /** «7.9 km», «1 ساعة و5 دقائق»: the numbers with the home's own units; what is written out in words stays. */
    private static String measure(String s) {
        if (s.matches("\\d.*")) s = s.replaceAll("و ?(\\d)", "$1");
        StringBuilder b = new StringBuilder();
        String before = "";
        for (String t : s.replaceAll("(\\d),(\\d)", "$1.$2").replaceAll("(\\d)(\\p{L})", "$1 $2").split(" ")) {
            b.append(b.length() == 0 ? "" : " ").append(before.matches("[\\d.]+") ? unit(t) : t);
            before = t;
        }
        return b.toString();
    }

    private static String unit(String t) {
        switch (t.toLowerCase(Locale.ROOT)) {
            case "km": case "كم": case "كلم": case "كيلومتر": case "كيلومترات": return NavStrip.unit("كم", "km");
            case "m": case "م": case "متر": case "مترًا": case "أمتار": return NavStrip.unit("م", "m");
            case "mi": case "ميل": case "أميال": return NavStrip.unit("ميل", "mi");
            case "ft": case "قدم": case "أقدام": return NavStrip.unit("قدم", "ft");
            case "min": case "mins": case "د": case "دق": case "دقيقة": case "دقائق": return NavStrip.unit("د", "min");
            case "h": case "hr": case "hrs": case "س": case "ساعة": case "ساعات": return NavStrip.unit("س", "h");
            case "d": case "day": case "days": case "يوم": case "أيام": return NavStrip.unit("يوم", "d");
            default: return t;
        }
    }

    /** The screenshot harness only: «nav_google» = the notice's three lines, and which arrow (DeckIcon). */
    private static Way demo(Context context, String lines) {
        String[] p = lines.split("\\|", -1);
        Way w = p.length < 4 ? null : read(p[0], p[1], p[2]);
        if (w != null && !p[3].isEmpty()) w.arrow = new DeckIcon(context, Integer.parseInt(p[3]), 0xFFFFFFFF, 48);
        return w;
    }
}
