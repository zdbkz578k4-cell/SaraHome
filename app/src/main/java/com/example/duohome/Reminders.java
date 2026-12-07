package com.example.duohome;

import android.content.SharedPreferences;
import android.text.InputType;
import android.widget.EditText;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 4.9.0-car: «تذكيراتي». A note that comes back at the right moment: when the car starts (the home shows again after
 * half an hour away), when the car nears one of «وجهاتي» (within 1.5 km, coming from farther than 3 km), or when it
 * leaves one (past 1 km, after standing within 500 m of it). It shows as a card: «تم» removes it, «لاحقًا» keeps it
 * for the next time. Kept in the launcher's settings under "rem_" (in the backups).
 */
final class Reminders {
    static final String PREF_LIST = "rem_list";
    private static final String PREF_AWAY_AT = "rem_away_at";
    static final int START = 0, ARRIVE = 1, LEAVE = 2;
    private static final long START_GAP_MS = 30L * 60000L;

    static final class Item {
        final long id;
        final String text;
        final int kind;
        final String place;
        final double lat, lng;

        Item(long id, String text, int kind, String place, double lat, double lng) {
            this.id = id;
            this.text = text;
            this.kind = kind;
            this.place = place;
            this.lat = lat;
            this.lng = lng;
        }

        String when() {
            if (kind == ARRIVE) return L10n.t("عند الوصول إلى") + " " + place;
            if (kind == LEAVE) return L10n.t("عند الخروج من") + " " + place;
            return L10n.t("عند تشغيل السيارة");
        }
    }

    private final CarHome tv;
    /** Per reminder: whether the car has been in the state that arms it (far for «الوصول», near for «الخروج»). */
    private final Map<Long, Boolean> armed = new HashMap<>();

    Reminders(CarHome tv) {
        this.tv = tv;
    }

    static List<Item> load(SharedPreferences p) {
        List<Item> out = new ArrayList<>();
        for (String row : p.getString(PREF_LIST, "").split("\n")) {
            String[] f = row.split("\t");
            if (f.length < 6) continue;
            try {
                out.add(new Item(Long.parseLong(f[0]), f[1], Integer.parseInt(f[2]), f[3], Double.parseDouble(f[4]), Double.parseDouble(f[5])));
            } catch (NumberFormatException ignored) {
            }
        }
        return out;
    }

    static void save(SharedPreferences p, List<Item> list) {
        StringBuilder s = new StringBuilder();
        for (Item it : list) {
            if (s.length() > 0) s.append('\n');
            s.append(it.id).append('\t').append(clean(it.text)).append('\t').append(it.kind).append('\t').append(clean(it.place))
                    .append('\t').append(it.lat).append('\t').append(it.lng);
        }
        p.edit().putString(PREF_LIST, s.toString()).apply();
    }

    private static String clean(String s) {
        return s == null ? "" : s.replace('\t', ' ').replace('\n', ' ');
    }

    // ---------------------------------------------------------------- the moments

    /** The home left the screen. */
    void away() {
        tv.home.prefs.edit().putLong(PREF_AWAY_AT, System.currentTimeMillis()).apply();
    }

    /** The home shows again: after half an hour away it is a new start of the car. */
    void back() {
        SharedPreferences p = tv.home.prefs;
        long awayAt = p.getLong(PREF_AWAY_AT, 0L);
        if (awayAt != 0L && System.currentTimeMillis() - awayAt < START_GAP_MS) return;
        p.edit().putLong(PREF_AWAY_AT, System.currentTimeMillis()).apply();
        tv.profiles.askAtStart();
        for (Item it : load(p)) {
            if (it.kind == START) {
                final Item shown = it;
                tv.view.postDelayed(() -> show(shown), 5000L); // after the greeting has had its moment
                return;
            }
        }
    }

    /** Every position while the home shows. */
    void onFix(double lat, double lng) {
        for (Item it : load(tv.home.prefs)) {
            if (it.kind == START) continue;
            double km = Places.distanceKm(lat, lng, it.lat, it.lng);
            Boolean was = armed.get(it.id);
            if (it.kind == ARRIVE) {
                if (km > 3.0) armed.put(it.id, true);
                else if (km <= 1.5 && Boolean.TRUE.equals(was)) {
                    armed.put(it.id, false);
                    show(it);
                    return;
                }
            } else {
                if (km <= 0.5) armed.put(it.id, true);
                else if (km > 1.0 && Boolean.TRUE.equals(was)) {
                    armed.put(it.id, false);
                    show(it);
                    return;
                }
            }
        }
    }

