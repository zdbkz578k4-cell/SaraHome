package com.example.duohome;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.tv.TvContract;
import android.media.tv.TvInputInfo;
import android.media.tv.TvInputManager;
import android.net.Uri;
import android.text.TextUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 4.9.1-tv: «المصادر» — the TV's inputs (HDMI and the like), as 4.5.6-tv had them. The list comes from the system
 * (TvInputManager), with the names the owner gave them in the TV's settings; opening one asks the TV's own live-TV
 * app to show that input. Nothing here needs a permission. A box without TV inputs simply has an empty list.
 */
final class TvSources {

    static final class Source {
        final String id;
        final String label;
        final boolean connected;

        Source(String id, String label, boolean connected) {
            this.id = id;
            this.label = label;
            this.connected = connected;
        }
    }

    /** The live-TV apps that show an input, most likely first (Google TV, AOSP, then the common TV makers). */
    private static final String[] LIVE_TV_PACKAGES = {
            "com.google.android.tv",
            "com.android.tv",
            "com.mediatek.wwtv.tvcenter",
            "com.tcl.tvinput",
            "com.xiaomi.mitv.tvplayer",
            "com.hisense.tv.livetv",
    };

    private TvSources() {
    }

    /** The TV's passthrough inputs (HDMI, component, composite...), connected ones first. */
    static List<Source> list(Context context) {
        ArrayList<Source> out = new ArrayList<>();
        try {
            TvInputManager m = (TvInputManager) context.getSystemService(Context.TV_INPUT_SERVICE);
            if (m == null) return out;
            for (TvInputInfo info : m.getTvInputList()) {
                if (!info.isPassthroughInput() || info.isHidden(context)) continue;
                CharSequence name = info.loadCustomLabel(context);
                if (TextUtils.isEmpty(name)) name = info.loadLabel(context);
                if (TextUtils.isEmpty(name)) name = "HDMI";
                boolean connected = m.getInputState(info.getId()) != TvInputManager.INPUT_STATE_DISCONNECTED;
                out.add(new Source(info.getId(), name.toString(), connected));
            }
        } catch (Throwable failed) {
            Net.warn("SaraSources", "list", failed);
        }
        Collections.sort(out, (a, b) -> a.connected != b.connected ? (a.connected ? -1 : 1) : a.label.compareTo(b.label));
        return out;
    }

    /** Shows one input full screen through the TV's live-TV app. */
    static boolean open(Activity activity, Source source) {
        Uri uri = TvContract.buildChannelUriForPassthroughInput(source.id);
        for (String pkg : LIVE_TV_PACKAGES) {
            if (start(activity, new Intent(Intent.ACTION_VIEW, uri).setPackage(pkg))) return true;
        }
        return start(activity, new Intent(Intent.ACTION_VIEW, uri));
    }

    /** The TV's live channels app (the tuner), if the TV has one. */
    static Intent liveTvLaunch(Context context) {
        PackageManager pm = context.getPackageManager();
        for (String pkg : LIVE_TV_PACKAGES) {
            Intent i = pm.getLeanbackLaunchIntentForPackage(pkg);
            if (i == null) i = pm.getLaunchIntentForPackage(pkg);
            if (i != null) return i;
        }
        return null;
    }

    static boolean openLiveTv(Activity activity) {
        Intent i = liveTvLaunch(activity);
        if (i != null && start(activity, i)) return true;
        return start(activity, new Intent(Intent.ACTION_VIEW, TvContract.Channels.CONTENT_URI));
    }

    /** The system's own inputs screen («كل المصادر»), on the TVs that have one. */
    static boolean openSystemInputs(Activity activity) {
        String[] actions = {"com.android.tv.action.VIEW_INPUTS", "android.settings.INPUT_SETTINGS"};
        for (String a : actions) {
            if (start(activity, new Intent(a))) return true;
        }
        return start(activity, new Intent(android.provider.Settings.ACTION_SETTINGS));
    }

    private static boolean start(Activity activity, Intent intent) {
        try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            activity.startActivity(intent);
            return true;
        } catch (Throwable notHere) {
            return false;
        }
    }
}
