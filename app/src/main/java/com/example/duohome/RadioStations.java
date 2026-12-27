package com.example.duohome;

import android.content.Context;
import java.util.ArrayList;
import java.util.List;

/**
 * The Arab radio stations of the car edition (4.6.2-car): forty stations whose streams answered when they were chosen,
 * grouped by country, each with its logo bundled in the app (res/drawable-nodpi/radio_&lt;id&gt;.webp) when one was found.
 * A station without a logo is drawn as a tile in its group's colour with its short name.
 */
final class RadioStations {
    static final int TAB_KSA = 1;
    static final int TAB_GULF = 2;
    static final int TAB_NEWS = 3;
    static final int TAB_SHAM = 4;
    static final int TAB_MAGHREB = 5;
    static final int TAB_QURAN = 6;
    static final int TAB_EGYPT = 7;

    /** The groups' names, by their number (0 is not used). */
    static final String[] TABS = {"", "السعودية", "الخليج", "الأخبار", "الشام والعراق", "المغرب العربي", "القرآن الكريم", "مصر"};
    /** The groups in the order the page shows them. */
    static final int[] ORDER = {TAB_KSA, TAB_GULF, TAB_NEWS, TAB_EGYPT, TAB_SHAM, TAB_MAGHREB, TAB_QURAN};
    /** The tile of a station without a logo: {light, dark} of its group. */
    static final int[][] COLORS = {
            {0xFFD9A445, 0xFF7A5718}, {0xFF2F8A62, 0xFF14523A}, {0xFF2F6FA8, 0xFF173D66}, {0xFFB0473F, 0xFF5E1F1C},
            {0xFF5B4BB0, 0xFF2C2366}, {0xFFB0663F, 0xFF5E321C}, {0xFFD9A445, 0xFF7A5718},
            {0xFF5B4BB0, 0xFF2C2366}};

    static final class Station {
        final String id;
        final String name;
        final String shortName;
        /** Under the name: who broadcasts it, or the country. */
        final String note;
        final int tab;
        final String url;

        Station(String id, String name, String shortName, String note, int tab, String url) {
            this.id = id;
            this.name = name;
            this.shortName = shortName;
            this.note = note;
            this.tab = tab;
            this.url = url;
        }
    }

