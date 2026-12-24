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
    VISITORS,
    /** A rain storm: herds take cover and the young huddle; it may start the rain itself. */
    RAIN_STORM,
    /** A hungry pack of the area's meat-eaters closes on one player from two sides. */
    CREATURE_ATTACK,
    /** An Allied species' herd comes, unasked, to a player losing a fight. */
    SUMMON_HELP,
    /** A rival tribe raids a tribe's food at night ({@code RivalRaids}). */
    TRIBE_RAID,
    /** Wild prowlers come for a tribe's food at nightfall ({@code NightProwlers}). */
    NIGHT_PROWLERS,
    /** A rival gone cold sends one of its own for a tribe's food by day ({@code FoodThieves}). */
    FOOD_THIEF;

    /** What starts a kind. */
    public enum Driver {
        /** The director rolls it for an area with players in it. */
        AREA,
        /** A moment of one player's starts it (summoned help, when they are losing a fight). */
        PLAYER,
        /** A tribe's own trouble, on the director's clock and switch ({@code RivalRaids}, {@code NightProwlers}, {@code FoodThieves}). */
        TRIBE
    }

    public Driver driver() {
        return switch (this) {
            case SUMMON_HELP -> Driver.PLAYER;
            case TRIBE_RAID, NIGHT_PROWLERS, FOOD_THIEF -> Driver.TRIBE;
            default -> Driver.AREA;
        };
    }

    public String id() { return name().toLowerCase(Locale.ROOT); }

    public static Optional<WildEventKind> byId(String id) {
        for (WildEventKind k : values()) if (k.id().equals(id)) return Optional.of(k);
        return Optional.empty();
    }
}
