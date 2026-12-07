package com.example.duohome;

import android.content.SharedPreferences;
import android.text.InputType;
import android.widget.EditText;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 4.9.1-car: «من يقود؟». Each driver keeps their own backdrop and look, radio and favourite stations, reciter, teams
 * and leagues, destinations, language, rest reminder, greeting and name. Switching saves the current driver's
 * settings and puts the other's in place, then the home is built again. With two drivers or more, the chooser shows
 * when the car starts, and the last driver stays if nobody picks within ten seconds.
 */
final class Profiles {
    private static final String PREF_NAMES = "prof_names";   // JSON array of names
    private static final String PREF_CUR = "prof_cur";       // index of the current driver
    private static final String PREF_DATA = "prof_data_";    // + index: the saved settings, JSON
    private static final String[] KEYS = {
            CarBackdrops.PREF_BG, CarBackdrops.PREF_DAY_NIGHT_MODE, CarBackdrops.PREF_DAY_BG, CarBackdrops.PREF_NIGHT_BG,
            CarBackdrops.PREF_COLUMNS, "radio_fm_id", "radio_fm_favs", "tv_quran_mode", "tv_quran_radio_idx", "tv_quran_radio_url",
            "tv_quran_reciter_idx", "tv_quran_reciter_server", "tv_quran_fav_radios", "tv_quran_fav_reciters",
            Matches.PREF_LEAGUES, Matches.PREF_TEAMS, Matches.PREF_ALERT, DriveScreen.PREF_DESTINATIONS, L10n.PREF,
            TripTracker.PREF_REST_MIN, Greeting.PREF_ON, Greeting.PREF_NAME, Standby.PREF_MIN, WeatherLayer.PREF_ON,
            HomeDeck.PREF_ON, TripService.PREF_SPEED_ALERT};

    private final CarHome tv;
    private boolean askedThisStart;

    Profiles(CarHome tv) {
        this.tv = tv;
    }

    private SharedPreferences p() {
        return tv.home.prefs;
    }

