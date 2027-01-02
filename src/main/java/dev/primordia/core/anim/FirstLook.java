package dev.primordia.core.anim;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * How long the label of a boss whose bar is up still shows: the bar already has its name and health, so what the label adds (its Might, and
 * how you compare) is told once, when the two meet, and not again at every look. No Minecraft imports.
 */
public final class FirstLook {
    /** How long it is told, in milliseconds of looking, the fade at its end included. */
    public static final long TOLD_MS = 4000, FADE_MS = 300;
    /** The most one frame counts for, so that a hitch or a look away doesn't use it up. */
    private static final long FRAME_MS = 100;

    private final Map<UUID, Long> told = new HashMap<>();
    private UUID last;
    private long lastAt;

    /** One more frame of looking at {@code who} with the label there in full. How visible it is, 0 to 1. */
    public float look(UUID who, long nowMs) {
        long seen = told.getOrDefault(who, 0L);
        if (who.equals(last)) seen += Math.clamp(nowMs - lastAt, 0, FRAME_MS);
        last = who;
        lastAt = nowMs;
        told.put(who, Math.min(seen, TOLD_MS));
        return left(who);
    }

    /** How visible it would be without a further look. */
    public float left(UUID who) { return Math.clamp((TOLD_MS - told.getOrDefault(who, 0L)) / (float) FADE_MS, 0, 1); }
}
