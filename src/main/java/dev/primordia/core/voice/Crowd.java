package dev.primordia.core.voice;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Keeps a herd from talking over itself. Every idle call is noted with where and when it was made; a new one is
 * allowed only while fewer than {@link #MAX_NEARBY} were made within {@link #RADIUS} blocks in the last
 * {@link #WINDOW_TICKS}. A pen of twenty creatures then sounds like a few voices taking turns, not a wall of noise.
 *
 * <p>Only idle chatter goes through here: hurt, death, roars and eating always play, because they answer something
 * the player did. Pattern from creature mods that cap how many of their sounds play at once (written fresh here).
 * No Minecraft imports.
 */
public final class Crowd {
    /** Idle calls allowed within {@link #RADIUS} blocks of each other in one {@link #WINDOW_TICKS}. */
    public static final int MAX_NEARBY = 3;
    public static final double RADIUS = 16;
    /** Four seconds: about how long one idle call (with its later layers) lasts. */
    public static final int WINDOW_TICKS = 80;

    private record Call(String dim, double x, double y, double z, long tick) {}

    private final Deque<Call> recent = new ArrayDeque<>();

    /**
     * Whether a creature at this spot may make an idle call at {@code tick}; if so, the call is noted. Calls older
     * than the window are forgotten first, so memory stays at a few entries per busy area.
     */
    public boolean allow(String dim, double x, double y, double z, long tick) {
        while (!recent.isEmpty() && tick - recent.peekFirst().tick() >= WINDOW_TICKS) recent.pollFirst();
        int near = 0;
        for (Call c : recent) {
            if (!c.dim().equals(dim)) continue;
            double dx = c.x() - x, dy = c.y() - y, dz = c.z() - z;
            if (dx * dx + dy * dy + dz * dz <= RADIUS * RADIUS && ++near >= MAX_NEARBY) return false;
        }
        recent.addLast(new Call(dim, x, y, z, tick));
        return true;
    }

    /** Calls still remembered (for tests). */
    public int remembered() {
        return recent.size();
    }

    public void clear() {
        recent.clear();
    }
}