    List<String> names() {
        List<String> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(p().getString(PREF_NAMES, "[]"));
            for (int i = 0; i < a.length(); i++) out.add(a.getString(i));
        } catch (Exception ignored) {
        }
        if (out.isEmpty()) {
            String n = p().getString(Greeting.PREF_NAME, "").trim();
            out.add(n.isEmpty() ? L10n.t("السائق 1") : n);
        }
        return out;
    }

    private void saveNames(List<String> names) {
        p().edit().putString(PREF_NAMES, new JSONArray(names).toString()).apply();
    }

    int current() {
        return p().getInt(PREF_CUR, 0);
    }

    private JSONObject snapshot() {
        JSONObject o = new JSONObject();
        Map<String, ?> all = p().getAll();
        try {
            for (String k : KEYS) {
                Object v = all.get(k);
                if (v == null) continue;
                String t = v instanceof Boolean ? "b" : v instanceof Integer ? "i" : v instanceof Long ? "l" : v instanceof Float ? "f" : "s";
                o.put(k, new JSONArray().put(t).put(String.valueOf(v)));
            }
        } catch (Exception ignored) {
        }
        return o;
    }

    private void restore(String json) {
        SharedPreferences.Editor e = p().edit();
        for (String k : KEYS) e.remove(k);
        try {
            JSONObject o = new JSONObject(json == null ? "{}" : json);
            Iterator<String> it = o.keys();
            while (it.hasNext()) {
                String k = it.next();
                JSONArray tv0 = o.getJSONArray(k);
                String t = tv0.getString(0), v = tv0.getString(1);
                switch (t) {
                    case "b": e.putBoolean(k, Boolean.parseBoolean(v)); break;
                    case "i": e.putInt(k, Integer.parseInt(v)); break;
                    case "l": e.putLong(k, Long.parseLong(v)); break;
                    case "f": e.putFloat(k, Float.parseFloat(v)); break;
                    default: e.putString(k, v);
                }
            }
        } catch (Exception ignored) {
        }
        e.putInt(CarBackdrops.PREF_BG_STAMP, p().getInt(CarBackdrops.PREF_BG_STAMP, 0) + 1);
        e.commit();
    }

    private void switchTo(int index) {
        int cur = current();
        if (index == cur) return;
        p().edit().putString(PREF_DATA + cur, snapshot().toString()).putInt(PREF_CUR, index).commit();
        String data = p().getString(PREF_DATA + index, null);
        if (data != null) restore(data);
        else p().edit().putString(Greeting.PREF_NAME, names().get(index)).commit(); // a new driver starts from the current look
        L10n.toast(tv.home, L10n.t("أهلًا") + " " + names().get(index), android.widget.Toast.LENGTH_SHORT).show();
        tv.home.recreate();
    }

    /** The quick menu's «من يقود؟». */
    void open() {
        final List<String> names = names();
        String[] rows = new String[names.size() + 2];
        int cur = current();
        for (int i = 0; i < names.size(); i++) rows[i] = (i == cur ? "● " : "") + names.get(i);
        rows[names.size()] = L10n.t("＋ سائق جديد");
        rows[names.size() + 1] = L10n.t("حذف سائق");
        tv.showListDialog(L10n.t("من يقود؟"), rows, cur, L10n.t("إغلاق"), null, w -> {
            if (w >= 0 && w < names.size()) switchTo(w);
            else if (w == names.size()) add();
            else if (w == names.size() + 1) remove();
        });
    }

    private void add() {
        final EditText input = new EditText(tv.home);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setHint(L10n.t("اسم السائق"));
        new android.app.AlertDialog.Builder(tv.home, MenuStyle.dialogTheme(tv.home)).setTitle(L10n.t("سائق جديد")).setView(input)
                .setPositiveButton(L10n.t("حفظ"), (d, w) -> {
                    String n = input.getText().toString().trim();
                    if (n.isEmpty()) return;
                    List<String> names = names();
                    if (names.size() >= 6) return;
                    names.add(n);
                    saveNames(names);
                    switchTo(names.size() - 1);
                }).setNegativeButton(L10n.t("إلغاء"), null).show();
    }

    private void remove() {
        final List<String> names = names();
        final int cur = current();
        if (names.size() < 2) {
            L10n.toast(tv.home, L10n.t("يبقى سائق واحد على الأقل"), android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        List<String> others = new ArrayList<>();
        final List<Integer> idx = new ArrayList<>();
        for (int i = 0; i < names.size(); i++) if (i != cur) { others.add(names.get(i)); idx.add(i); }
        tv.showListDialog(L10n.t("حذف سائق"), others.toArray(new String[0]), -1, L10n.t("إلغاء"), null, w -> {
            if (w < 0 || w >= idx.size()) return;
            int gone = idx.get(w);
            SharedPreferences.Editor e = p().edit();
            // Shift the saved settings of the drivers after it down by one.
            for (int i = gone; i < names.size() - 1; i++) {
                String next = p().getString(PREF_DATA + (i + 1), null);
                if (next == null) e.remove(PREF_DATA + i); else e.putString(PREF_DATA + i, next);
            }
            e.remove(PREF_DATA + (names.size() - 1));
            if (cur > gone) e.putInt(PREF_CUR, cur - 1);
            e.apply();
            names.remove(gone);
            saveNames(names);
        });
    }

    /** At the car's start with two drivers or more: who drives? Ten seconds, then the last one stays. */
    void askAtStart() {
        if (askedThisStart) return;
        askedThisStart = true;
        if (names().size() < 2) return;
        tv.view.postDelayed(() -> {
            if (!tv.homeShowing()) return;
            open();
            final android.app.Dialog d = tv.home.tvDialog;
            tv.view.postDelayed(() -> {
                if (d != null && d == tv.home.tvDialog && d.isShowing()) {
                    try { d.dismiss(); } catch (Exception ignored) { }
                }
            }, 10000L);
        }, 1200L);
    }
}
