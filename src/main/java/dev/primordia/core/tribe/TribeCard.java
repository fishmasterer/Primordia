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
 * Raids make a tribe Aggressive, trade makes it Industrious, the chief's trials make it Friendly; the route won most
 * decides, and an even split is Industrious, Spore's mixed outcome.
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

    /** The card for these wins (route → rivals won by it): the route won most, a tie is Industrious, none is empty. */
    /**
     * As {@link #decide(Map)}, but a tie between raiding and the trials goes the way the tribe's old camps lean
     * ({@code lean} above 0 Welcoming, below 0 Aggressive; docs/home-finds.md). Old camps count for nothing else.
     */
    public static Optional<TribeCard> decide(Map<Route, Integer> wins, int lean) {
        Optional<TribeCard> card = decide(wins);
        if (lean == 0 || card.isEmpty() || card.get() != INDUSTRIOUS) return card;
        int top = 0;
        for (Route r : Route.values()) top = Math.max(top, wins.getOrDefault(r, 0));
        Route leaned = lean > 0 ? Route.TRIALS : Route.RAID;
        return wins.getOrDefault(leaned, 0) == top ? Optional.of(of(leaned)) : card;
    }

    public static Optional<TribeCard> decide(Map<Route, Integer> wins) {
        Route best = null;
        int top = 0;
        boolean tie = false;
        for (Route r : Route.values()) {
            int n = wins.getOrDefault(r, 0);
            if (n > top) { best = r; top = n; tie = false; }
            else if (n == top && n > 0) tie = true;
        }
        if (best == null) return Optional.empty();
        return Optional.of(tie ? INDUSTRIOUS : of(best));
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
