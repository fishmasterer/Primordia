package dev.primordia.core.wild.events;

import java.util.Locale;
import java.util.Optional;

/**
 * The set pieces the wild stages over normal play (brief L, after the decomp's drama manager). Saved ids: never
 * rename one, the cooldowns in {@code primordia_wild_events} hold them.
 */
public enum WildEventKind {
    /** A big hunter that comes out of the dark and keeps away from light. */
    NIGHT_LURKER,
    /** A huge swimmer that lunges at the shore from deep water. */
    TIDEMAW,
    /** Shooting stars, a few of which come down and leave a shard. */
    STARFALL,
    /** A ship with nobody at the helm lifts one wild creature from a herd. */
    VISITORS;

    public String id() { return name().toLowerCase(Locale.ROOT); }

    public static Optional<WildEventKind> byId(String id) {
        for (WildEventKind k : values()) if (k.id().equals(id)) return Optional.of(k);
        return Optional.empty();
    }
}
