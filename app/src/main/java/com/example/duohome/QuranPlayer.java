package com.example.duohome;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.MediaPlayer;
import android.media.audiofx.LoudnessEnhancer;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;


import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Quran radio and recitation player of the Sara Home car edition.
 *
 * Supports:
 * - Live 24/7 Quran radio stations and fourteen reciters (114 surahs) from mp3quran.net
 * - Favorite reciters and radio stations
 * - A real pause that keeps the place, carrying on from the place after the network drops (a tunnel), and the
 *   place and length told to the car's media screen
 * - Surahs saved on the box for the road ({@link SurahDownloads}) play from the file
 * - The car khatma: surahs in order, trip after trip, and the place where the last recitation stopped
 * The place and the khatma are kept in a small file of their own ("quran_state"), not in the launcher's settings.
 */
final class QuranPlayer {
    static final int MODE_RADIO = 0;
    static final int MODE_SURAH = 1;
    /** 4.6.2-car: one of the Arab radio stations ({@link RadioStations}); live, like the Quran radios. */
    static final int MODE_FM = 2;
    /** 5.7.0-car: a sound file of a drive, a card or the box ({@link SoundFiles}). */
    static final int MODE_FILE = 3;

    /** A surah or a file: something with a place, held when paused (a live station stops instead). */
    boolean holds() {
        return mode == MODE_SURAH || mode == MODE_FILE;
    }

    static final int STATE_IDLE = 0;
    static final int STATE_BUFFERING = 1;
    static final int STATE_PLAYING = 2;
    static final int STATE_ERROR = 3;
    /** A surah held where it was; play carries on from there. */
    static final int STATE_PAUSED = 4;

    static final class RadioStation {
        final String name;
        final String url;

        RadioStation(String name, String url) {
            this.name = name;
            this.url = url;
        }
    }

    static final class Reciter {
        final String name;
        final String server;
        /** mp3quran's id of this recitation in its ayah timings (0: none), for the rear screen's ayah. */
        final int timingRead;

        Reciter(String name, String server, int timingRead) {
            this.name = name;
            this.server = server.endsWith("/") ? server : server + "/";
            this.timingRead = timingRead;
        }

        String surahUrl(int surahIndex1Based) {
            return server + String.format(Locale.US, "%03d.mp3", surahIndex1Based);
        }
    }

    interface Listener {
        void onQuranStateChanged();
    }

    static final String[] SURAHS = {
            "الفاتحة", "البقرة", "آل عمران", "النساء", "المائدة", "الأنعام", "الأعراف", "الأنفال", "التوبة", "يونس",
            "هود", "يوسف", "الرعد", "إبراهيم", "الحجر", "النحل", "الإسراء", "الكهف", "مريم", "طه",
            "الأنبياء", "الحج", "المؤمنون", "النور", "الفرقان", "الشعراء", "النمل", "القصص", "العنكبوت", "الروم",
            "لقمان", "السجدة", "الأحزاب", "سبأ", "فاطر", "يس", "الصافات", "ص", "الزمر", "غافر",
            "فصلت", "الشورى", "الزخرف", "الدخان", "الجاثية", "الأحقاف", "محمد", "الفتح", "الحجرات", "ق",
            "الذاريات", "الطور", "النجم", "القمر", "الرحمن", "الواقعة", "الحديد", "المجادلة", "الحشر", "الممتحنة",
            "الصف", "الجمعة", "المنافقون", "التغابن", "الطلاق", "التحريم", "الملك", "القلم", "الحاقة", "المعارج",
            "نوح", "الجن", "المزمل", "المدثر", "القيامة", "الإنسان", "المرسلات", "النبأ", "النازعات", "عبس",
            "التكوير", "الانفطار", "المطففين", "الانشقاق", "البروج", "الطارق", "الأعلى", "الغاشية", "الفجر", "البلد",
            "الشمس", "الليل", "الضحى", "الشرح", "التين", "العلق", "القدر", "البينة", "الزلزلة", "العاديات",
            "القارعة", "التكاثر", "العصر", "الهمزة", "الفيل", "قريش", "الماعون", "الكوثر", "الكافرون", "النصر",
            "المسد", "الإخلاص", "الفلق", "الناس"
    };

    /** 4.8.1: the surahs' names in English (common transliteration), shown when the launcher is in English. */
    static final String[] SURAHS_EN = {
            "Al-Fatihah", "Al-Baqarah", "Al-Imran", "An-Nisa", "Al-Ma'idah", "Al-An'am", "Al-A'raf", "Al-Anfal", "At-Tawbah", "Yunus",
            "Hud", "Yusuf", "Ar-Ra'd", "Ibrahim", "Al-Hijr", "An-Nahl", "Al-Isra", "Al-Kahf", "Maryam", "Ta-Ha",
            "Al-Anbiya", "Al-Hajj", "Al-Mu'minun", "An-Nur", "Al-Furqan", "Ash-Shu'ara", "An-Naml", "Al-Qasas", "Al-Ankabut", "Ar-Rum",
            "Luqman", "As-Sajdah", "Al-Ahzab", "Saba", "Fatir", "Ya-Sin", "As-Saffat", "Sad", "Az-Zumar", "Ghafir",
            "Fussilat", "Ash-Shura", "Az-Zukhruf", "Ad-Dukhan", "Al-Jathiyah", "Al-Ahqaf", "Muhammad", "Al-Fath", "Al-Hujurat", "Qaf",
            "Adh-Dhariyat", "At-Tur", "An-Najm", "Al-Qamar", "Ar-Rahman", "Al-Waqi'ah", "Al-Hadid", "Al-Mujadilah", "Al-Hashr", "Al-Mumtahanah",
            "As-Saff", "Al-Jumu'ah", "Al-Munafiqun", "At-Taghabun", "At-Talaq", "At-Tahrim", "Al-Mulk", "Al-Qalam", "Al-Haqqah", "Al-Ma'arij",
            "Nuh", "Al-Jinn", "Al-Muzzammil", "Al-Muddaththir", "Al-Qiyamah", "Al-Insan", "Al-Mursalat", "An-Naba", "An-Nazi'at", "Abasa",
            "At-Takwir", "Al-Infitar", "Al-Mutaffifin", "Al-Inshiqaq", "Al-Buruj", "At-Tariq", "Al-A'la", "Al-Ghashiyah", "Al-Fajr", "Al-Balad",
            "Ash-Shams", "Al-Layl", "Ad-Duha", "Ash-Sharh", "At-Tin", "Al-Alaq", "Al-Qadr", "Al-Bayyinah", "Az-Zalzalah", "Al-Adiyat",
            "Al-Qari'ah", "At-Takathur", "Al-Asr", "Al-Humazah", "Al-Fil", "Quraysh", "Al-Ma'un", "Al-Kawthar", "Al-Kafirun", "An-Nasr",
            "Al-Masad", "Al-Ikhlas", "Al-Falaq", "An-Nas"
    };

    /** The surah's name (index 0..113) in the launcher's language. */
    static String surah(int index) {
        int i = Math.max(0, Math.min(SURAHS.length - 1, index));
        return L10n.isEnglish() ? SURAHS_EN[i] : SURAHS[i];
    }

