package com.example.duohome;

/**
 * Which edition this source tree builds. The TV edition (Android TV / Google TV: 16:9, D-pad remote, 10-foot UI)
 * was split from 4.7.0-car on 2026-11-28; the car-only modules (drive mode, trip companion, rear-passenger screen,
 * GPS following, «إلى أين؟») were removed from it. Anything still shared but behaving differently on TV checks
 * {@link #IS_TV} so the difference stays in one place.
 */
final class Edition {
    /** This tree is the TV edition. */
    static final boolean IS_TV = true;
    /**
     * 4.9.0-tv: the look the TV edition designed for itself in 4.8 (coral/cobalt focus ring, overscan margins and a
     * smaller scale, labelled top buttons, split prayer/news cards, one match per page, large Latin scores...). Off:
     * the TV draws exactly as 4.7 did (the owner's reference, 29 Nov 2026) and is developed from there. Behaviour
     * (remote navigation, OTA, location, Thmanyah, icon packs) does not depend on it.
     */
    static final boolean TV_LOOK = false;
    /** The suffix of the version name and of the release tags this edition installs from (see TvUpdater). */
    static final String SUFFIX = "-tv";

    private Edition() {
    }
}
