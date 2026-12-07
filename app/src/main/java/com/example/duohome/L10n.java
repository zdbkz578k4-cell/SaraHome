package com.example.duohome;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.view.Gravity;
import android.view.View;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;

/**
 * 4.8.1-car: the launcher in Arabic (the default) or English, chosen in the settings («اللغة / Language»).
 *
 * The UI is written in Arabic in the code. {@link #t(String)} gives the text of the language in use: in Arabic it is the
 * text itself (nothing else is done, so the Arabic look is exactly as before); in English it is looked up in
 * assets/i18n/en.tsv (Arabic TAB English, one per line). A text that is not in the table is tried piece by piece
 * (around « · », «: », «، » and the like), and what is still not found stays as written. Network content (headlines,
 * Arabic station names) is not translated.
 *
 * Direction follows the language: {@link #dir()} for setLayoutDirection, {@link #textDir()} for setTextDirection.
 * Digits are Western in English.
 */
final class L10n {
    static final String PREF = "ui_language"; // "ar" (default) | "en"
    static final String AR = "ar";
    static final String EN = "en";
    private static final String TABLE = "i18n/en.tsv";

    private static volatile boolean english;
    private static volatile HashMap<String, String> table;
    private static Locale deviceDefault;
    private static boolean initialised;

    private L10n() {
    }

    /** Reads the setting; loads the English table when needed; sets the process default locale for dates in English. */
    static synchronized void init(Context context) {
        if (context == null) return;
        Context app = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        if (deviceDefault == null) deviceDefault = Locale.getDefault();
        SharedPreferences prefs = app.getSharedPreferences(HomeActivity.PREFS_NAME, 0);
        boolean en = EN.equals(prefs.getString(PREF, AR));
        english = en;
        if (en && table == null) table = load(app);
        // Arabic: the device's own default stays, as in 4.8.0 (the dates and the digits follow it as before).
        Locale.setDefault(en ? Locale.US : AR_LATN); // 4.9.3-car: Western digits in Arabic too
        initialised = true;
    }

    static String language(SharedPreferences prefs) {
        return EN.equals(prefs.getString(PREF, AR)) ? EN : AR;
    }

    /** Saves the language and applies it to the process; the caller recreates its screens. */
    static void setLanguage(Context context, String lang) {
        SharedPreferences prefs = context.getSharedPreferences(HomeActivity.PREFS_NAME, 0);
        prefs.edit().putString(PREF, EN.equals(lang) ? EN : AR).commit();
        init(context);
        updateResources(context.getApplicationContext());
    }

    static boolean isEnglish() {
        return english;
    }

    static boolean isEnglish(Context context) {
        if (!initialised) init(context);
        return english;
    }

    /**
     * 4.8.4-car: the locale for written dates. English: US. Arabic: the device's own if it is Arabic (its digits as
     * before), else Arabic, so an Arabic home on a box set to English no longer shows «Tuesday، 1 December».
     */
    static Locale dateLocale() {
        return english ? Locale.US : AR_LATN;
    }

    /** 4.9.3-car: Arabic with Western digits (0-9): the owner's choice for the whole home, dates and times included. */
    static final Locale AR_LATN = Locale.forLanguageTag("ar-u-nu-latn");

    static Locale locale() {
        return english ? Locale.ENGLISH : AR_LATN;
    }

    /** The context an activity is built on, with the resources (values / values-ar) and direction of the language. */
    static Context wrap(Context base) {
        if (base == null) return null;
        init(base);
        Configuration config = new Configuration(base.getResources().getConfiguration());
        config.setLocale(locale());
        config.setLayoutDirection(locale());
        try {
            return base.createConfigurationContext(config);
        } catch (Exception e) {
            return base;
        }
    }

    /** For the application context (receivers, services, notifications): the resources follow the language too. */
    @SuppressWarnings("deprecation")
    static void updateResources(Context app) {
        if (app == null) return;
        try {
            Resources res = app.getResources();
            Configuration config = new Configuration(res.getConfiguration());
            config.setLocale(locale());
            config.setLayoutDirection(locale());
            res.updateConfiguration(config, res.getDisplayMetrics());
        } catch (Exception ignored) {
        }
    }

    // ---------------------------------------------------------------- direction

    static int dir() {
        return english ? View.LAYOUT_DIRECTION_LTR : View.LAYOUT_DIRECTION_RTL;
    }

    static int textDir() {
        return english ? View.TEXT_DIRECTION_LTR : View.TEXT_DIRECTION_RTL;
    }

    static boolean rtl() {
        return !english;
    }

    /** Gravity.RIGHT in Arabic, Gravity.LEFT in English: the reading start, where absolute gravity is needed. */
    static int startGravity() {
        return english ? Gravity.LEFT : Gravity.RIGHT;
    }

    static int endGravity() {
        return english ? Gravity.RIGHT : Gravity.LEFT;
    }

    // ---------------------------------------------------------------- text

    static String t(Context context, String arabic) {
        if (!initialised) init(context);
        return t(arabic);
    }

