package com.example.duohome;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

/**
 * The home's own icons: Material Symbols, rounded and filled (Google, Apache 2.0; drawable/ms_*.xml, written by
 * tools/icons/build_icons.py), in one colour.
 */
final class DeckIcon extends Drawable {
    static final int BOOK = 2, RADIO = 3, APPS = 5, DOTS = 6, WIFI = 7, SUN = 8,
            MOON = 9, PLAY = 10, PAUSE = 11, PREV = 12, NEXT = 13, NOTE = 14,
            GEAR = 16, PIN = 17, DOWNLOAD = 18, BOLT = 19, SLIDERS = 20, CLOSE = 21,
            FLASH = 22, SHIELD = 23, CHECK = 24, FULLSCREEN = 25, FULL_EXIT = 26, BACK10 = 27, FWD10 = 28,
            VIDEO = 30, T_LEFT = 31, T_RIGHT = 32, T_SLIGHT_LEFT = 33, T_SLIGHT_RIGHT = 34, T_SHARP_LEFT = 35,
            T_SHARP_RIGHT = 36, T_STRAIGHT = 37, T_U_LEFT = 38, T_U_RIGHT = 39, T_KEEP_LEFT = 40, T_KEEP_RIGHT = 41,
            T_ROUND_LEFT = 42, T_ROUND_RIGHT = 43, T_OFF_ROUTE = 44, EQ = 45, STAR = 46, STAR_OFF = 47, SURAHS = 48,
            SAVED = 49, SAVE = 50, TOUCH = 51, TOP = 52, INFO = 53, HIDE = 54, PERSON = 55, TRASH = 56,
            SEARCH = 57, FIRE = 58, SUBS = 59, HISTORY = 60, NEWS = 61, SPORT = 62, LIVE = 63, LIBRARY = 64,
            FOLLOW = 65, UNFOLLOW = 66,
            // the box's page
            CHIP = 67, LINK = 68, LINK_OFF = 69, UNDO = 70, REPORT = 71, HOME = 72, KEY = 73, MOTION
            = 74, ASPECT = 75, DAY_NIGHT = 76, UPDATE = 77, LOCK = 78, POWER = 79, HELP = 80, ERASE
            = 81, HEAT = 82, CLOCK = 83, DISK = 84, SPEED = 85, CAR = 86, BLUETOOTH = 87, SCREEN =
            88, CABLE = 89, SHARE = 90, PHONE = 91, FOLDER = 92, GLOBE = 93, IMAGE = 94, CHEVRON = 95,
            // the spoken turns
            SPEAKER = 96, SPEAKER_LOW = 97;
    private final Drawable glyph;
    private final int size;
    /** The play controls sit small in their square; they are drawn larger to weigh the same as the rest. */
    private final float scale;

    DeckIcon(Context context, int type, int color, int size) {
        this.size = Math.max(1, size);
        Drawable d = context.getDrawable(res(type));
        glyph = d == null ? null : d.mutate();
        if (glyph != null) glyph.setTint(color);
        scale = type == PLAY || type == PAUSE || type == PREV || type == NEXT ? 1.4f : 1f;
    }

