package com.example.duohome;

import android.app.Application;

/**
 * 4.8.1-car: the language (Arabic or English) is known before any screen, receiver or service runs, and the
 * application's own resources follow it (notifications, the playback service).
 */
public class SaraApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        L10n.init(this);
        L10n.updateResources(this);
    }

    @Override
    public void onConfigurationChanged(android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        L10n.updateResources(this); // the system's own change would put the device's language back
    }
}
