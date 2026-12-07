package com.example.duohome;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Locale;

/**
 * Search helpers that treat Arabic spelling variants as equal, so typing
 * "اذاعه" finds "إذاعة" and "واتس اب" finds "واتساب".
 */
final class ArabicText {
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

    // ---------------------------------------------------------------- display (bidi)

    /** Unicode isolates: a run wrapped in them is laid out on its own and never reorders its neighbours. */
    static final char LRI = '\u2066';
    static final char RLI = '\u2067';
    static final char FSI = '\u2068';
    static final char PDI = '\u2069';

    /** Western digits as Arabic-Indic ones (0-9), and a decimal point between two digits as the Arabic one (٫). */
    static String easternDigits(CharSequence input) {
        if (input == null) return "";
        StringBuilder out = new StringBuilder(input.length());
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if (c >= '0' && c <= '9') {
                out.append(c); // 4.9.3-car: Western digits (0-9) everywhere, by the owner's choice
            } else if (c >= '٠' && c <= '٩') {
                out.append((char) ('0' + (c - '٠')));
            } else if (c == '٫' && i > 0 && i + 1 < input.length() && isDigit(input.charAt(i - 1)) && isDigit(input.charAt(i + 1))) {
                out.append('.');
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    private static boolean isDigit(char c) {
        return (c >= '0' && c <= '9') || (c >= '٠' && c <= '٩');
    }

    /** The text in its own direction (first strong letter decides), isolated from what is around it. */
    static String isolate(CharSequence input) {
        return input == null || input.length() == 0 ? "" : FSI + input.toString() + PDI;
    }

    /** Left-to-right and isolated: a Latin name, a clock "67'", a score "2-1" inside an Arabic line. */
    static String ltr(CharSequence input) {
        return input == null || input.length() == 0 ? "" : LRI + input.toString() + PDI;
    }

    /**
     * Arabic text made safe to show whatever the direction of the view it lands in: numbers written with
     * Western digits become Arabic-Indic (so "إذاعة 24 ساعة" reads «إذاعة 24 ساعة» and never flips to the
     * wrong side), every Latin run ("MBC FM", "F1", "BBC") is kept left-to-right in an isolate with its own
     * digits untouched, and the whole is isolated right-to-left when it holds any Arabic. Idempotent.
     * Text without Arabic letters is returned unchanged. For display only: keep the plain text for search
     * (normalize() ignores the isolates and folds the digits back anyway).
     */
    static String display(CharSequence input) {
        if (input == null || input.length() == 0) return "";
        String text = input.toString();
        if (!hasArabic(text)) return text;
        if (text.indexOf(LRI) >= 0 || text.indexOf(RLI) >= 0 || text.indexOf(FSI) >= 0) return text; // done before
        StringBuilder out = new StringBuilder(text.length() + 8);
        out.append(RLI);
        int i = 0;
        while (i < text.length()) {
            char c = text.charAt(i);
            if (isLatin(c)) {
                int end = i + 1;
                int lastStrong = i + 1;
                while (end < text.length()) {
                    char n = text.charAt(end);
                    if (isLatin(n) || (n >= '0' && n <= '9')) {
                        lastStrong = end + 1;
                    } else if (!(n == ' ' || n == '.' || n == '-' || n == '&' || n == '\'' || n == '+' || n == '/')) {
                        break;
                    }
                    end++;
                }
                out.append(LRI).append(text, i, lastStrong).append(PDI);
                i = lastStrong;
            } else {
                int end = i;
                while (end < text.length() && !isLatin(text.charAt(end))) end++;
                out.append(easternDigits(text.substring(i, end)));
                i = end;
            }
        }
        return out.append(PDI).toString();
    }

    static boolean hasArabic(CharSequence text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if ((c >= '\u0600' && c <= '\u06FF') || (c >= '\u0750' && c <= '\u077F') || (c >= '\uFB50' && c <= '\uFDFF')
                    || (c >= '\uFE70' && c <= '\uFEFF')) {
                return true;
            }
        }
        return false;
    }

    private static boolean isLatin(char c) {
        return (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '\u00C0' && c <= '\u024F');
    }

}
