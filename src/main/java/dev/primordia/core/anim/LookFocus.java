package dev.primordia.core.anim;

/**
 * What the player is looking at, steadied for a card: a glance across a crowd doesn't flash a card for every creature
 * the crosshair crosses. The card fades in once the same target has been held for {@link #DWELL_MS}, and after looking
 * away it lingers {@link #LINGER_MS} before fading out, so a creature stepping behind a leaf doesn't blink it off.
 *
 * <p>Pattern from block-and-entity info overlays in other mods (written fresh here). Targets are opaque keys; -1 is
 * "nothing". No Minecraft imports.
 */
public final class LookFocus {
    public static final long NOTHING = -1;
    /** How long a target is held before its card starts to show. */
    public static final long DWELL_MS = 120;
    /** How long a card stays after the crosshair leaves its target. */
    public static final long LINGER_MS = 350;
    /** Fade in and out time. */
    public static final long FADE_MS = 150;

    private long candidate = NOTHING, candidateSince;
    private long shown = NOTHING, shownSince, lostAt = -1;

    /** Feeds what the crosshair is on now ({@link #NOTHING} for nothing). */
    public void update(long target, long nowMs) {
        if (target != candidate) {
            candidate = target;
            candidateSince = nowMs;
        }
        if (target != NOTHING && target != shown && nowMs - candidateSince >= DWELL_MS) {
            // Straight from one card to the next (the old one still up): no fade between.
            boolean swap = shown != NOTHING && (lostAt < 0 || nowMs - lostAt < LINGER_MS);
            shown = target;
            shownSince = swap ? nowMs - FADE_MS : nowMs;
            lostAt = -1;
        } else if (target == shown && shown != NOTHING) {
            lostAt = -1;
        } else if (shown != NOTHING && lostAt < 0) {
            lostAt = nowMs;
        }
        if (shown != NOTHING && lostAt >= 0 && nowMs - lostAt >= LINGER_MS + FADE_MS) {
            shown = NOTHING;
            lostAt = -1;
        }
    }

    /** The target whose card shows, or {@link #NOTHING}. */
    public long shown() {
        return shown;
    }

    /** How visible the card is, 0 to 1. */
    public float alpha(long nowMs) {
        if (shown == NOTHING) return 0;
        float in = Math.min(1f, (nowMs - shownSince) / (float) FADE_MS);
        if (lostAt < 0) return Math.max(0, in);
        long gone = nowMs - lostAt - LINGER_MS;
        float out = gone <= 0 ? 1f : 1f - Math.min(1f, gone / (float) FADE_MS);
        return Math.max(0, Math.min(in, out));
    }

    public void reset() {
        candidate = NOTHING;
        shown = NOTHING;
        lostAt = -1;
    }
}