    private void show(Item it) {
        String title = it.kind == ARRIVE ? L10n.t("اقتربت من") + " " + it.place
                : it.kind == LEAVE ? L10n.t("خرجت من") + " " + it.place : L10n.t("تذكير");
        tv.drive.showBanner(title, it.text, null, null, L10n.t("تم ✓"), () -> remove(it.id), L10n.t("لاحقًا"), null);
    }

    private void remove(long id) {
        List<Item> list = load(tv.home.prefs);
        for (int i = list.size() - 1; i >= 0; i--) if (list.get(i).id == id) list.remove(i);
        save(tv.home.prefs, list);
    }

    // ---------------------------------------------------------------- the page

    void open() {
        final List<Item> list = load(tv.home.prefs);
        String[] rows = new String[list.size() + 1];
        rows[0] = L10n.t("＋ تذكير جديد");
        for (int i = 0; i < list.size(); i++) rows[i + 1] = list.get(i).text + "  ·  " + list.get(i).when();
        tv.showListDialog(L10n.t("تذكيراتي"), rows, -1, L10n.t("إغلاق"), null, pick -> {
            if (pick == 0) add();
            else if (pick > 0 && pick <= list.size()) {
                final Item it = list.get(pick - 1);
                tv.showListDialog(it.text, new String[]{L10n.t("حذف التذكير"), L10n.t("رجوع")}, -1, L10n.t("إغلاق"), null, w -> {
                    if (w == 0) remove(it.id);
                    open();
                });
            }
        });
    }

    private void add() {
        final EditText input = new EditText(tv.home);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setHint(L10n.t("مثلًا: اشترِ خبز وحليب"));
        new android.app.AlertDialog.Builder(tv.home, MenuStyle.dialogTheme(tv.home)).setTitle(L10n.t("ذكّرني بـ")).setView(input)
                .setPositiveButton(L10n.t("التالي"), (d, w) -> {
                    String text = input.getText().toString().trim();
                    if (!text.isEmpty()) when(text);
                }).setNegativeButton(L10n.t("إلغاء"), null).show();
    }

    private void when(final String text) {
        final List<DriveScreen.Destination> places = DriveScreen.destinations(tv.home.prefs);
        List<String> rows = new ArrayList<>();
        rows.add(L10n.t("عند تشغيل السيارة"));
        for (DriveScreen.Destination d : places) rows.add(L10n.t("عند الوصول إلى") + " " + d.name);
        for (DriveScreen.Destination d : places) rows.add(L10n.t("عند الخروج من") + " " + d.name);
        if (places.isEmpty()) rows.add(L10n.t("للتذكير بمكان: احفظ وجهاتك أولًا من «إلى أين؟»"));
        tv.showListDialog(L10n.t("متى أذكّرك؟"), rows.toArray(new String[0]), -1, L10n.t("إلغاء"), null, pick -> {
            Item it;
            long id = System.currentTimeMillis();
            int n = places.size();
            if (pick == 0) it = new Item(id, text, START, "", 0, 0);
            else if (n > 0 && pick <= n) {
                DriveScreen.Destination d = places.get(pick - 1);
                it = new Item(id, text, ARRIVE, d.name, d.lat, d.lng);
            } else if (n > 0 && pick <= 2 * n) {
                DriveScreen.Destination d = places.get(pick - 1 - n);
                it = new Item(id, text, LEAVE, d.name, d.lat, d.lng);
            } else {
                tv.drive.openDestinations();
                return;
            }
            List<Item> list = load(tv.home.prefs);
            list.add(it);
            while (list.size() > 30) list.remove(0);
            save(tv.home.prefs, list);
            L10n.toast(tv.home, L10n.t("حُفظ التذكير") + " · " + it.when(), android.widget.Toast.LENGTH_SHORT).show();
            open();
        });
    }
}