    static final Station[] ALL = {
            new Station("saudia", "الإذاعة السعودية", "السعودية", "البرنامج العام", TAB_KSA, "https://live.kwikmotion.com/sbrksasaudiaradiolive/ksasaudiaradio/chunks.m3u8"),
            new Station("riyadh", "إذاعة الرياض", "الرياض", "هيئة الإذاعة والتلفزيون", TAB_KSA, "https://live.kwikmotion.com/sbrksariyadhradiolive/ksariyadhradio/chunks.m3u8"),
            new Station("jeddah", "إذاعة جدة", "جدة", "هيئة الإذاعة والتلفزيون", TAB_KSA, "https://live.kwikmotion.com/sbrksajeddahradiolive/ksajeddahradio/chunks.m3u8"),
            new Station("khuzama", "إذاعة خزامى", "خزامى", "هيئة الإذاعة والتلفزيون", TAB_KSA, "https://live.kwikmotion.com/sbrksakhuzamaradiolive/khuzama/chunks.m3u8"),
            new Station("mbcfm", "MBC FM", "MBC FM", "منوعات", TAB_KSA, "https://radio-mbcfm.mbc.net/radio-mbcfm_1.m3u8"),
            new Station("panorama", "بانوراما FM", "بانوراما", "منوعات", TAB_KSA, "https://radio-panoramafm.mbc.net/radio-panoramafm_1.m3u8"),
            new Station("alifalif", "ألف ألف FM", "ألف ألف", "منوعات", TAB_KSA, "https://alifalifjobs.com/radio/8000/AlifAlifLive.mp3"),
            new Station("emarat", "الإمارات FM", "الإمارات", "الإمارات", TAB_GULF, "https://admn-radio-cdn-lb.starzplayarabia.com/out/v1/admn_radio_enc/emarat_fm/emarat_fm_hls_nd/index.m3u8"),
            new Station("abudhabi", "أبوظبي FM", "أبوظبي", "الإمارات", TAB_GULF, "https://admn-radio-cdn-lb.starzplayarabia.com/out/v1/admn_radio_enc/abudhabi_fm/abudhabi_fm_hls_nd/index.m3u8"),
            new Station("khaleejiya", "الخليجية 100.9", "الخليجية", "الإمارات", TAB_GULF, "https://stream.radiojar.com/5wpf9e4erxquv"),
            new Station("kuwait", "إذاعة الكويت", "الكويت", "الكويت", TAB_GULF, "https://kwtkrdota.cdn.mangomolo.com/k1rdo/k1rdo.stream_aac/chunklist.m3u8"),
            new Station("qatar", "إذاعة قطر", "قطر", "قطر", TAB_GULF, "https://live.kwikmotion.com/qmcqatarradiolive/qatarradio/playlist.m3u8"),
            new Station("halafm", "هلا FM", "هلا", "عُمان", TAB_GULF, "https://listen-halafm.sharp-stream.com/halafmlow.mp3"),
            new Station("arabiya", "العربية FM", "العربية", "أخبار", TAB_NEWS, "https://fm.alarabiya.net/fm/myStream/playlist.m3u8"),
            new Station("skynews", "سكاي نيوز عربية", "سكاي نيوز", "أخبار", TAB_NEWS, "https://stream.skynewsarabia.com/hls/sna.m3u8"),
            new Station("jazeera", "الجزيرة", "الجزيرة", "أخبار", TAB_NEWS, "https://live-hls-audio-web-aja.getaj.net/VOICE-AJA/01.m3u8"),
            new Station("araby", "العربي", "العربي", "أخبار", TAB_NEWS, "https://l3.itworkscdn.net/alarabyradiolive/alarabyradio_audio/icecast.audio"),
            new Station("bbc", "بي بي سي عربي", "BBC", "أخبار", TAB_NEWS, "https://stream.live.vc.bbcmedia.co.uk/bbc_arabic_radio"),
            new Station("nogoum", "نجوم FM", "نجوم", "مصر", TAB_EGYPT, "https://stream.zeno.fm/qb1zvsykm98uv"),
            new Station("mega", "ميجا FM", "ميجا", "مصر", TAB_EGYPT, "https://megafm927.radioca.st/stream"),
            new Station("hits882", "راديو هيتس 88.2", "هيتس", "مصر", TAB_EGYPT, "https://radiohits882.radioca.st/;"),
            new Station("vdl", "صوت لبنان", "صوت لبنان", "لبنان", TAB_SHAM, "https://l3.itworkscdn.net/itwaudio/9054/stream"),
            new Station("sawtelghad", "صوت الغد", "صوت الغد", "لبنان", TAB_SHAM, "https://l3.itworkscdn.net/itwaudio/9030/stream/"),
            new Station("mazaj", "مزاج FM", "مزاج", "الأردن", TAB_SHAM, "https://mazajfm.ice.infomaniak.ch/mazajfm-192.mp3"),
            new Station("hayat", "حياة FM", "حياة", "الأردن", TAB_SHAM, "https://dc1.serverse.com/proxy/kjxwtpdt/stream"),
            new Station("raya", "راية FM", "راية", "فلسطين", TAB_SHAM, "https://rstream.hadara.ps/proxy/raya/stream"),
            new Station("sumer", "سومر FM", "سومر", "العراق", TAB_SHAM, "https://l3.itworkscdn.net/itwaudio/9012/stream"),
            new Station("damascus", "إذاعة دمشق", "دمشق", "سوريا", TAB_SHAM, "https://stream.damasradio.fm/radio"),
            new Station("medi1", "ميدي 1", "ميدي 1", "المغرب", TAB_MAGHREB, "https://cdn.live.easybroadcast.io/live/83_medi1radio-maghreb_8s9i4bn/playlist.m3u8"),
            new Station("hitradio", "هيت راديو", "هيت راديو", "المغرب", TAB_MAGHREB, "https://stream.zeno.fm/une3a02mb"),
            new Station("chada", "شدى FM", "شدى", "المغرب", TAB_MAGHREB, "https://stream.bodkas.com/playlist?id=chadafmradio"),
            // https on Infomaniak's streaming hosts (as mazajfm.ice.infomaniak.ch above); http fallback stays allowed in
            // network_security_config until this is confirmed on a device.
            new Station("aswat", "أصوات", "أصوات", "المغرب", TAB_MAGHREB, "https://broadcast.ice.infomaniak.ch/aswat-high.mp3"),
            new Station("mosaique", "موزاييك FM", "موزاييك", "تونس", TAB_MAGHREB, "https://radio.mosaiquefm.net/mosatarab"),
            new Station("diwan", "ديوان FM", "ديوان", "تونس", TAB_MAGHREB, "https://streaming.diwanfm.net/stream"),
            // Still cleartext: no https endpoint known for this host (allowed in network_security_config). Verify before changing.
            new Station("tunisie", "الإذاعة الوطنية التونسية", "تونس", "تونس", TAB_MAGHREB, "http://rtstream.tanitweb.com/nationale"),
            new Station("makkah", "إذاعة القرآن الكريم من مكة", "مكة", "هيئة الإذاعة والتلفزيون", TAB_QURAN, "https://stream.radiojar.com/4wqre23fytzuv"),
            new Station("cairoquran", "إذاعة القرآن الكريم من القاهرة", "القاهرة", "مصر", TAB_QURAN, "https://stream.radiojar.com/8s5u5tpdtwzuv"),
            new Station("sharjahquran", "إذاعة القرآن الكريم من الشارقة", "الشارقة", "الإمارات", TAB_QURAN, "https://l3.itworkscdn.net/smcquranlive/quranradiolive/icecast.audio"),
            new Station("kuwaitquran", "إذاعة القرآن الكريم من الكويت", "الكويت", "الكويت", TAB_QURAN, "https://radio.mp3islam.com/listen/quran_radio/radio.mp3"),
            new Station("omanquran", "إذاعة القرآن الكريم من عُمان", "عُمان", "عُمان", TAB_QURAN, "https://partwota.cdn.mgmlcdn.com/quranrdoorg/quranrdo.stream_aac/chunklist.m3u8"),
    };