    private static final String PREF_MODE = "tv_quran_mode";
    /** The Quran's mode (its radio or a surah) when a station took its place: «القرآن» on the home goes back to it. */
    private static final String PREF_QURAN_LAST = "tv_quran_last";
    private static final String PREF_RADIO_IDX = "tv_quran_radio_idx";
    private static final String PREF_RADIO_URL = "tv_quran_radio_url";
    private static final String PREF_RECITER_IDX = "tv_quran_reciter_idx";
    private static final String PREF_RECITER_SERVER = "tv_quran_reciter_server";
    private static final String PREF_SURAH_NUM = "tv_quran_surah_num";
    private static final String PREF_FAV_RADIOS = "tv_quran_fav_radios";
    private static final String PREF_FAV_RECITERS = "tv_quran_fav_reciters";
    private static final String PREF_FM_ID = "radio_fm_id";
    /** What the dial was on before a file: it goes back there when the files' drive is taken out. */
    private static final String PREF_BEFORE_FILE = "sound_before";
    private static final String PREF_FM_FAVS = "radio_fm_favs";
    /** The stations heard last, the newest first: a station's id, or the address of one of the Quran radios. */
    private static final String PREF_RECENT = "radio_recent";
    private static final int RECENT_KEPT = 8;

    private static final String FALLBACK_RADIO_URL = "https://backup.qurango.net/radio/mix";
    /** A pause longer than this frees the player (memory, connection); the place stays for the resume. */
    private static final long PAUSE_RELEASE_MS = 10L * 60000L;
    private static final long SAVE_EVERY_MS = 10000L;
    private static final long BUFFER_TIMEOUT_MS = 12000L;

    private final Context appContext;
    private final SharedPreferences prefs;
    /** The place, the last stop and the khatma: a few hundred bytes written every ten seconds while a surah plays. */
    final SharedPreferences place;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final List<RadioStation> radios = new ArrayList<>();
    private final List<Reciter> reciters = new ArrayList<>();
    private final Set<String> favRadioUrls = new LinkedHashSet<>();
    private final Set<String> favReciterServers = new LinkedHashSet<>();
    /** The favourite stations in the driver's order: the order of «السابق والتالي» and the wheel's keys. */
    private final List<String> fmFavs = new ArrayList<>();
    private String fmId;

    /** The files there are; the file chosen, by its key, with its name and its note while its drive is not read yet. */
    private SoundFiles files;
    private String fileKey, fileTitle, fileNote;
    /** Files in a row that could not be played: after a few the player stops trying. */
    private int badFiles;

    private Listener listener;
    private MediaPlayer player;
    private final AudioManager audioManager;
    private AudioFocusRequest focusRequest;
    /** Lowered while another app's voice speaks over the Quran, or while the home's own says a turn. */
    private boolean ducked, hushed;

    /** «علو واحد للإذاعات» (the approved mockup): every station is heard as loud as this, in tenths of a LUFS. */
    static final String PREF_EVEN = "radio_even";
    private static final int EVEN = -200;
    /** Android's loudness effect, for a station that has to be raised; one that has to be lowered needs only {@link #lowered}. */
    private LoudnessEnhancer raised;
    private float lowered = 1f;
    private boolean noisyRegistered;
    private int mode;
    private int radioIndex;
    private int reciterIndex;
    private int surahNumber;
    private int state = STATE_IDLE;
    private String activeStreamUrl;
    /** Where to start the next stream from (ms): the place after a pause, a drop or a resume. */
    private int pendingSeekMs;
    /** The last place known while the player played, kept for a drop that leaves no player to ask. */
    private int lastKnownMs;
    private int lastKnownDurationMs;
    private int streamRetryCount;
    /** Held by a call or the voice assistant (a transient focus loss): carry on when the focus comes back. */
    private boolean pausedForTransientLoss;
    /** After the stream drops (a tunnel, no coverage): try again after these waits, then give up. */
    private static final long[] RECONNECT_DELAYS_MS = {5000L, 15000L, 30000L, 60000L, 60000L, 120000L};
    private int reconnectAttempts;
    /** A reconnect is waiting on the handler (the playback service stays meanwhile). */
    private boolean reconnectScheduled;
    private final Runnable reconnect = this::tryReconnect;
    private final Runnable pauseRelease = () -> {
        if (state == STATE_PAUSED && player != null) {
            savePlace();
            releaseMediaPlayer();
        }
    };
    private final Runnable placeSaver = new Runnable() {
        @Override public void run() {
            if (state == STATE_PLAYING && holds()) {
                savePlace();
                main.postDelayed(this, SAVE_EVERY_MS);
            }
        }
    };
    /** Lets the steering-wheel buttons and the car's media screen control the Quran, also behind other apps. */
    private MediaSession session;
    private final Runnable bufferWatchdog = () -> {
        if (state == STATE_BUFFERING) {
            handleStreamFailure();
        }
    };

    private final AudioManager.OnAudioFocusChangeListener focusListener = focusChange -> main.post(() -> onFocusChange(focusChange));

    private void onFocusChange(int focusChange) {
        if (focusChange == AudioManager.AUDIOFOCUS_LOSS) {
            // Another app plays now (music, video): a surah is held at its place, a radio stops.
            if (holds() && state == STATE_PLAYING) {
                pause();
            } else {
                stop();
            }
        } else if (focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
            // A call or the voice assistant: hold on to the focus and carry on when it ends.
            if (player == null || !isPlayingOrBuffering()) return;
            pausedForTransientLoss = true;
            main.removeCallbacks(bufferWatchdog);
            if (holds() && state == STATE_PLAYING) {
                try { player.pause(); } catch (Exception ignored) {}
            } else {
                // A live radio is joined again afresh rather than resumed from a stale buffer.
                releaseMediaPlayer();
            }
            main.removeCallbacks(placeSaver);
            state = (holds() && player != null) ? STATE_PAUSED : STATE_IDLE;
            notifyChanged();
        } else if (focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) {
            // A navigation prompt. Since Android 8 the system lowers music (an FM station) by itself, but never
            // speech content (the Quran): lower that here, so the prompt is heard over it and nothing is lost.
            if (mode != MODE_FM && mode != MODE_FILE) {
                ducked = true;
                volume();
            }
        } else if (focusChange == AudioManager.AUDIOFOCUS_GAIN) {
            ducked = false;
            volume();
            if (pausedForTransientLoss) {
                pausedForTransientLoss = false;
                if (player != null && holds()) {
                    try {
                        player.start();
                        state = STATE_PLAYING;
                        main.removeCallbacks(placeSaver);
                        main.postDelayed(placeSaver, SAVE_EVERY_MS);
                        notifyChanged();
                        return;
                    } catch (Exception ignored) {
                    }
                }
                startStream(activeStreamUrl);
            }
        }
    }

    /**
     * The home's own voice says a turn (TurnVoice): what plays goes down meanwhile. The radio's music too, which the
     * system lowers for another app's voice only.
     */
    void hush(boolean on) {
        hushed = on;
        volume();
    }

    /** How much louder a station is to be made, in tenths of a dB; below 0 for one that is sent too loud. */
    static int evenBy(String station) {
        int sent = RadioStations.loudness(station);
        return sent == 0 ? 0 : EVEN - sent;
    }

    /** The station that plays, raised or lowered to the loudness of them all; also when the setting is changed. */
    void level() {
        unraise();
        int by = mode == MODE_FM && prefs.getBoolean(PREF_EVEN, true) ? evenBy(fmStation().id) : 0;
        lowered = by < 0 ? (float) Math.pow(10, by / 200.0) : 1f;
        if (player == null) return;
        if (by > 0) {
            try {
                raised = new LoudnessEnhancer(player.getAudioSessionId());
                raised.setTargetGain(by * 10); // it takes hundredths of a dB, and holds the peaks back itself
                raised.setEnabled(true);
            } catch (RuntimeException e) {
                Net.warn("radio level", e); // a box without the effect: the station stays as it is sent
            }
        }
        if (mode == MODE_FM) android.util.Log.i(Net.TAG, "radio level: " + fmStation().id + " " + by / 10f + " dB");
        volume();
    }

