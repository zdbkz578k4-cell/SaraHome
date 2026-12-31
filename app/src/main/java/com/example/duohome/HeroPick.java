package com.example.duohome;

/**
 * 4.18.0-tv: the order of the home's cards. The first and widest place goes to what matters now: a match only when it
 * is live, near, or just played; otherwise what the owner was watching. Pure, so the build's tests cover it.
 */
final class HeroPick {
    static final int WATCH = 0, MATCH = 1, RADIO = 2;
    /** A match leads from two hours before it starts until three hours after. */
    static final long BEFORE_MS = 2L * 3600_000L;
    static final long AFTER_MS = 3L * 3600_000L;

    private HeroPick() {
    }

    static boolean leads(boolean live, long start, long now) {
        return live || (start - now <= BEFORE_MS && now - start <= AFTER_MS);
    }

    /** The cards from the reading side; one with nothing to say is left out, and the radio is always the last. */
    static int[] cards(boolean anyMatch, boolean matchLeads, boolean anyWatch) {
        if (anyMatch && anyWatch) {
            return matchLeads ? new int[]{MATCH, WATCH, RADIO} : new int[]{WATCH, MATCH, RADIO};
        }
        return anyMatch ? new int[]{MATCH, RADIO} : anyWatch ? new int[]{WATCH, RADIO} : new int[]{RADIO};
    }
}