    /** The text in the language in use (see the class comment). */
    static String t(String arabic) {
        if (!english || arabic == null || arabic.isEmpty()) return arabic;
        HashMap<String, String> map = table;
        if (map == null) return latin(arabic);
        String found = map.get(arabic);
        if (found != null) return found;
        if (!ArabicText.hasArabic(arabic)) return latin(arabic);
        String pieces = byPieces(map, arabic, 0);
        return latin(pieces);
    }

    /** Toast.makeText with the text in the language in use (every toast of the launcher goes through here). */
    static android.widget.Toast toast(Context context, CharSequence text, int duration) {
        CharSequence shown = text instanceof String ? t((String) text) : text;
        return android.widget.Toast.makeText(context, shown, duration);
    }

    /** String.format with the translated pattern (and Western digits in English). */
    static String f(String arabicPattern, Object... args) {
        return String.format(english ? Locale.US : Locale.getDefault(), t(arabicPattern), args);
    }

    /** Arabic-Indic digits and punctuation in Latin form, in English only. */
    static String digits(String s) {
        return english ? latin(s) : s;
    }

    /**
     * 4.8.6-car: the figures as the home writes them in Arabic: «42.6 كم»، «84,210» (Arabic-Indic digits, and the Arabic
     * decimal and thousands marks between digits); untouched in English. Follows the app's language, not the box's.
     */
    static String local(String s) {
        if (s == null) return "";
        if (english) return latin(s);
        // 4.9.3-car: Western digits (0-9) in Arabic too, by the owner's choice; the Arabic words stay as they are.
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            boolean between = i > 0 && i < s.length() - 1 && Character.isDigit(s.charAt(i - 1)) && Character.isDigit(s.charAt(i + 1));
            if (c >= '\u0660' && c <= '\u0669') out.append((char) ('0' + (c - '\u0660')));
            else if (c >= '\u06F0' && c <= '\u06F9') out.append((char) ('0' + (c - '\u06F0')));
            else if (c == '\u066B' && between) out.append('.');
            else if (c == '\u066C' && between) out.append(',');
            else out.append(c);
        }
        return out.toString();
    }

    private static final String[] SEPARATORS = {"\n", " · ", " — ", " – ", ": ", "، ", "؛ ", " (", ")", " / ", " | ", "  "};

    private static String byPieces(HashMap<String, String> map, String text, int depth) {
        String direct = lookupTrimmed(map, text);
        if (direct != null) return direct;
        if (depth > 6) return text;
        for (String sep : SEPARATORS) {
            int at = text.indexOf(sep);
            if (at < 0) continue;
            String left = text.substring(0, at);
            String right = text.substring(at + sep.length());
            return byPieces(map, left, depth + 1) + latin(sep) + byPieces(map, right, depth + 1);
        }
        return text;
    }

    /** The text found with its surrounding spaces, marks and symbols kept as they were («✓ », « ★», «: »). */
    private static String lookupTrimmed(HashMap<String, String> map, String text) {
        String hit = map.get(text);
        if (hit != null) return hit;
        int a = 0, b = text.length();
        while (a < b && !isCore(text.charAt(a))) a++;
        while (b > a && !isCore(text.charAt(b - 1))) b--;
        if (a == 0 && b == text.length()) return null;
        if (a >= b) return null;
        hit = map.get(text.substring(a, b));
        if (hit == null) return null;
        return latin(text.substring(0, a)) + hit + latin(text.substring(b));
    }

    private static boolean isCore(char c) {
        return Character.isLetterOrDigit(c);
    }

    private static String latin(String s) {
        if (s == null || s.isEmpty()) return s;
        StringBuilder out = null;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            char r = c;
            if (c >= '٠' && c <= '٩') r = (char) ('0' + (c - '٠'));
            else if (c >= '۰' && c <= '۹') r = (char) ('0' + (c - '۰'));
            else if (c == '،') r = ',';
            else if (c == '؛') r = ';';
            else if (c == '؟') r = '?';
            else if (c == '٪') r = '%';
            else if (c == '٫') r = '.';
            if (r != c && out == null) {
                out = new StringBuilder(s.length());
                out.append(s, 0, i);
            }
            if (out != null) out.append(r);
        }
        return out == null ? s : out.toString();
    }

    private static HashMap<String, String> load(Context context) {
        HashMap<String, String> map = new HashMap<>(2048);
        try (InputStream in = context.getAssets().open(TABLE);
             BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isEmpty() || line.startsWith("#")) continue;
                int tab = line.indexOf('\t');
                if (tab <= 0) continue;
                String ar = unescape(line.substring(0, tab));
                String en = unescape(line.substring(tab + 1));
                if (!en.isEmpty()) map.put(ar, en);
            }
        } catch (Exception ignored) {
        }
        return map;
    }

    /** \n and \t written in the table, and \s for a space kept at either end. */
    private static String unescape(String s) {
        if (s.indexOf('\\') < 0) return s;
        return s.replace("\\n", "\n").replace("\\t", "\t").replace("\\s", " ");
    }
}