    /** The favourites a new box starts with, in this order. */
    static final String DEFAULT_FAVS = "riyadh|makkah|mbcfm|arabiya|saudia|skynews";

    private RadioStations() {
    }

    static Station byId(String id) {
        for (Station s : ALL) {
            if (s.id.equals(id)) return s;
        }
        return null;
    }

    static List<Station> inTab(int tab) {
        List<Station> out = new ArrayList<>();
        for (Station s : ALL) {
            if (s.tab == tab) out.add(s);
        }
        return out;
    }

    /**
     * 5.2.0-car: the station's own colour, taken from its logo (the home's dial glows in it); 0 for a station whose logo
     * has none (black and white) or that has no logo: it then takes its group's colour.
     */
    static int brand(String id) {
        if (id == null) return 0;
        switch (id) {
            case "alifalif": return 0xFF2492CB;
            case "araby": return 0xFFC02E2D;
            case "aswat": return 0xFFD21822;
            case "bbc": return 0xFFB70000;
            case "cairoquran": return 0xFFE5B70F;
            case "chada": return 0xFFE50A10;
            case "diwan": return 0xFF02A0B6;
            case "hayat": return 0xFF036939;
            case "hitradio": return 0xFFD2212C;
            case "jazeera": return 0xFFC8A04A;
            case "jeddah": return 0xFF910E1A;
            case "khaleejiya": return 0xFF0983C9;
            case "khuzama": return 0xFF8B6FC0;
            case "kuwait": return 0xFF195094;
            case "kuwaitquran": return 0xFFB8963E;
            case "makkah": return 0xFFB8962E;
            case "mazaj": return 0xFF1DA5DE;
            case "mbcfm": return 0xFFE81F28;
            case "medi1": return 0xFFFC2402;
            case "nogoum": return 0xFF1A3058;
            case "raya": return 0xFFF48223;
            case "riyadh": return 0xFF0F7F4C;
            case "saudia": return 0xFF06598D;
            case "sawtelghad": return 0xFF143F81;
            case "skynews": return 0xFFDC2E31;
            case "sumer": return 0xFFE6042A;
            case "tunisie": return 0xFFE42C24;
            case "vdl": return 0xFF2F5B7E;
            default: return 0;
        }
    }

    /**
     * 5.9.0-car («علو واحد للإذاعات»): how loud the station is sent, in tenths of a LUFS, as measured in December 2026
     * (tools/radio/check.py); 0 for one that did not answer then.
     */
    static int loudness(String id) {
        switch (id) {
            case "saudia": return -341;
            case "riyadh": return -263;
            case "jeddah": return -311;
            case "khuzama": return -300;
            case "mbcfm": return -170;
            case "panorama": return -164;
            case "alifalif": return -163;
            case "emarat": return -152;
            case "abudhabi": return -155;
            case "khaleejiya": return -144;
            case "kuwait": return -211;
            case "qatar": return -144;
            case "halafm": return -117;
            case "arabiya": return -293;
            case "skynews": return -279;
            case "jazeera": return -228;
            case "araby": return -239;
            case "bbc": return -192;
            case "mega": return -203;
            case "hits882": return -133;
            case "vdl": return -204;
            case "sawtelghad": return -99;
            case "mazaj": return -144;
            case "hayat": return -140;
            case "raya": return -141;
            case "sumer": return -183;
            case "damascus": return -144;
            case "medi1": return -209;
            case "aswat": return -181;
            case "mosaique": return -81;
            case "diwan": return -109;
            case "tunisie": return -117;
            case "makkah": return -204;
            case "cairoquran": return -301;
            case "sharjahquran": return -226;
            case "kuwaitquran": return -142;
            case "omanquran": return -230;
            default: return 0;
        }
    }

    /** The bundled logo's drawable, or 0 when the station has none. */
    static int logo(Context context, String id) {
        return context.getResources().getIdentifier("radio_" + id, "drawable", context.getPackageName());
    }
}