    private void unraise() {
        if (raised == null) return;
        try { raised.release(); } catch (Exception ignored) {}
        raised = null;
    }

    private void volume() {
        if (player == null) return;
        float v = (ducked || hushed ? 0.20f : 1f) * lowered;
        try { player.setVolume(v, v); } catch (Exception ignored) {}
    }

    private final BroadcastReceiver noisyReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (AudioManager.ACTION_AUDIO_BECOMING_NOISY.equals(intent.getAction())) {
                if (holds() && state == STATE_PLAYING) {
                    pause();
                } else {
                    stop();
                }
            }
        }
    };

    QuranPlayer(Context context, SharedPreferences prefs) {
        this.appContext = context.getApplicationContext();
        this.prefs = prefs;
        this.place = appContext.getSharedPreferences("quran_state", Context.MODE_PRIVATE);
        this.audioManager = (AudioManager) this.appContext.getSystemService(Context.AUDIO_SERVICE);
        seedDefaults();
        loadFavorites();
        mode = prefs.getInt(PREF_MODE, MODE_RADIO);
        fileKey = place.getString("file_key", "");
        fileTitle = place.getString("file_title", "");
        fileNote = place.getString("file_note", "");
        if (mode == MODE_FILE && fileKey.isEmpty() || mode < MODE_RADIO || mode > MODE_FILE) mode = MODE_RADIO;
        fmId = prefs.getString(PREF_FM_ID, "riyadh");
        if (RadioStations.byId(fmId) == null) fmId = "riyadh";
        radioIndex = resolveRadioIndex(prefs.getString(PREF_RADIO_URL, ""), prefs.getInt(PREF_RADIO_IDX, 0));
        reciterIndex = resolveReciterIndex(prefs.getString(PREF_RECITER_SERVER, ""), prefs.getInt(PREF_RECITER_IDX, 0));
        surahNumber = clamp(prefs.getInt(PREF_SURAH_NUM, 1), 1, 114);
    }

    private void seedDefaults() {
        radios.add(new RadioStation(L10n.t("إذاعة القرآن الكريم — تلاوات متنوعة"), "https://backup.qurango.net/radio/mix"));
        radios.add(new RadioStation(L10n.t("إذاعة الشيخ ماهر المعيقلي"), "https://backup.qurango.net/radio/maher"));
        radios.add(new RadioStation(L10n.t("إذاعة الشيخ مشاري العفاسي"), "https://backup.qurango.net/radio/mishary_alafasi"));
        radios.add(new RadioStation(L10n.t("إذاعة الشيخ عبدالرحمن السديس"), "https://backup.qurango.net/radio/abdulrahman_alsudaes"));
        radios.add(new RadioStation(L10n.t("إذاعة الشيخ سعود الشريم"), "https://backup.qurango.net/radio/saud_alshuraim"));
        radios.add(new RadioStation(L10n.t("إذاعة الشيخ ياسر الدوسري"), "https://backup.qurango.net/radio/yasser_aldosari"));
        radios.add(new RadioStation(L10n.t("إذاعة الشيخ ناصر القطامي"), "https://backup.qurango.net/radio/nasser_alqatami"));
        radios.add(new RadioStation(L10n.t("إذاعة الشيخ سعد الغامدي"), "https://backup.qurango.net/radio/saad_alghamdi"));
        radios.add(new RadioStation(L10n.t("إذاعة الشيخ عبدالباسط عبدالصمد"), "https://backup.qurango.net/radio/abdulbasit_abdulsamad_mojawwad"));
        radios.add(new RadioStation(L10n.t("إذاعة الشيخ محمد صديق المنشاوي"), "https://backup.qurango.net/radio/mohammed_siddiq_alminshawi"));
        radios.add(new RadioStation(L10n.t("إذاعة الشيخ محمود خليل الحصري"), "https://backup.qurango.net/radio/mahmoud_khalil_alhussary"));
        radios.add(new RadioStation(L10n.t("إذاعة التفسير المختصر"), "https://backup.qurango.net/radio/tafseer"));

        // 4.8.1-car: the famous reciters only (the owner's list): المعيقلي، العفاسي، السديس، الشريم، الدوسري، القطامي،
        // الغامدي، عبدالباسط، المنشاوي، الحصري، العجمي. بندر بليلة وإدريس أبكر وعبدالله الجهني were taken out; a saved
        // choice of one of them falls back to the first reciter, and their stars are dropped from the favourites.
        // The last number is mp3quran's ayah-timing id of the same file each server sends (0: it has none).
        reciters.add(new Reciter(L10n.t("ماهر المعيقلي"), "https://server12.mp3quran.net/maher/", 0));
        reciters.add(new Reciter(L10n.t("مشاري راشد العفاسي"), "https://server8.mp3quran.net/afs/", 123));
        reciters.add(new Reciter(L10n.t("عبدالرحمن السديس"), "https://server11.mp3quran.net/sds/", 54));
        reciters.add(new Reciter(L10n.t("سعود الشريم"), "https://server7.mp3quran.net/shur/", 31));
        reciters.add(new Reciter(L10n.t("ياسر الدوسري"), "https://server11.mp3quran.net/yasser/", 92));
        reciters.add(new Reciter(L10n.t("ناصر القطامي"), "https://server6.mp3quran.net/qtm/", 86));
        reciters.add(new Reciter(L10n.t("سعد الغامدي"), "https://server7.mp3quran.net/s_gmd/", 30));
        reciters.add(new Reciter(L10n.t("عبدالباسط عبدالصمد"), "https://server7.mp3quran.net/basit/", 53));
        reciters.add(new Reciter(L10n.t("محمد صديق المنشاوي"), "https://server10.mp3quran.net/minsh/", 112));
        reciters.add(new Reciter(L10n.t("محمود خليل الحصري"), "https://server13.mp3quran.net/husr/", 118));
        reciters.add(new Reciter(L10n.t("أحمد العجمي"), "https://server10.mp3quran.net/ajm/", 5));
    }

    private void loadFavorites() {
        for (String s : prefs.getString(PREF_FAV_RADIOS, "").split("\\|")) {
            if (!s.isEmpty() && radioKnown(s)) favRadioUrls.add(s);
        }
        for (String s : prefs.getString(PREF_FAV_RECITERS, "").split("\\|")) {
            if (!s.isEmpty() && reciterByServer(s) >= 0) favReciterServers.add(s); // a removed reciter's star goes
        }
        for (String s : prefs.getString(PREF_FM_FAVS, RadioStations.DEFAULT_FAVS).split("\\|")) {
            if (!s.isEmpty() && RadioStations.byId(s) != null && !fmFavs.contains(s)) fmFavs.add(s);
        }
    }

    private void saveFavorites() {
        prefs.edit()
                .putString(PREF_FAV_RADIOS, TextUtils.join("|", favRadioUrls))
                .putString(PREF_FAV_RECITERS, TextUtils.join("|", favReciterServers))
                .putString(PREF_FM_FAVS, TextUtils.join("|", fmFavs))
                .apply();
    }

    boolean isCurrentFavorite() {
        if (mode == MODE_FILE) return false;
        if (mode == MODE_FM) return fmFavs.contains(fmId);
        if (mode == MODE_RADIO) {
            return favRadioUrls.contains(radios.get(clamp(radioIndex, 0, radios.size() - 1)).url);
        }
        return favReciterServers.contains(reciters.get(clamp(reciterIndex, 0, reciters.size() - 1)).server);
    }

    boolean isRadioFavorite(RadioStation r) {
        return r != null && favRadioUrls.contains(r.url);
    }

    boolean isReciterFavorite(Reciter r) {
        return r != null && favReciterServers.contains(r.server);
    }

    void toggleRadioFavorite(RadioStation r) {
        if (!favRadioUrls.remove(r.url)) favRadioUrls.add(r.url);
        saveFavorites();
        notifyChanged();
    }

    void toggleReciterFavorite(Reciter r) {
        if (!favReciterServers.remove(r.server)) favReciterServers.add(r.server);
        saveFavorites();
        notifyChanged();
    }

    // ---------------------------------------------------------------- the Arab radio stations (4.6.2-car)

    String fmId() { return fmId; }

    RadioStations.Station fmStation() {
        RadioStations.Station st = RadioStations.byId(fmId);
        return st != null ? st : RadioStations.ALL[0];
    }

    List<String> fmFavorites() { return fmFavs; }

    boolean isFmFavorite(String id) { return fmFavs.contains(id); }

    /** Adds the station at the end of the favourites, or takes it out; returns whether it is now a favourite. */
    boolean toggleFmFavorite(String id) {
        boolean added;
        if (fmFavs.remove(id)) {
            added = false;
        } else {
            fmFavs.add(id);
            added = true;
        }
        saveFavorites();
        notifyChanged();
        return added;
    }

    /** Moves a favourite one place earlier (toward the start of «السابق والتالي»). */
    void moveFmFavoriteEarlier(String id) {
        int i = fmFavs.indexOf(id);
        if (i > 0) {
            fmFavs.remove(i);
            fmFavs.add(i - 1, id);
            saveFavorites();
            notifyChanged();
        }
    }

    /** «المفضلة 2 من 6», or the station's note when it is not a favourite. */
    String fmPlace() {
        int i = fmFavs.indexOf(fmId);
        if (i < 0) return fmStation().note;
        return L10n.local(L10n.t("المفضلة ") + (i + 1) + L10n.t(" من ") + fmFavs.size());
    }

    List<String> recentStations() {
        List<String> out = new ArrayList<>();
        for (String s : prefs.getString(PREF_RECENT, "").split("\\|")) {
            if (!s.isEmpty()) out.add(s);
        }
        return out;
    }

    private void remember(String station) {
        List<String> last = recentStations();
        last.remove(station);
        last.add(0, station);
        if (last.size() > RECENT_KEPT) last = last.subList(0, RECENT_KEPT);
        prefs.edit().putString(PREF_RECENT, TextUtils.join("|", last)).apply();
    }

    void selectFm(String id, boolean autoPlay) {
        if (RadioStations.byId(id) == null) return;
        if (mode != MODE_FM) {
            keepPlace();
            if (mode != MODE_FILE) prefs.edit().putInt(PREF_QURAN_LAST, mode).apply();
        }
        mode = MODE_FM;
        fmId = id;
        prefs.edit().putInt(PREF_MODE, mode).putString(PREF_FM_ID, fmId).apply();
        if (autoPlay) {
            remember(id);
            playCurrent();
        } else {
            notifyChanged();
        }
    }

    boolean toggleCurrentFavorite() {
        if (mode == MODE_FILE) return false;
        if (mode == MODE_FM) return toggleFmFavorite(fmId);
        boolean nowFav;
        if (mode == MODE_RADIO) {
            String url = radios.get(clamp(radioIndex, 0, radios.size() - 1)).url;
            if (favRadioUrls.contains(url)) {
                favRadioUrls.remove(url);
                nowFav = false;
            } else {
                favRadioUrls.add(url);
                nowFav = true;
            }
        } else {
            String server = reciters.get(clamp(reciterIndex, 0, reciters.size() - 1)).server;
            if (favReciterServers.contains(server)) {
                favReciterServers.remove(server);
                nowFav = false;
            } else {
                favReciterServers.add(server);
                nowFav = true;
            }
        }
        saveFavorites();
        notifyChanged();
        return nowFav;
    }

    // ---------------------------------------------------------------- the sound files (5.7.0-car)

    void setFiles(SoundFiles files) {
        this.files = files;
    }

    String fileKey() { return fileKey; }

    /** The file chosen, when its drive is there. */
    private SoundFiles.Track file() {
        return files == null ? null : files.byKey(fileKey);
    }

    /** «ملفات الصوت» on the home: the file heard last from where it stopped, or the first there is. */
    void playFiles() {
        if (mode == MODE_FILE) {
            if (!isPlayingOrBuffering()) togglePlayPause();
            return;
        }
        if (files == null || files.tracks().isEmpty()) return;
        SoundFiles.Track last = file();
        choose(last != null ? last : files.tracks().get(0));
        playCurrent();
    }

    /** A file touched on the page: it plays from its start; the one already chosen carries on. */
    void selectFile(SoundFiles.Track t) {
        if (mode == MODE_FILE && t.key.equals(fileKey)) {
            if (!isPlayingOrBuffering()) togglePlayPause();
            return;
        }
        if (t.key.equals(fileKey)) place.edit().putInt("file_pos", 0).apply();
        choose(t);
        playCurrent();
    }

    private void choose(SoundFiles.Track t) {
        keepPlace();
        if (mode != MODE_FILE) {
            SharedPreferences.Editor e = prefs.edit().putInt(PREF_BEFORE_FILE, mode);
            if (mode != MODE_FM) e.putInt(PREF_QURAN_LAST, mode);
            e.putInt(PREF_MODE, MODE_FILE).apply();
            mode = MODE_FILE;
        }
        SharedPreferences.Editor e = place.edit().putString("file_title", t.title).putString("file_note", t.note());
        if (!t.key.equals(fileKey)) e.putString("file_key", t.key).putInt("file_pos", 0).putInt("file_dur", 0);
        e.apply();
        fileKey = t.key;
        fileTitle = t.title;
        fileNote = t.note();
    }

    /** Where the chosen file was left; its start when it had been heard to its end. */
    private int filePlace() {
        int at = place.getInt("file_pos", 0), all = place.getInt("file_dur", 0);
        return all > 0 && at > all - 3000 ? 0 : at;
    }

    /** The files there are changed (a drive came or went): a file whose drive is out is left quietly, its place kept. */
    void filesChanged() {
        if (mode != MODE_FILE || files == null || !files.scanned()) return;
        final SoundFiles.Track t = file();
        if (t != null) {
            fileNote = t.note();
            return;
        }
        final String gone = fileKey, uri = activeStreamUrl;
        if (!isPlayingOrBuffering() || uri == null) {
            leaveFiles();
            return;
        }
        // Still heard while the list lost it (Android reads the card again): only what no longer opens is stopped.
        io.execute(() -> {
            boolean there = files.opens(uri);
            main.post(() -> {
                if (!there && mode == MODE_FILE && gone.equals(fileKey)) leaveFiles();
            });
        });
    }

    private void leaveFiles() {
        keepPlace();
        releaseAll();
        mode = prefs.getInt(PREF_BEFORE_FILE, MODE_RADIO);
        if (mode < MODE_RADIO || mode > MODE_FM) mode = MODE_RADIO;
        prefs.edit().putInt(PREF_MODE, mode).apply();
        lastKnownMs = 0;
        lastKnownDurationMs = 0;
        state = STATE_IDLE;
        notifyChanged();
    }

    /** A file that would not play or broke off: once more from its place; then the next one, or a stop if its drive is out. */
    private void fileFailed() {
        final SoundFiles.Track t = file();
        final int at = lastKnownMs; // a player that broke off tells 0
        if (at > 0) place.edit().putInt("file_pos", at).apply();
        if (t != null && streamRetryCount == 0 && at > 0) {
            streamRetryCount = 1;
            pendingSeekMs = at;
            startStream(t.uri);
            return;
        }
        releasePlayer();
        state = STATE_IDLE;
        notifyChanged();
        if (t == null) return;
        io.execute(() -> {
            boolean there = files.opens(t.uri);
            main.post(() -> {
                if (mode != MODE_FILE || !t.key.equals(fileKey) || state != STATE_IDLE) return;
                if (!there) {
                    files.rescan(0L);
                    return;
                }
                L10n.toast(appContext, L10n.t("تعذر تشغيل الملف") + ": " + t.title, android.widget.Toast.LENGTH_LONG).show();
                if (++badFiles < 3 && files.tracks().size() > 1) skip(true);
                else badFiles = 0;
            });
        });
    }

    // ---------------------------------------------------------------- Catalog

    // Curated famous reciters & radios only — no remote catalog flood.

    void setListener(Listener listener) {
        this.listener = listener;
    }

    int mode() { return mode; }
    int state() { return state; }
    boolean isPlayingOrBuffering() { return state == STATE_PLAYING || state == STATE_BUFFERING; }
    boolean isPaused() { return state == STATE_PAUSED; }
    Reciter currentReciter() { return reciters.get(clamp(reciterIndex, 0, reciters.size() - 1)); }
    List<RadioStation> radios() { return radios; }
    List<Reciter> reciters() { return reciters; }
    int radioIndex() { return radioIndex; }
    int reciterIndex() { return reciterIndex; }
    int surahNumber() { return surahNumber; }

    String currentTitle() {
        if (mode == MODE_FILE) return fileTitle;
        if (mode == MODE_FM) return fmStation().name;
        if (mode == MODE_RADIO) {
            return radios.get(clamp(radioIndex, 0, radios.size() - 1)).name;
        }
        return L10n.t("سورة ") + surah(clamp(surahNumber - 1, 0, SURAHS.length - 1));
    }

    String currentSubtitle() {
        if (mode == MODE_FILE) return fileNote;
        if (mode == MODE_FM) return fmPlace();
        if (mode == MODE_RADIO) {
            return L10n.t("إذاعة مباشرة 24 ساعة");
        }
        return L10n.t("القارئ: ") + reciters.get(clamp(reciterIndex, 0, reciters.size() - 1)).name;
    }

    void togglePlayPause() {
        if (state == STATE_PLAYING && holds()) {
            pause();
        } else if (state == STATE_PLAYING || state == STATE_BUFFERING) {
            stop();
        } else if (state == STATE_PAUSED) {
            resume();
        } else {
            playCurrent();
        }
    }

    /** Holds a surah where it is (a radio, being live, stops). After ten minutes the player itself is freed. */
    void pause() {
        if (!holds() || player == null || state != STATE_PLAYING) {
            stop();
            return;
        }
        try {
            player.pause();
        } catch (Exception e) {
            stop();
            return;
        }
        savePlace();
        main.removeCallbacks(placeSaver);
        main.removeCallbacks(reconnect);
        registerNoisy(false);
        abandonAudioFocus();
        state = STATE_PAUSED;
        main.removeCallbacks(pauseRelease);
        main.postDelayed(pauseRelease, PAUSE_RELEASE_MS);
        notifyChanged();
    }

    /** Carries on from where the pause held it, or from the kept place when the player was freed meanwhile. */
    void resume() {
        main.removeCallbacks(pauseRelease);
        if (state != STATE_PAUSED) {
            playCurrent();
            return;
        }
        if (player != null && requestAudioFocus()) {
            registerNoisy(true);
            try {
                player.start();
                state = STATE_PLAYING;
                main.removeCallbacks(placeSaver);
                main.postDelayed(placeSaver, SAVE_EVERY_MS);
                notifyChanged();
                return;
            } catch (Exception ignored) {
            }
        }
        startItem(mode == MODE_FILE ? filePlace() : place.getInt("pos", 0));
    }

    /** Where the recitation is now, in milliseconds (0 when not known). */
    int positionMs() {
        if (player != null && (state == STATE_PLAYING || state == STATE_PAUSED)) {
            try {
                lastKnownMs = player.getCurrentPosition();
            } catch (Exception ignored) {
            }
        }
        return lastKnownMs;
    }

    /** The length of the surah or file playing, in milliseconds (0 when not known, and always for a radio). */
    int durationMs() {
        if (!holds()) return 0;
        if (player != null && (state == STATE_PLAYING || state == STATE_PAUSED)) {
            try {
                int d = player.getDuration();
                if (d > 0) lastKnownDurationMs = d;
            } catch (Exception ignored) {
            }
        }
        return lastKnownDurationMs;
    }

    /** Moves a playing or paused surah or file by whole seconds; false for a station or when nothing is loaded. */
    boolean stepBy(int seconds) {
        if (!holds() || !(isPlayingOrBuffering() || isPaused())) return false;
        int d = durationMs();
        if (d <= 0) return false;
        seekTo(Math.max(0, Math.min(d - 1000, positionMs() + seconds * 1000)));
        return true;
    }

    /** Moves within the surah or the file (the bar of the library and of the files' page, the car's media screen). */
    void seekTo(int ms) {
        if (!holds()) return;
        int target = Math.max(0, ms);
        if (player != null && (state == STATE_PLAYING || state == STATE_PAUSED)) {
            try {
                player.seekTo(target);
                lastKnownMs = target;
                savePlace();
                notifyChanged();
                return;
            } catch (Exception ignored) {
            }
        }
        lastKnownMs = target;
        place.edit().putInt(mode == MODE_FILE ? "file_pos" : "pos", target).apply();
    }

    /**
     * The one "next / previous" of the card's buttons, the steering wheel and the car's media screen: the next surah
     * of the mushaf with a surah, the next station with a radio. (The favourites only order the lists.)
     */
    void skip(boolean next) {
        if (mode == MODE_FM) {
            List<String> ring = fmRing();
            if (ring.size() > 1) {
                int i = ring.indexOf(fmId);
                selectFm(ring.get((i + (next ? 1 : -1) + ring.size()) % ring.size()), true);
            }
            return;
        }
        if (mode == MODE_FILE) {
            SoundFiles.Track t = fileBeside(next ? 1 : -1);
            if (t == null) return;
            choose(t);
            playCurrent();
            return;
        }
        if (mode == MODE_RADIO) {
            int count = radios.size();
            if (count > 0) selectRadio((radioIndex + (next ? 1 : -1) + count) % count, true);
        } else {
            int s = surahNumber + (next ? 1 : -1);
            if (s < 1) s = 114;
            if (s > 114) s = 1;
            leaveKhatmaIfNotNext(s);
            selectSurah(s, true);
        }
    }

    /** The file after (or before) the one chosen, round the end; null when there is no other. */
    private SoundFiles.Track fileBeside(int step) {
        int n = files == null ? 0 : files.tracks().size(), i = n == 0 ? -1 : files.indexOf(fileKey);
        return n == 0 || i >= 0 && n == 1 ? null : files.tracks().get(i < 0 ? 0 : (i + step + n) % n);
    }

    /** The stations «السابق والتالي» go through: the favourites in their order; outside them, the station's own group. */
    private List<String> fmRing() {
        List<String> ring = new ArrayList<>(fmFavs);
        if (!ring.contains(fmId)) {
            ring.clear();
            for (RadioStations.Station st : RadioStations.inTab(fmStation().tab)) ring.add(st.id);
        }
        return ring;
    }

    /** The drawing of the reciter chosen now, for the dial (Reciters); 0 for the radios of many voices. */
    int drawing() {
        if (mode == MODE_RADIO) return Reciters.drawing(radios.get(clamp(radioIndex, 0, radios.size() - 1)).url);
        return mode == MODE_SURAH ? Reciters.drawing(reciters.get(clamp(reciterIndex, 0, reciters.size() - 1)).server) : 0;
    }

    /** What «التالي» plays: the next station or surah, for the line under the sources on the home ("" for none). */
    String nextName() {
        if (mode == MODE_FM) {
            List<String> ring = fmRing();
            if (ring.size() < 2) return "";
            RadioStations.Station st = RadioStations.byId(ring.get((ring.indexOf(fmId) + 1) % ring.size()));
            return st != null ? st.name : "";
        }
        if (mode == MODE_FILE) {
            SoundFiles.Track t = fileBeside(1);
            return t == null ? "" : t.title;
        }
        if (mode == MODE_RADIO) {
            return radios.size() < 2 ? "" : radios.get((radioIndex + 1) % radios.size()).name;
        }
        return L10n.t("سورة ") + surah(surahNumber >= 114 ? 0 : surahNumber);
    }

    /** «القرآن» on the home: back to the Quran as it was left (its radio, or the surah from its kept place). */
    void playQuran() {
        if (mode == MODE_RADIO || mode == MODE_SURAH) {
            if (!isPlayingOrBuffering()) togglePlayPause();
            return;
        }
        keepPlace();
        mode = prefs.getInt(PREF_QURAN_LAST, MODE_RADIO) == MODE_SURAH ? MODE_SURAH : MODE_RADIO;
        prefs.edit().putInt(PREF_MODE, mode).apply();
        if (mode == MODE_SURAH && place.getInt("surah", 0) == surahNumber) {
            startItem(place.getInt("pos", 0));
        } else {
            playCurrent();
        }
    }

    /** «الإذاعة» on the home: the station last chosen. */
    void playFm() {
        if (mode == MODE_FM) {
            if (!isPlayingOrBuffering()) togglePlayPause();
            return;
        }
        selectFm(fmStation().id, true);
    }

    /** The player's sound, for the home's wave to follow; below 0 while nothing plays. */
    int audioSessionId() {
        if (player == null || state != STATE_PLAYING) return -1;
        try {
            return player.getAudioSessionId();
        } catch (Exception e) {
            return -1;
        }
    }

    // ---------------------------------------------------------------- place, last stop and khatma

    /** Before something else takes the player: the place of the surah or the file it holds. */
    private void keepPlace() {
        if (holds() && (state == STATE_PLAYING || state == STATE_PAUSED) && player != null) savePlace();
    }

    private void savePlace() {
        if (!holds()) return;
        int pos = positionMs();
        int dur = durationMs();
        if (mode == MODE_FILE) {
            // A player whose drive was taken out tells 0: the place kept before it stays.
            if (pos > 0) place.edit().putString("file_key", fileKey).putInt("file_pos", pos).putInt("file_dur", dur).apply();
            return;
        }
        place.edit().putInt("surah", surahNumber).putString("server", currentReciter().server)
                .putInt("pos", pos).putInt("dur", dur).putLong("at", System.currentTimeMillis()).apply();
    }

    boolean inKhatma() {
        return place.getBoolean("khatma_on", false);
    }

    /** The next surah of the car khatma (1 to 114). */
    int khatmaNext() {
        return clamp(place.getInt("khatma_next", 1), 1, 114);
    }

    /** Surahs heard to their end in the current khatma, and whole khatmas finished. */
    int khatmaDone() {
        return place.getInt("khatma_done", 0);
    }

    int khatmaRounds() {
        return place.getInt("khatma_rounds", 0);
    }

    private void leaveKhatmaIfNotNext(int surah) {
        if (inKhatma() && surah != khatmaNext()) {
            place.edit().putBoolean("khatma_on", false).apply();
        }
    }

    /** A surah heard to its end: the khatma moves on, and the last stop is cleared. */
    private void onSurahHeard(int surah) {
        SharedPreferences.Editor e = place.edit().putInt("pos", 0).putInt("dur", 0);
        if (inKhatma() && surah == khatmaNext()) {
            if (surah >= 114) {
                e.putInt("khatma_next", 1).putInt("khatma_done", 0).putInt("khatma_rounds", khatmaRounds() + 1);
            } else {
                e.putInt("khatma_next", surah + 1).putInt("khatma_done", khatmaDone() + 1);
            }
        }
        e.apply();
    }

    private int resolveRadioIndex(String savedUrl, int fallbackIdx) {
        if (savedUrl != null && !savedUrl.isEmpty()) {
            for (int i = 0; i < radios.size(); i++) {
                if (radios.get(i).url.equalsIgnoreCase(savedUrl)) return i;
            }
        }
        return clamp(fallbackIdx, 0, radios.size() - 1);
    }

    /**
     * The saved reciter, by its server. A server no longer in the list (a reciter taken out in 4.8.1) gives the first
     * reciter. Settings older than the saved server hold only an index in the old list of 14: it is read in that list.
     */
    private int resolveReciterIndex(String savedServer, int fallbackIdx) {
        if (savedServer != null && !savedServer.isEmpty()) {
            int i = reciterByServer(savedServer);
            return i >= 0 ? i : 0;
        }
        if (fallbackIdx >= 0 && fallbackIdx < LEGACY_RECITER_SERVERS.length) {
            int i = reciterByServer(LEGACY_RECITER_SERVERS[fallbackIdx]);
            return i >= 0 ? i : 0;
        }
        return 0;
    }

    /** The reciters' order before 4.8.1, for an index saved without its server. */
    private static final String[] LEGACY_RECITER_SERVERS = {
            "https://server12.mp3quran.net/maher/", "https://server8.mp3quran.net/afs/", "https://server11.mp3quran.net/sds/",
            "https://server7.mp3quran.net/shur/", "https://server11.mp3quran.net/yasser/", "https://server6.mp3quran.net/qtm/",
            "https://server7.mp3quran.net/s_gmd/", "https://server7.mp3quran.net/basit/", "https://server10.mp3quran.net/minsh/",
            "https://server13.mp3quran.net/husr/", "https://server6.mp3quran.net/balilah/", "https://server10.mp3quran.net/ajm/",
            "https://server6.mp3quran.net/abkr/", "https://server13.mp3quran.net/jhn/"
    };

    private int reciterByServer(String server) {
        for (int i = 0; i < reciters.size(); i++) {
            if (reciters.get(i).server.equalsIgnoreCase(server)) return i;
        }
        return -1;
    }

    private boolean radioKnown(String url) {
        for (RadioStation r : radios) {
            if (r.url.equalsIgnoreCase(url)) return true;
        }
        return false;
    }

    void selectRadio(int index, boolean autoPlay) {
        if (mode == MODE_FILE) keepPlace();
        mode = MODE_RADIO;
        radioIndex = clamp(index, 0, radios.size() - 1);
        prefs.edit()
                .putInt(PREF_MODE, mode)
                .putInt(PREF_RADIO_IDX, radioIndex)
                .putString(PREF_RADIO_URL, radios.get(radioIndex).url)
                .apply();
        if (autoPlay) {
            remember(radios.get(radioIndex).url);
            playCurrent();
        } else {
            notifyChanged();
        }
    }

    void selectReciter(int index, boolean autoPlay) {
        if (mode == MODE_FILE) keepPlace();
        mode = MODE_SURAH;
        reciterIndex = clamp(index, 0, reciters.size() - 1);
        prefs.edit()
                .putInt(PREF_MODE, mode)
                .putInt(PREF_RECITER_IDX, reciterIndex)
                .putString(PREF_RECITER_SERVER, reciters.get(reciterIndex).server)
                .apply();
        if (autoPlay) {
            playCurrent();
        } else {
            notifyChanged();
        }
    }

    void selectSurah(int number1Based, boolean autoPlay) {
        if (mode == MODE_FILE) keepPlace();
        mode = MODE_SURAH;
        surahNumber = clamp(number1Based, 1, 114);
        leaveKhatmaIfNotNext(surahNumber);
        prefs.edit().putInt(PREF_MODE, mode).putInt(PREF_SURAH_NUM, surahNumber).apply();
        if (autoPlay) {
            playCurrent();
        } else {
            notifyChanged();
        }
    }

    void playCurrent() {
        startItem(mode == MODE_FILE ? filePlace() : 0);
    }

    /** Plays the current station or surah; a surah from {@code fromMs} and from its saved file when there is one. */
    private void startItem(int fromMs) {
        streamRetryCount = 0;
        main.removeCallbacks(reconnect);
        main.removeCallbacks(pauseRelease);
        reconnectAttempts = 0;
        lastKnownMs = fromMs;
        lastKnownDurationMs = 0;
        String url;
        if (mode == MODE_FILE) {
            SoundFiles.Track t = file();
            if (t == null) { // its drive is out, or was not read yet
                releasePlayer();
                state = STATE_IDLE;
                notifyChanged();
                return;
            }
            url = t.uri;
        } else if (mode == MODE_FM) {
            url = fmStation().url;
        } else if (mode == MODE_RADIO) {
            url = radios.get(clamp(radioIndex, 0, radios.size() - 1)).url;
        } else {
            java.io.File saved = SurahDownloads.file(appContext, currentReciter().server, surahNumber);
            url = saved.exists() ? saved.getAbsolutePath() : currentReciter().surahUrl(surahNumber);
        }
        pendingSeekMs = holds() ? fromMs : 0;
        startStream(url);
    }

    private boolean requestAudioFocus() {
        if (audioManager == null) return true;
        AudioAttributes attrs = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build();
        if (Build.VERSION.SDK_INT >= 26) {
            focusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(attrs)
                    .setAcceptsDelayedFocusGain(false)
                    .setOnAudioFocusChangeListener(focusListener, main)
                    .build();
            return audioManager.requestAudioFocus(focusRequest) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        }
        return audioManager.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
                == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
    }

    private void abandonAudioFocus() {
        if (audioManager == null) return;
        try {
            if (Build.VERSION.SDK_INT >= 26 && focusRequest != null) {
                audioManager.abandonAudioFocusRequest(focusRequest);
                focusRequest = null;
            } else {
                audioManager.abandonAudioFocus(focusListener);
            }
        } catch (Exception ignored) {
        }
    }

    private void registerNoisy(boolean on) {
        try {
            if (on && !noisyRegistered) {
                IntentFilter noisy = new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY);
                if (Build.VERSION.SDK_INT >= 33) {
                    appContext.registerReceiver(noisyReceiver, noisy, Context.RECEIVER_NOT_EXPORTED);
                } else {
                    appContext.registerReceiver(noisyReceiver, noisy);
                }
                noisyRegistered = true;
            } else if (!on && noisyRegistered) {
                appContext.unregisterReceiver(noisyReceiver);
                noisyRegistered = false;
            }
        } catch (Exception ignored) {
        }
    }

    private void handleStreamFailure() {
        if (mode == MODE_FILE) {
            fileFailed();
            return;
        }
        if (mode == MODE_SURAH) {
            // Carry on from where it dropped, three seconds back so the meaning joins up.
            int at = positionMs();
            pendingSeekMs = at > 3000 ? at - 3000 : at;
            savePlace();
        }
        if (streamRetryCount == 0 && activeStreamUrl != null && !activeStreamUrl.isEmpty()) {
            streamRetryCount = 1;
            startStream(activeStreamUrl);
            return;
        }
        if (streamRetryCount == 1 && mode == MODE_RADIO && !FALLBACK_RADIO_URL.equalsIgnoreCase(activeStreamUrl)) {
            streamRetryCount = 2;
            startStream(FALLBACK_RADIO_URL);
            return;
        }
        releasePlayer();
        state = STATE_ERROR;
        scheduleReconnect(); // before the notice, so the session and the playback service know a retry is coming
        notifyChanged();
    }

    private void scheduleReconnect() {
        main.removeCallbacks(reconnect);
        reconnectScheduled = false;
        if (activeStreamUrl == null || reconnectAttempts >= RECONNECT_DELAYS_MS.length) return;
        main.postDelayed(reconnect, RECONNECT_DELAYS_MS[reconnectAttempts++]);
        reconnectScheduled = true;
    }

    private void tryReconnect() {
        reconnectScheduled = false;
        if (state != STATE_ERROR || activeStreamUrl == null) return;
        // The user has started something else meanwhile: don't take the sound away from it.
        if (audioManager != null && audioManager.isMusicActive()) {
            notifyChanged(); // no retry is coming any more: the playback service may go
            return;
        }
        streamRetryCount = 2; // a failure now goes straight back to waiting for the next try
        startStream(activeStreamUrl);
    }

    private void startStream(String url) {
        releasePlayer();
        activeStreamUrl = url;
        if (!requestAudioFocus()) {
            state = STATE_IDLE;
            notifyChanged();
            return;
        }
        registerNoisy(true);
        state = STATE_BUFFERING;
        notifyChanged();
        main.removeCallbacks(bufferWatchdog);
        main.postDelayed(bufferWatchdog, BUFFER_TIMEOUT_MS);
        try {
            MediaPlayer mp = new MediaPlayer();
            mp.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(mode == MODE_FM || mode == MODE_FILE ? AudioAttributes.CONTENT_TYPE_MUSIC : AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build());
            if (url.startsWith("http")) {
                // Some stations turn away a request without a name of its own.
                java.util.Map<String, String> headers = new java.util.HashMap<>();
                headers.put("User-Agent", "SaraHome/" + HomeActivity.VERSION_NAME + " (Android)");
                mp.setDataSource(appContext, android.net.Uri.parse(url), headers);
            } else if (url.startsWith("content:")) {
                mp.setDataSource(appContext, android.net.Uri.parse(url)); // a sound file (SoundFiles)
            } else {
                mp.setDataSource(url);
            }
            mp.setOnPreparedListener(p -> {
                if (p != player) return;
                main.removeCallbacks(bufferWatchdog);
                reconnectAttempts = 0;
                badFiles = 0;
                if (pendingSeekMs > 0 && holds()) {
                    try { p.seekTo(pendingSeekMs); } catch (Exception ignored) {}
                }
                pendingSeekMs = 0;
                try {
                    lastKnownDurationMs = Math.max(0, p.getDuration());
                } catch (Exception ignored) {
                }
                p.start();
                state = STATE_PLAYING;
                main.removeCallbacks(placeSaver);
                if (holds()) main.postDelayed(placeSaver, SAVE_EVERY_MS);
                notifyChanged();
            });
            mp.setOnCompletionListener(p -> {
                if (p != player) return;
                if (mode == MODE_SURAH) {
                    onSurahHeard(surahNumber);
                    int next = surahNumber >= 114 ? 1 : surahNumber + 1;
                    mode = MODE_SURAH;
                    surahNumber = next;
                    prefs.edit().putInt(PREF_SURAH_NUM, surahNumber).apply();
                    playCurrent();
                } else if (mode == MODE_FILE && files != null && files.indexOf(fileKey) < files.tracks().size() - 1) {
                    skip(true);
                } else {
                    stop();
                }
            });
            mp.setOnErrorListener((p, what, extra) -> {
                if (p != player) return true;
                main.removeCallbacks(bufferWatchdog);
                handleStreamFailure();
                return true;
            });
            player = mp;
            level();
            mp.prepareAsync();
        } catch (Exception e) {
            main.removeCallbacks(bufferWatchdog);
            handleStreamFailure();
        }
    }

    void stop() {
        keepPlace(); // for «أكمل من حيث توقفت»
        releaseAll();
        state = STATE_IDLE;
        notifyChanged();
    }

    /** The player and everything that waits to start it again. */
    private void releaseAll() {
        main.removeCallbacks(reconnect);
        main.removeCallbacks(pauseRelease);
        main.removeCallbacks(placeSaver);
        reconnectAttempts = 0;
        releasePlayer();
    }

    private void releasePlayer() {
        main.removeCallbacks(bufferWatchdog);
        pausedForTransientLoss = false;
        ducked = false;
        registerNoisy(false);
        abandonAudioFocus();
        releaseMediaPlayer();
    }

    /** Frees the MediaPlayer only; the audio focus and the noise receiver stay as they are. */
    private void releaseMediaPlayer() {
        unraise();
        if (player != null) {
            MediaPlayer old = player;
            player = null;
            try { old.stop(); } catch (Exception ignored) {}
            try { old.reset(); } catch (Exception ignored) {}
            try { old.release(); } catch (Exception ignored) {}
        }
    }

    void destroy() {
        keepPlace();
        releaseAll();
        state = STATE_IDLE;
        SaraMediaService.sync(appContext, false, null, "", "");
        if (session != null) {
            try {
                session.setActive(false);
                session.release();
            } catch (Exception ignored) {
            }
            session = null;
        }
        io.shutdownNow();
    }

    private void notifyChanged() {
        updateSession();
        if (listener != null) {
            listener.onQuranStateChanged();
        }
    }

    // ---------------------------------------------------------------- Media session (steering wheel, car media screen)

    private void updateSession() {
        boolean live = state == STATE_PLAYING || state == STATE_BUFFERING || state == STATE_PAUSED || pausedForTransientLoss
                || (state == STATE_ERROR && reconnectAttempts > 0);
        if (session == null) {
            if (!live) return;
            try {
                session = new MediaSession(appContext, "SaraHomeQuran");
                session.setCallback(new MediaSession.Callback() {
                    @Override
                    public void onPlay() {
                        // From the wheel or the car's screen, maybe behind the map: the playback service first, so
                        // the audio focus is not refused in the background (Android 17).
                        if (isPlayingOrBuffering()) return;
                        SaraMediaService.runWhenForeground(appContext, session.getSessionToken(), currentTitle(),
                                sessionArtist(), () -> {
                                    if (state == STATE_PAUSED) {
                                        resume();
                                    } else if (!isPlayingOrBuffering()) {
                                        playCurrent();
                                    }
                                });
                    }

                    @Override
                    public void onPause() {
                        pause();
                    }

                    @Override
                    public void onSeekTo(long pos) {
                        seekTo((int) pos);
                    }

                    @Override
                    public void onStop() {
                        stop();
                    }

                    @Override
                    public void onSkipToNext() {
                        skip(true);
                    }

                    @Override
                    public void onSkipToPrevious() {
                        skip(false);
                    }

                    // 4.8.2-car: the wheel's (or the car screen's) fast-forward / rewind move a surah by 10 s, also
                    // while another app (the map) is in front.
                    @Override
                    public void onFastForward() {
                        stepBy(10);
                    }

                    @Override
                    public void onRewind() {
                        stepBy(-10);
                    }
                }, main);
                // Touching the now-playing on the car's screen opens the launcher.
                Intent open = new Intent(appContext, HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                session.setSessionActivity(android.app.PendingIntent.getActivity(appContext, 1, open,
                        android.app.PendingIntent.FLAG_IMMUTABLE | android.app.PendingIntent.FLAG_UPDATE_CURRENT));
            } catch (Exception e) {
                session = null;
                return;
            }
        }
        try {
            int playback;
            if (state == STATE_PLAYING) {
                playback = PlaybackState.STATE_PLAYING;
            } else if (state == STATE_BUFFERING) {
                playback = PlaybackState.STATE_BUFFERING;
            } else if (pausedForTransientLoss || state == STATE_PAUSED) {
                playback = PlaybackState.STATE_PAUSED;
            } else if (state == STATE_ERROR) {
                playback = PlaybackState.STATE_ERROR;
            } else {
                playback = PlaybackState.STATE_STOPPED;
            }
            // The place with the speed and the time it was read: the car works out the progress itself, so nothing
            // is sent every second. A radio, being live, has no place.
            boolean surah = holds() && (state == STATE_PLAYING || state == STATE_PAUSED);
            long actions = PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE
                    | PlaybackState.ACTION_STOP | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS
                    | (surah ? PlaybackState.ACTION_SEEK_TO | PlaybackState.ACTION_FAST_FORWARD | PlaybackState.ACTION_REWIND : 0);
            session.setPlaybackState(new PlaybackState.Builder()
                    .setActions(actions)
                    .setState(playback, surah ? positionMs() : PlaybackState.PLAYBACK_POSITION_UNKNOWN,
                            state == STATE_PLAYING ? 1f : 0f, android.os.SystemClock.elapsedRealtime())
                    .build());
            // Title = the surah or the station; artist = the reciter or the station's country (the car's screen).
            MediaMetadata.Builder meta = new MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_TITLE, currentTitle())
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, sessionArtist())
                    .putString(MediaMetadata.METADATA_KEY_ALBUM, mode == MODE_FM ? L10n.t("الإذاعات")
                            : mode == MODE_FILE ? L10n.t("ملفات الصوت") : L10n.t("القرآن الكريم"))
                    .putString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE, currentTitle())
                    .putString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE, currentSubtitle());
            if (surah && durationMs() > 0) {
                meta.putLong(MediaMetadata.METADATA_KEY_DURATION, durationMs());
            }
            session.setMetadata(meta.build());
            if (session.isActive() != live) {
                session.setActive(live);
            }
        } catch (Exception ignored) {
        }
        // The playback service lives while the sound is live, through a call, a prompt or a tunnel's reconnect; a
        // pause by the driver, a lasting focus loss and the end of playback stop it.
        boolean audible = state == STATE_PLAYING || state == STATE_BUFFERING || pausedForTransientLoss
                || (state == STATE_ERROR && reconnectScheduled);
        try {
            SaraMediaService.sync(appContext, audible, session.getSessionToken(), currentTitle(), sessionArtist());
        } catch (Exception ignored) {
        }
    }

    /** The "artist" line of the car's now-playing: the reciter of a surah, the country of a station. */
    private String sessionArtist() {
        if (mode == MODE_FILE) return fileNote;
        if (mode == MODE_SURAH) return currentReciter().name;
        if (mode == MODE_FM) {
            RadioStations.Station st = fmStation();
            return st.note != null && !st.note.isEmpty() ? st.note : fmPlace();
        }
        return L10n.t("إذاعة القرآن الكريم · بث مباشر");
    }

    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }
}
