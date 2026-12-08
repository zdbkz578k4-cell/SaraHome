package com.example.duohome;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Locale;

/**
 * Search helpers that treat Arabic spelling variants as equal, so typing
 * "اذاعه" finds "إذاعة" and "واتس اب" finds "واتساب".
 */
final class ArabicText {
    /**
     * 4.8.1-tv: one clock for the whole screen, 12-hour with «ص/م» and no leading zero («٥:٢٢ ص»), whatever the TV's
     * 24-hour setting (owner's note: the header, the prayers and the matches used three formats). Digits stay Latin
     * here; the callers turn them into the user's digits (HomeActivity.localDigits / easternDigits).
     */
    static java.text.DateFormat timeFormat(android.content.Context context) {
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("h:mm a", Locale.US);
        java.text.DateFormatSymbols symbols = java.text.DateFormatSymbols.getInstance(Locale.US);
        symbols.setAmPmStrings(new String[]{Lang.t("ص"), Lang.t("م")});
        f.setDateFormatSymbols(symbols);
        return f;
    }

    private ArabicText() {
    }

    /** Lower-cases, strips diacritics/tashkeel/tatweel and unifies common Arabic letter variants. */
    static String normalize(CharSequence input) {
        if (input == null || input.length() == 0) {
            return "";
        }
        // NFD splits أ إ آ ؤ ئ into a base letter plus a hamza/madda mark, and é into e + accent.
        String decomposed = Normalizer.normalize(input, Normalizer.Form.NFD);
        StringBuilder out = new StringBuilder(decomposed.length());
        boolean pendingSpace = false;
        for (int i = 0; i < decomposed.length(); ) {
            int c = decomposed.codePointAt(i);
            i += Character.charCount(c);
            if (isIgnored(c)) {
                continue; // tashkeel, hamza/madda marks, accents, RLM/LRM/ZWNJ, tatweel
            }
            switch (c) {
                case 'ٱ': // ٱ
                case 'آ': // آ
                case 'أ': // أ
                case 'إ': // إ
                    c = 'ا';
                    break;
                case 'ة': // ة
                    c = 'ه';
                    break;
                case 'ى': // ى
                case 'ئ': // ئ
                case 'ی': // ی
                    c = 'ي';
                    break;
                case 'ؤ': // ؤ
                    c = 'و';
                    break;
                case 'ک': // ک
                    c = 'ك';
                    break;
                default:
                    break;
            }
            if (c >= '٠' && c <= '٩') {
                c = (char) ('0' + (c - '٠'));
            } else if (c >= '۰' && c <= '۹') {
                c = (char) ('0' + (c - '۰'));
            }
            if (!Character.isLetterOrDigit(c)) {
                pendingSpace = out.length() > 0;
                continue;
            }
            if (pendingSpace) {
                out.append(' ');
                pendingSpace = false;
            }
            out.appendCodePoint(Character.toLowerCase(c));
        }
        return out.toString().toLowerCase(Locale.ROOT);
    }

    // ---------------------------------------------------------------- display (tv-audit)

    /** Right-to-left isolate / pop isolate (Unicode 6.3 bidi isolates, supported by Android's text stack). */
    static final char RLI = '\u2067';
    static final char LRI = '\u2066';
    static final char PDI = '\u2069';

    /** "إذاعة مباشرة ٢٤ ساعة": the radio subtitle with Eastern-Arabic digits, isolated as one RTL run. */
    static String live24h() {
        return rtl(Lang.t("إذاعة مباشرة ٢٤ ساعة"));
    }

