package com.example.duohome;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Resources;
import android.graphics.drawable.Drawable;
import android.util.DisplayMetrics;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserFactory;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 4.8.1-tv: «حزمة الأيقونات» (owner's note). The common icon-pack format that Nova, ADW, Apex and GO launchers read:
 * a pack app answers one of {@link #ACTIONS} and ships an {@code appfilter.xml} (res/xml or assets) mapping
 * {@code ComponentInfo{package/activity}} to a drawable of its own. An icon the user picked for one app
 * ({@link CustomIcons}) still wins over the pack; an app the pack does not draw keeps its own icon.
 */
final class IconPacks {
    static final String PREF = "icon_pack"; // a pack's package name, or "" for the apps' own icons
    static final String[] ACTIONS = {"org.adw.launcher.THEMES", "com.novalauncher.THEME", "com.gau.go.launcherex.theme",
            "com.anddoes.launcher.THEME", "com.teslacoilsw.launcher.THEME"};

    private static String loadedPack;
    private static Resources packRes;
    private static final Map<String, String> MAP = new HashMap<>();
    private static final Map<String, String> BY_PKG = new HashMap<>();

    private IconPacks() {
    }

    /** Installed packs: package → label, in a stable order. */
    static Map<String, String> installed(Context c) {
        PackageManager pm = c.getPackageManager();
        LinkedHashMap<String, String> out = new LinkedHashMap<>();
        for (String action : ACTIONS) {
            try {
                for (ResolveInfo ri : pm.queryIntentActivities(new Intent(action), PackageManager.GET_META_DATA)) {
                    String pkg = ri.activityInfo.packageName;
                    if (!out.containsKey(pkg)) out.put(pkg, String.valueOf(ri.loadLabel(pm)));
                }
            } catch (RuntimeException e) {
                Net.warn("SaraIconPacks", "query " + action, e);
            }
        }
        return out;
    }

    static String current(Context c) {
        return c.getSharedPreferences(HomeActivity.PREFS_NAME, 0).getString(PREF, "");
    }

    /** Part of the tiles' cache key, so choosing another pack draws the tiles again. */
    static String tag(Context c) {
        String pack = current(c);
        return pack.isEmpty() ? "" : "_ip" + Integer.toHexString(pack.hashCode());
    }

    static void choose(SharedPreferences prefs, String pack) {
        prefs.edit().putString(PREF, pack == null ? "" : pack).apply();
        synchronized (IconPacks.class) {
            loadedPack = null;
            packRes = null;
            MAP.clear();
            BY_PKG.clear();
        }
    }

    /** The pack's drawing of this app, or null (no pack, the pack does not draw it, or it failed). */
    static synchronized Drawable icon(Context c, ComponentName component) {
        if (component == null) return null;
        String pack = current(c);
        if (pack.isEmpty()) return null;
        if (!pack.equals(loadedPack)) load(c, pack);
        if (packRes == null) return null;
        String key = component.getPackageName() + "/" + component.getClassName();
        String name = MAP.get(key);
        if (name == null) name = BY_PKG.get(component.getPackageName());
        if (name == null) return null;
        try {
            int id = packRes.getIdentifier(name, "drawable", pack);
            if (id == 0) id = packRes.getIdentifier(name, "mipmap", pack);
            if (id == 0) return null;
            return packRes.getDrawableForDensity(id, DisplayMetrics.DENSITY_XXHIGH, null);
        } catch (Exception e) {
            Net.warn("SaraIconPacks", "drawable " + name, e);
            return null;
        }
    }

    private static void load(Context c, String pack) {
        loadedPack = pack;
        packRes = null;
        MAP.clear();
        BY_PKG.clear();
        try {
            Resources res = c.getPackageManager().getResourcesForApplication(pack);
            XmlPullParser parser = null;
            InputStream asset = null;
            int xmlId = res.getIdentifier("appfilter", "xml", pack);
            if (xmlId != 0) {
                parser = res.getXml(xmlId);
            } else {
                asset = res.getAssets().open("appfilter.xml");
                parser = XmlPullParserFactory.newInstance().newPullParser();
                parser.setInput(asset, "UTF-8");
            }
            try {
                for (int ev = parser.getEventType(); ev != XmlPullParser.END_DOCUMENT; ev = parser.next()) {
                    if (ev != XmlPullParser.START_TAG || !"item".equals(parser.getName())) continue;
                    String comp = parser.getAttributeValue(null, "component");
                    String drawable = parser.getAttributeValue(null, "drawable");
                    if (comp == null || drawable == null) continue;
                    int open = comp.indexOf('{');
                    int close = comp.lastIndexOf('}');
                    if (open < 0 || close <= open) continue;
                    String inner = comp.substring(open + 1, close);
                    int slash = inner.indexOf('/');
                    if (slash <= 0) continue;
                    String pkg = inner.substring(0, slash);
                    String cls = inner.substring(slash + 1);
                    if (cls.startsWith(".")) cls = pkg + cls;
                    MAP.put(pkg + "/" + cls, drawable);
                    if (!BY_PKG.containsKey(pkg)) BY_PKG.put(pkg, drawable);
                }
            } finally {
                if (asset != null) asset.close();
            }
            packRes = res;
        } catch (Exception e) {
            Net.warn("SaraIconPacks", "load " + pack, e);
        }
    }

    /** For the settings' list: «بدون» first, then the installed packs. */
    static List<String[]> choices(Context c) {
        ArrayList<String[]> out = new ArrayList<>();
        out.add(new String[]{"", Lang.t("بدون حزمة (أيقونات التطبيقات الأصلية)")});
        for (Map.Entry<String, String> e : installed(c).entrySet()) out.add(new String[]{e.getKey(), e.getValue()});
        return out;
    }
}
