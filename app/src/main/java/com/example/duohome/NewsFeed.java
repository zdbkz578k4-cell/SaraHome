package com.example.duohome;

import android.content.SharedPreferences;
import android.text.Html;
import android.util.Xml;
import java.io.InputStream;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;
import org.xmlpull.v1.XmlPullParser;

/**
 * The news as the feeds send it (4.6.1-car): each headline with its time, the summary the source gives and its picture,
 * kept per source; and each source's health (when it last answered, and why it failed). Nothing is fetched from the
 * sites' pages: only their feeds.
 */
final class NewsFeed {
    /** Items kept per source. */
    static final int KEEP = 5;
    private static final int SUMMARY_MAX = 300;
    private static final Pattern IMG = Pattern.compile("<img[^>]+src=[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE);

    static final class Item {
        final String source;
        final String title;
        final String summary;
        final String image;
        final String link;
        final long time;

        Item(String source, String title, String summary, String image, String link, long time) {
            this.source = source;
            this.title = title;
            this.summary = summary;
            this.image = image;
            this.link = link;
            this.time = time;
        }

        JSONObject json() throws Exception {
            return new JSONObject().put("t", title).put("s", summary).put("i", image).put("l", link).put("p", time);
        }

        static Item from(String source, JSONObject o) {
            return new Item(source, o.optString("t"), o.optString("s"), o.optString("i"), o.optString("l"), o.optLong("p"));
        }
    }

    private NewsFeed() {
    }

    // ---------------------------------------------------------------- keys (all start with news_: not in the backup)

    static String itemsKey(String source) {
        return "news_items_" + source;
    }

    static String okKey(String source) {
        return "news_ok_" + source;
    }

    static String errKey(String source) {
        return "news_err_" + source;
    }

    // ---------------------------------------------------------------- reading a feed

    static List<Item> fetch(String source, String address, int most) throws Exception {
        // Read whole (at most 4 MB) through Net, then parsed: the XML declaration still picks the encoding.
        byte[] body = Net.fetch(address, 8000, 10000, 4_000_000, "application/rss+xml, application/xml, text/xml, */*").body;
        try (InputStream in = new java.io.ByteArrayInputStream(body)) {
            return parse(source, in, most);
        }
    }

    static List<Item> parse(String source, InputStream in, int most) throws Exception {
        ArrayList<Item> out = new ArrayList<>();
        HashSet<String> seen = new HashSet<>();
        XmlPullParser p = Xml.newPullParser();
        p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false);
        p.setInput(in, null);
        boolean inItem = false;
        String title = "";
        String raw = "";
        String content = "";
        String image = "";
        String link = "";
        long time = 0L;
        int ev = p.getEventType();
        while (ev != XmlPullParser.END_DOCUMENT && out.size() < most) {
            if (ev == XmlPullParser.START_TAG) {
                String tag = p.getName().toLowerCase(Locale.ROOT);
                if (tag.equals("item") || tag.equals("entry")) {
                    inItem = true;
                    title = raw = content = image = link = "";
                    time = 0L;
                } else if (inItem) {
                    switch (tag) {
                        case "title":
                            title = text(p);
                            break;
                        case "description":
                        case "summary":
                            raw = text(p);
                            break;
                        case "content:encoded":
                        case "content":
                            content = text(p);
                            break;
                        case "pubdate":
                        case "dc:date":
                        case "updated":
                        case "published":
                            if (time == 0L) time = date(text(p));
                            break;
                        case "link":
                            String href = p.getAttributeValue(null, "href");
                            link = href != null ? href : text(p);
                            break;
                        case "media:content":
                        case "media:thumbnail":
                        case "enclosure":
                            String url = p.getAttributeValue(null, "url");
                            String type = p.getAttributeValue(null, "type");
                            String medium = p.getAttributeValue(null, "medium");
                            boolean picture = (type == null && medium == null) || (type != null && type.startsWith("image"))
                                    || "image".equals(medium);
                            if (image.isEmpty() && url != null && picture) image = url.trim();
                            break;
                        default:
                            break;
                    }
                }
            } else if (ev == XmlPullParser.END_TAG) {
                String tag = p.getName().toLowerCase(Locale.ROOT);
                if ((tag.equals("item") || tag.equals("entry")) && inItem) {
                    inItem = false;
                    String t = clean(title);
                    if (t.length() > 6 && seen.add(t)) {
                        String html = raw.isEmpty() ? content : raw;
                        if (image.isEmpty()) {
                            Matcher m = IMG.matcher(html);
                            if (m.find()) image = m.group(1);
                        }
                        out.add(new Item(source, t, summary(html, t), image, link.trim(), time));
                    }
                }
            }
            ev = p.next();
        }
        return out;
    }

