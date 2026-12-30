package dev.primordia.core.tribe;

import dev.primordia.core.tribe.RivalTribe.Route;

import java.util.EnumSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The card a tribe earns by how it won its rivals, after Spore's tribal consequence traits: Aggressive, Industrious and
 * Friendly, each giving one ability (Spore gave Fire Bombs, Ad Blitz and the like) and later the first city's kind.
 * Raids make a tribe Aggressive and friendship makes it Welcoming; a mix of the two, 3 to 2 of five, makes it Industrious, Spore's
 * mixed outcome.
 */
public enum TribeCard {
    AGGRESSIVE(Route.RAID, "Aggressive", "War Drums", "Members near the Totem gain Strength and Speed for a minute."),
    INDUSTRIOUS(Route.TRADE, "Industrious", "Harvest Feast", "Adds " + TribeCard.FEAST_FOOD + " food to the Totem."),
    FRIENDLY(Route.TRIALS, "Welcoming", "Calming Song", "Members heal, and hostile mobs near the Totem lose interest.");

    /** Food the Industrious ability adds. */
    public static final int FEAST_FOOD = 60;
    /** How long War Drums and Calming Song last, in ticks. */
    public static final int ABILITY_TICKS = 1200;

    public final Route route;
    public final String displayName, ability, effect;

    TribeCard(Route route, String displayName, String ability, String effect) {
        this.route = route;
        this.displayName = displayName;
        this.ability = ability;
        this.effect = effect;
    }

    public static TribeCard of(Route route) {
        for (TribeCard c : values()) if (c.route == route) return c;
        throw new IllegalArgumentException(String.valueOf(route));
    }

    /**
     * As {@link #decide(Map)}, but as many raids as friendships go the way the tribe's old camps lean
     * ({@code lean} above 0 Welcoming, below 0 Aggressive; docs/home-finds.md). Old camps count for nothing else.
     */
    public static Optional<TribeCard> decide(Map<Route, Integer> wins, int lean) {
        int raids = wins.getOrDefault(Route.RAID, 0), friends = wins.getOrDefault(Route.TRIALS, 0);
        if (lean != 0 && raids == friends && raids >= Math.max(1, wins.getOrDefault(Route.TRADE, 0))) return Optional.of(lean > 0 ? FRIENDLY : AGGRESSIVE);
        return decide(wins);
    }

    /**
     * The card for these wins (route to rivals won by it), empty for none: the route won most, unless a third or more were won
     * another way, which is a mix. Rivals won by trade, which older saves have, count as they did.
     */
    public static Optional<TribeCard> decide(Map<Route, Integer> wins) {
        Route best = Route.RAID;
        int all = 0;
        for (Route r : Route.values()) {
            all += wins.getOrDefault(r, 0);
            if (wins.getOrDefault(r, 0) > wins.getOrDefault(best, 0)) best = r;
        }
        if (all == 0) return Optional.empty();
        return Optional.of((all - wins.getOrDefault(best, 0)) * 3 >= all ? INDUSTRIOUS : of(best));
    }

    /**
     * What one player holds: every card ever earned, the active one (the latest), the tribe it was last awarded for
     * (so one tribe awards once), and the day its ability was last used.
     */
    public record Held(Set<TribeCard> earned, Optional<TribeCard> active, Optional<UUID> awardedFor, long lastUsedDay) {
        public static final Held NONE = new Held(Set.of(), Optional.empty(), Optional.empty(), -1);

        public Held {
            earned = earned.isEmpty() ? Set.of() : Set.copyOf(EnumSet.copyOf(earned));
        }

        /** Whether this tribe has already given its card. */
        public boolean awarded(UUID tribe) { return awardedFor.filter(tribe::equals).isPresent(); }

        /** The tribe won all its rivals and earned {@code card}: it becomes active and joins the earned set. */
        public Held award(TribeCard card, UUID tribe) {
            EnumSet<TribeCard> e = earned.isEmpty() ? EnumSet.noneOf(TribeCard.class) : EnumSet.copyOf(earned);
            e.add(card);
            return new Held(e, Optional.of(card), Optional.of(tribe), lastUsedDay);
        }

        /** Win DNA is paid only toward a card not yet earned, so disbanding and re-founding is no DNA farm. */
        public boolean paysWinDna(Route route) { return !earned.contains(of(route)); }

        /** The active ability may be used once a day. */
        public boolean mayUse(long day) { return active.isPresent() && day != lastUsedDay; }

        public Held used(long day) { return new Held(earned, active, awardedFor, day); }
    }
}
