package dev.primordia.core.clock;

import java.util.HashMap;
import java.util.Map;

/**
 * Cooldowns by key, against the game tick: "may {@code key} be used now, and if so start its wait". One store
 * for display keys, the play-style ability and whatever later stages add, instead of a map per system.
 *
 * <p>Keys are {@code kind:who}, e.g. {@code display_roar:<player uuid>}; see {@link #key}.
 */
public final class Cooldowns {
    private final Map<String, Long> readyAt = new HashMap<>();

    /** Ticks left before {@code key} is ready (0 when ready). */
    public long left(String key, long now) {
        Long r = readyAt.get(key);
        return r == null ? 0 : Math.max(0, r - now);
    }

    public boolean ready(String key, long now) {
        return left(key, now) == 0;
    }

    /** If {@code key} is ready, starts a wait of {@code ticks} and returns true; otherwise returns false. */
    public boolean tryUse(String key, long now, long ticks) {
        if (!ready(key, now)) return false;
        start(key, now, ticks);
        return true;
    }

    public void start(String key, long now, long ticks) {
        if (ticks <= 0) readyAt.remove(key); else readyAt.put(key, now + ticks);
    }

    public static String key(String kind, Object who) {
        return kind + ":" + who;
    }

    /** Forgets every wait of one kind (between tests, or when a rule changes). */
    public void clearKind(String kind) {
        String prefix = kind + ":";
        readyAt.keySet().removeIf(k -> k.startsWith(prefix));
    }

    /** Forgets every wait of one player or thing (they logged out, or it's gone). */
    public void clearWho(Object who) {
        String suffix = ":" + who;
        readyAt.keySet().removeIf(k -> k.endsWith(suffix));
    }

    /** Drops waits that are over, so the map doesn't grow forever. */
    public void prune(long now) {
        readyAt.values().removeIf(r -> r <= now);
    }

    public void clearAll() {
        readyAt.clear();
    }

    public int size() {
        return readyAt.size();
    }
}
