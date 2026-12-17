package dev.primordia.core.util;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Supplier;

/**
 * A value that belongs to one running server (or other owner), made fresh the first time it is asked for under a new
 * owner and dropped when the owner stops. Pure Java so it can be tested without Minecraft; the mod uses it through
 * {@code neoforge.util.ServerScoped}, whose owner is the current {@code MinecraftServer}.
 *
 * <p>Why: a plain static map outlives the world it was filled in. Opening a second world in the same game kept the
 * first one's raids, sieges and pending transitions (some holding references to the old world), and maps that were
 * never cleared grew for the whole session.
 */
public final class Scoped<T> {
    /** Every holder made, so a stop can drop them all. The one static registry allowed to grow. */
    private static final List<Scoped<?>> ALL = new CopyOnWriteArrayList<>();

    private final Supplier<T> fresh;
    private final boolean perPlayer;
    private Object owner;
    private T value;

    private Scoped(Supplier<T> fresh, boolean perPlayer) {
        this.fresh = fresh;
        this.perPlayer = perPlayer;
        ALL.add(this);
    }

    /** A value per owner, dropped when the owner stops. */
    public static <T> Scoped<T> of(Supplier<T> fresh) {
        return new Scoped<>(fresh, false);
    }

    /**
     * Like {@link #of}, for a map keyed by player id or a set of player ids: a player's entry is also dropped when
     * they leave.
     */
    public static <T> Scoped<T> perPlayer(Supplier<T> fresh) {
        return new Scoped<>(fresh, true);
    }

    /** The value for {@code owner} (null is an owner too: no server running), made fresh for a new owner. */
    public synchronized T get(Object owner) {
        if (value == null || this.owner != owner) {
            this.owner = owner;
            value = fresh.get();
        }
        return value;
    }

    /** Whether this holder has nothing in it: never filled, dropped, or an empty map or collection. */
    public synchronized boolean isEmpty() {
        if (value == null) return true;
        if (value instanceof Map<?, ?> m) return m.isEmpty();
        if (value instanceof Collection<?> c) return c.isEmpty();
        return false;
    }

    synchronized void drop() {
        owner = null;
        value = null;
    }

    synchronized void forget(UUID player) {
        if (!perPlayer || value == null) return;
        if (value instanceof Map<?, ?> m) m.remove(player);
        else if (value instanceof Collection<?> c) c.remove(player);
    }

    /** The owner stopped: every holder lets its value go. */
    public static void stopped() {
        for (Scoped<?> s : ALL) s.drop();
    }

    /** A player left: per-player holders drop their entry. */
    public static void left(UUID player) {
        for (Scoped<?> s : ALL) s.forget(player);
    }

    /** Every holder, for tests. */
    public static List<Scoped<?>> all() {
        return List.copyOf(ALL);
    }
}
