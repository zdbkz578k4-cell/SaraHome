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
    /** The suffix of the version name and of the release tags this edition installs from (see TvUpdater). */
    static final String SUFFIX = "-tv";

    private Edition() {
    }
}