    /**
     * 4.16.0-tv (owner's choice): the TV writes every number in Arabic digits 0-9, the Eastern ones (٠-٩, ۰-۹) and
     * the Arabic percent and decimal signs turned into them. Everything else is kept.
     */
    static String arabicDigits(CharSequence text) {
        if (text == null) {
            return "";
        }
        StringBuilder out = null;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            char w = latin(c);
            if (w != c && out == null) {
                out = new StringBuilder(text.length());
                out.append(text, 0, i);
            }
            if (out != null) out.append(w);
        }
        return out == null ? text.toString() : out.toString();
    }

    /** 4.16.0-tv: line height for ayat and other vocalised lines (the Arabic interface guides' 1.7). */
    static final float BREATH = 1.7f;

    /**
     * Gives a vocalised line room for its marks: 1.7 line height, the font's own padding above the first line and
     * below the last kept, and taller fallback glyphs not squeezed (Android 9+), so no ḥaraka is cut off.
     */
    static void breathe(android.widget.TextView t) {
        t.setLineSpacing(0f, BREATH);
        t.setIncludeFontPadding(true);
        if (android.os.Build.VERSION.SDK_INT >= 28) t.setFallbackLineSpacing(true);
    }

    /**
     * 4.16.0-tv: with digits 0-9 a number is a left-to-right run inside Arabic, and the signs around it (the minus,
     * «°», «%») would otherwise drift to the wrong side («°7», «2°-»). Each reading is kept whole as one LTR run.
     */
    static String deg(long value) {
        return ltr(value + "°");
    }

    static String pct(long value) {
        return ltr(value + "%");
    }

    static char latin(char c) {
        if (c >= '\u0660' && c <= '\u0669') return (char) ('0' + (c - '\u0660'));
        if (c >= '\u06F0' && c <= '\u06F9') return (char) ('0' + (c - '\u06F0'));
        if (c == '\u066A') return '%';
        if (c == '\u066B') return '.';
        if (c == '\u066C') return ',';
        return c;
    }

    /**
     * Wraps Arabic text that mixes in numbers or Latin words as one right-to-left isolate, so it reads correctly
     * even inside an LTR view, next to Latin text, or when it starts with a number ("24 ساعة").
     */
    static String rtl(CharSequence text) {
        return text == null || text.length() == 0 ? "" : RLI + text.toString() + PDI;
    }

    /** Wraps a Latin name, a score or a clock ("2-1", "67'") as a left-to-right isolate inside Arabic text. */
    static String ltr(CharSequence text) {
        return text == null || text.length() == 0 ? "" : LRI + text.toString() + PDI;
    }

    private static boolean isIgnored(int c) {
        int type = Character.getType(c);
        return type == Character.NON_SPACING_MARK || type == Character.ENCLOSING_MARK
                || type == Character.FORMAT || c == 'ـ';
    }

    /**
     * Where the query shows up in the label as it is written, as {start, end} in the label's own
     * characters, or null. Each character is normalized on its own, so "أ" in the name still lines up
     * with "ا" typed, and the marks the search ignores (tashkeel) are skipped.
     */
    static int[] matchRange(String label, String query) {
        String wanted = normalize(query);
        if (label == null || wanted.isEmpty()) {
            return null;
        }
        int[] range = matchRange(label, wanted, false);
        return range != null ? range : matchRange(label, wanted.replace(" ", ""), true);
    }

    private static int[] matchRange(String label, String wanted, boolean compact) {
        StringBuilder flat = new StringBuilder(label.length());
        ArrayList<Integer> origin = new ArrayList<>(label.length());
        boolean pendingSpace = false;
        for (int i = 0; i < label.length(); ) {
            int start = i;
            int c = label.codePointAt(i);
            i += Character.charCount(c);
            String one = normalize(label.substring(start, i));
            if (one.isEmpty()) {
                if (!compact && !isIgnored(c) && flat.length() > 0) {
                    pendingSpace = true;
                }
                continue;
            }
            if (pendingSpace) {
                origin.add(start);
                flat.append(' ');
                pendingSpace = false;
            }
            for (int k = 0; k < one.length(); k++) {
                origin.add(start);
                flat.append(one.charAt(k));
            }
        }
        int at = flat.indexOf(wanted);
        if (at < 0) {
            return null;
        }
        int start = origin.get(at);
        int end = label.offsetByCodePoints(origin.get(at + wanted.length() - 1), 1);
        while (end < label.length() && isIgnored(label.codePointAt(end))) {
            end = label.offsetByCodePoints(end, 1); // keep a letter's marks with it
        }
        return new int[]{start, end};
    }

}