    /** The text of a tag; a tag holding other tags gives nothing rather than failing the feed. */
    private static String text(XmlPullParser p) {
        try {
            return p.nextText();
        } catch (Exception e) {
            return "";
        }
    }

    static long date(String value) {
        String v = value == null ? "" : value.trim();
        if (v.isEmpty()) return 0L;
        try {
            return ZonedDateTime.parse(v, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli();
        } catch (Exception ignored) {
        }
        try {
            return OffsetDateTime.parse(v).toInstant().toEpochMilli();
        } catch (Exception ignored) {
        }
        try {
            return java.time.Instant.parse(v).toEpochMilli();
        } catch (Exception ignored) {
        }
        return 0L;
    }

    static String clean(String html) {
        if (html == null || html.isEmpty()) return "";
        String plain = Html.fromHtml(html, Html.FROM_HTML_MODE_LEGACY).toString();
        return plain.replace(' ', ' ').replace("￼", "").replaceAll("\\s+", " ").trim();
    }

    /** The source's own summary, at most 300 letters, cut at a word; ended with dots when the source cut it mid-sentence. */
    static String summary(String html, String title) {
        String s = clean(html);
        if (s.equals(title)) return "";
        if (s.length() > SUMMARY_MAX) {
            int cut = s.lastIndexOf(' ', SUMMARY_MAX);
            s = s.substring(0, cut > 200 ? cut : SUMMARY_MAX).trim();
        }
        if (!s.isEmpty() && ".؟!»\"…".indexOf(s.charAt(s.length() - 1)) < 0) {
            s = s + "…";
        }
        return s;
    }

    // ---------------------------------------------------------------- keeping and reading back

    static void store(SharedPreferences.Editor ed, String source, List<Item> items) {
        JSONArray a = new JSONArray();
        for (int i = 0; i < items.size() && i < KEEP; i++) {
            try {
                a.put(items.get(i).json());
            } catch (Exception ignored) {
            }
        }
        ed.putString(itemsKey(source), a.toString());
    }

    static List<Item> load(SharedPreferences prefs, String source) {
        ArrayList<Item> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs.getString(itemsKey(source), "[]"));
            for (int i = 0; i < a.length(); i++) {
                out.add(Item.from(source, a.getJSONObject(i)));
            }
        } catch (Exception error) {
            Net.warn("NewsFeed.load " + source, error);
        }
        return out;
    }

    /**
     * Fetches every source given; records each one's health. Off the main thread. Returns whether any answered.
     */
    static boolean refresh(SharedPreferences prefs, List<NewsSources.Source> sources) {
        boolean any = false;
        SharedPreferences.Editor ed = prefs.edit();
        long now = System.currentTimeMillis();
        for (NewsSources.Source src : sources) {
            try {
                List<Item> items = fetch(src.id, src.url, KEEP);
                if (items.isEmpty()) {
                    ed.putString(errKey(src.id), L10n.t("الموجز فارغ أو بصيغة لا تُقرأ")).putLong("news_errt_" + src.id, now);
                    continue;
                }
                store(ed, src.id, items);
                ed.putLong(okKey(src.id), now).remove(errKey(src.id));
                any = true;
            } catch (Exception e) {
                ed.putString(errKey(src.id), reason(e)).putLong("news_errt_" + src.id, now);
            }
        }
        ed.apply();
        return any;
    }

    static String reason(Exception e) {
        String m = String.valueOf(e.getMessage());
        if (m.startsWith("HTTP 403") || m.startsWith("HTTP 401")) return L10n.t("رفض الموقع الطلب");
        if (m.startsWith("HTTP 404")) return L10n.t("عنوان الموجز لم يعد موجودًا");
        if (m.startsWith("HTTP ")) return L10n.t("ردّ الموقع بخطأ (") + m.substring(5) + ")";
        if (e instanceof java.net.UnknownHostException) return L10n.t("لا شبكة");
        if (e instanceof java.net.SocketTimeoutException) return L10n.t("لم يردّ الموقع في الوقت");
        return L10n.t("الموجز معطوب");
    }

    // ---------------------------------------------------------------- the order shown

    /**
     * The newest news across the sources, taken in turn so that a source publishing a batch at once does not fill the
     * card: the newest of each source first (the source with the newest item leading), then each one's second, and so on.
     */
    static List<Item> rotation(SharedPreferences prefs, List<NewsSources.Source> sources, int perSource, int most) {
        ArrayList<List<Item>> lists = new ArrayList<>();
        for (NewsSources.Source s : sources) {
            List<Item> items = load(prefs, s.id);
            Collections.sort(items, (a, b) -> Long.compare(b.time, a.time));
            if (!items.isEmpty()) lists.add(items.subList(0, Math.min(perSource, items.size())));
        }
        Collections.sort(lists, (a, b) -> Long.compare(b.get(0).time, a.get(0).time));
        ArrayList<Item> out = new ArrayList<>();
        HashSet<String> titles = new HashSet<>();
        for (int round = 0; round < perSource && out.size() < most; round++) {
            for (List<Item> l : lists) {
                if (round < l.size() && out.size() < most && titles.add(l.get(round).title)) {
                    out.add(l.get(round));
                }
            }
        }
        return out;
    }

    /** The newest time of a source's kept items, or 0. */
    static long newest(SharedPreferences prefs, String source) {
        long best = 0L;
        for (Item i : load(prefs, source)) best = Math.max(best, i.time);
        return best;
    }

    // ---------------------------------------------------------------- words

    /** «قبل 4 دقائق», «قبل ساعتين», «أمس»… in Arabic digits. */
    static String age(HomeActivity home, long time, long now) {
        return age(time, now);
    }

    static String age(long time, long now) {
        if (time <= 0L) return "";
        long m = Math.max(0L, (now - time) / 60000L);
        if (L10n.isEnglish()) {
            if (m < 1) return "now";
            if (m < 60) return m + " min ago";
            long hh = m / 60;
            if (hh < 24) return hh == 1 ? "1 hour ago" : hh + " hours ago";
            long dd = hh / 24;
            return dd == 1 ? "yesterday" : dd + " days ago";
        }
        if (m < 1) return L10n.t("الآن");
        if (m < 60) return L10n.t("قبل ") + count(m, L10n.t("دقيقة"), L10n.t("دقيقتين"), L10n.t("دقائق"));
        long h = m / 60;
        if (h < 24) return L10n.t("قبل ") + count(h, L10n.t("ساعة"), L10n.t("ساعتين"), L10n.t("ساعات"));
        long d = h / 24;
        if (d == 1) return L10n.t("أمس");
        return L10n.t("قبل ") + count(d, L10n.t("يوم"), L10n.t("يومين"), L10n.t("أيام"));
    }

    /** Arabic-Indic digits, as the rest of the screen, when the box speaks Arabic. */
    static String digits(String value) {
        if (value == null || !"ar".equals(Locale.getDefault().getLanguage())) return value == null ? "" : value;
        StringBuilder out = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            out.append(c >= '٠' && c <= '٩' ? (char) ('0' + (c - '٠')) : c); // 4.9.3-car: Western digits
        }
        return out.toString();
    }

    private static String count(long n, String one, String two, String few) {
        if (n == 1) return one;
        if (n == 2) return two;
        String digits = digits(String.valueOf(n));
        if (n <= 10) return digits + " " + few;
        return digits + " " + one;
    }

    /**
     * A source's state for the settings: {colour, words}. Green: when it last answered and how new its newest item is.
     * Red: why it failed. Grey: off, or not fetched yet.
     */
    static String[] health(SharedPreferences prefs, String source, boolean on, long now, java.text.DateFormat clock) {
        long ok = prefs.getLong(okKey(source), 0L);
        String err = prefs.getString(errKey(source), null);
        if (err != null) err = L10n.t(err);
        if (err != null && on) return new String[]{"red", err + (ok > 0 ? L10n.t(" · آخر نجاح ") + digits(clock.format(new java.util.Date(ok))) : L10n.t(" · لم يصل منه خبر"))};
        if (ok > 0) {
            long newest = newest(prefs, source);
            return new String[]{on ? "green" : "grey", L10n.t("آخر جلب ") + digits(clock.format(new java.util.Date(ok)))
                    + (newest > 0 ? L10n.t(" · أحدث خبر ") + age(newest, now) : "") + (on ? "" : L10n.t(" · متوقف"))};
        }
        if (err != null) return new String[]{"grey", L10n.t("متوقف · ") + err};
        return new String[]{"grey", on ? L10n.t("لم يُجلب بعد") : L10n.t("متوقف")};
    }

    /** Whether the summary only repeats the headline. */
    static boolean hasSummary(Item i) {
        return i.summary != null && i.summary.length() > 20;
    }
}