    private static int res(int type) {
        switch (type) {
            case BOOK: return R.drawable.ms_book;
            case RADIO: return R.drawable.ms_radio;
            case APPS: return R.drawable.ms_apps;
            case DOTS: return R.drawable.ms_menu;
            case WIFI: return R.drawable.ms_wifi;
            case SUN: return R.drawable.ms_sun;
            case MOON: return R.drawable.ms_moon;
            case PLAY: return R.drawable.ms_play;
            case PAUSE: return R.drawable.ms_pause;
            case PREV: return R.drawable.ms_prev;
            case NEXT: return R.drawable.ms_next;
            case GEAR: return R.drawable.ms_gear;
            case PIN: return R.drawable.ms_pin;
            case DOWNLOAD: return R.drawable.ms_files;
            case BOLT: return R.drawable.ms_ram;
            case SLIDERS: return R.drawable.ms_sliders;
            case CLOSE: return R.drawable.ms_close;
            case FLASH: return R.drawable.ms_bolt;
            case SHIELD: return R.drawable.ms_shield;
            case CHECK: return R.drawable.ms_check;
            case FULLSCREEN: return R.drawable.ms_fullscreen;
            case FULL_EXIT: return R.drawable.ms_fullexit;
            case BACK10: return R.drawable.ms_back10;
            case FWD10: return R.drawable.ms_fwd10;
            case VIDEO: return R.drawable.ms_video;
            case T_LEFT: return R.drawable.ms_tleft;
            case T_RIGHT: return R.drawable.ms_tright;
            case T_SLIGHT_LEFT: return R.drawable.ms_tsleft;
            case T_SLIGHT_RIGHT: return R.drawable.ms_tsright;
            case T_SHARP_LEFT: return R.drawable.ms_tshleft;
            case T_SHARP_RIGHT: return R.drawable.ms_tshright;
            case T_STRAIGHT: return R.drawable.ms_straight;
            case T_U_LEFT: return R.drawable.ms_uleft;
            case T_U_RIGHT: return R.drawable.ms_uright;
            case T_KEEP_LEFT: return R.drawable.ms_kleft;
            case T_KEEP_RIGHT: return R.drawable.ms_kright;
            case T_ROUND_LEFT: return R.drawable.ms_rndleft;
            case T_ROUND_RIGHT: return R.drawable.ms_rndright;
            case T_OFF_ROUTE: return R.drawable.ms_offroute;
            case EQ: return R.drawable.ms_eq;
            case STAR: return R.drawable.ms_star;
            case STAR_OFF: return R.drawable.ms_staroff;
            case SURAHS: return R.drawable.ms_surahs;
            case SAVED: return R.drawable.ms_saved;
            case SAVE: return R.drawable.ms_save;
            case TOUCH: return R.drawable.ms_touch;
            case TOP: return R.drawable.ms_top;
            case INFO: return R.drawable.ms_info;
            case HIDE: return R.drawable.ms_hide;
            case PERSON: return R.drawable.ms_person;
            case TRASH: return R.drawable.ms_trash;
            case SEARCH: return R.drawable.ms_search;
            case FIRE: return R.drawable.ms_fire;
            case SUBS: return R.drawable.ms_subs;
            case HISTORY: return R.drawable.ms_history;
            case NEWS: return R.drawable.ms_news;
            case SPORT: return R.drawable.ms_sport;
            case LIVE: return R.drawable.ms_live;
            case LIBRARY: return R.drawable.ms_library;
            case FOLLOW: return R.drawable.ms_follow;
            case UNFOLLOW: return R.drawable.ms_unfollow;
            case CHIP: return R.drawable.ms_chip;
            case LINK: return R.drawable.ms_link;
            case LINK_OFF: return R.drawable.ms_linkoff;
            case UNDO: return R.drawable.ms_undo;
            case REPORT: return R.drawable.ms_report;
            case HOME: return R.drawable.ms_home;
            case KEY: return R.drawable.ms_key;
            case MOTION: return R.drawable.ms_motion;
            case ASPECT: return R.drawable.ms_aspect;
            case DAY_NIGHT: return R.drawable.ms_daynight;
            case UPDATE: return R.drawable.ms_update;
            case LOCK: return R.drawable.ms_lock;
            case POWER: return R.drawable.ms_power;
            case HELP: return R.drawable.ms_help;
            case ERASE: return R.drawable.ms_erase;
            case HEAT: return R.drawable.ms_heat;
            case CLOCK: return R.drawable.ms_clock;
            case DISK: return R.drawable.ms_disk;
            case SPEED: return R.drawable.ms_speed;
            case CAR: return R.drawable.ms_car;
            case BLUETOOTH: return R.drawable.ms_bluetooth;
            case SCREEN: return R.drawable.ms_screen;
            case CABLE: return R.drawable.ms_cable;
            case SHARE: return R.drawable.ms_share;
            case PHONE: return R.drawable.ms_phone;
            case CHEVRON: return R.drawable.ms_chevron;
            case SPEAKER: return R.drawable.ms_speaker;
            case SPEAKER_LOW: return R.drawable.ms_speakerlow;
            case GLOBE: return R.drawable.ms_globe;
            case IMAGE: return R.drawable.ms_image;
            case FOLDER: return R.drawable.ms_folder;
            case NOTE:
            default: return R.drawable.ms_music;
        }
    }

    @Override public int getIntrinsicWidth() { return size; }
    @Override public int getIntrinsicHeight() { return size; }

    @Override
    public void draw(Canvas c) {
        if (glyph == null) return;
        Rect b = getBounds();
        float s = Math.min(b.width(), b.height()) * scale;
        if (s <= 0) return;
        float x = b.exactCenterX() - s / 2f, y = b.exactCenterY() - s / 2f;
        glyph.setBounds(Math.round(x), Math.round(y), Math.round(x + s), Math.round(y + s));
        glyph.draw(c);
    }

    @Override public void setAlpha(int a) { if (glyph != null) glyph.setAlpha(a); }
    @Override public void setColorFilter(ColorFilter f) { if (glyph != null) glyph.setColorFilter(f); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
