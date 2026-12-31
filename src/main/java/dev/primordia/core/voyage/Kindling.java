package dev.primordia.core.voyage;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * What waits at the Kiln (Spore parity C1): the forge's own voice, which speaks once a town first rekindles it, and the
 * Kindling it gives, a belt tool that raises a whole planet to Living in one use. A town has {@link #CHARGES} uses of
 * it for good; nothing fills it again. Pure; the game side is {@code neoforge.voyage.KilnScene} and
 * {@code neoforge.voyage.KindlingTool}. Names are placeholders.
 */
public final class Kindling {
    private Kindling() {}

    /** Uses a town has, for good. */
    public static final int CHARGES = 42;
    /** Different worlds in the Gloam's space a town wakes with it to finish the stage. */
    public static final int WAKE = 5;
    /** The find that lets a ship fit it: given to every member of a town that rekindled the Kiln. */
    public static final String FIND = "kindling";
    /** Worlds a town must have brought to Living to be spoken to as a gardener. */
    public static final int GARDENER_WORLDS = 3;

    /** Why the Kindling does nothing over a place. */
    public enum Refusal {
        /** The town has used every charge. */
        SPENT,
        /** Not over a planet: the home world, or the Deep. */
        NOT_A_PLANET,
        /** The Kiln itself and the end: story places nobody raises. */
        STORY,
        /** The planet is Living already. */
        LIVING
    }

    /**
     * Why a use is refused, or empty. Another team living there never refuses it: it only ever moves both gauges toward
     * the middle and the level up ({@link #raised}), so no colony's climate is lowered and nothing anyone built is
     * undone, the same test the climate tools use ({@link Climate#refusal}).
     *
     * @param used     charges this town has used
     * @param planet   whether the ship is over a planet at all
     * @param story    whether it is the Kiln or another place the story keeps as it is
     * @param stage    the planet's level now
     */
    public static Optional<Refusal> refusal(int used, boolean planet, boolean story, TerraRules.Stage stage) {
        if (used >= CHARGES) return Optional.of(Refusal.SPENT);
        if (!planet) return Optional.of(Refusal.NOT_A_PLANET);
        if (story) return Optional.of(Refusal.STORY);
        if (stage == TerraRules.Stage.LIVING) return Optional.of(Refusal.LIVING);
        return Optional.empty();
    }

    /** Whether the raised climate is never further from the middle than before, on either gauge: true for every climate. */
    public static boolean neverLowers(Climate was) {
        Climate now = raised(was);
        return Math.abs(now.air() - Climate.BEST) <= Math.abs(was.air() - Climate.BEST) && Math.abs(now.heat() - Climate.BEST) <= Math.abs(was.heat() - Climate.BEST)
                && Math.abs(now.water() - Climate.BEST) <= Math.abs(was.water() - Climate.BEST)
                && now.rooted() >= was.rooted();
    }

    /** Charges left after this many uses. */
    public static int left(int used) {
        return Math.max(0, CHARGES - used);
    }

    /**
     * The climate a planet is given: every gauge at its best and every row of life counted as filled, so it holds at
     * Living without a census. Where it began is kept, as a raised world's always is.
     */
    public static Climate raised(Climate was) {
        return was.withGauges(Climate.BEST, Climate.BEST, Climate.BEST).withRooted(3);
    }

    /**
     * Whether every Living world in the Gloam's space counts as woken, however it came to live: the charges a town has
     * left are too few for the worlds it still has to wake. So a town that lit the Kiln can always finish.
     */
    public static boolean livingCount(int woken, int left) {
        return woken < WAKE && left < WAKE - woken;
    }

    // ---- the forge's voice -------------------------------------------------------------------------------------

    /** How the town dealt with the Gloam, who held the hearth. */
    public enum Gloam {
        /** The town met them and made peace, or allied: they start at war, so anything else is a peace made. */
        PEACE,
        /** The town beat their cordon or their war parties. */
        BROKE,
        /** Neither: the hearth was reached some other way. */
        NEITHER
    }

    /** How the speech ends, by what the town did. Each has its own last lines. */
    public enum Ending {
        /** Raised many worlds: the forge was lit to make more life, and they already did. */
        GARDENER,
        /** Made peace with the Gloam. */
        PEACEMAKER,
        /** Broke the Gloam by force. */
        BREAKER,
        /** None of those stand out. */
        WAYFARER
    }

    /**
     * The ending a town hears. Worlds raised come first, since that is what the Kindling is for; then how the Gloam
     * were dealt with.
     */
    public static Ending ending(int worldsLiving, Gloam gloam) {
        if (worldsLiving >= GARDENER_WORLDS) return Ending.GARDENER;
        return switch (gloam) {
            case PEACE -> Ending.PEACEMAKER;
            case BROKE -> Ending.BREAKER;
            case NEITHER -> Ending.WAYFARER;
        };
    }

    /**
     * One line the forge says: a lang key under {@code primordia.kiln.voice.} and its arguments.
     */
    public record Line(String key, List<String> args) {
        public Line(String key, String... args) {
            this(key, List.of(args));
        }
    }

    /**
     * Everything the forge says, in order: it wakes, it names who you were (your philosophy), it counts the worlds you
     * raised, it speaks to how you dealt with the Gloam, then the ending's lines and the gift.
     *
     * @param town         the town's name, or the player's for one with no town
     * @param philosophy   the player's philosophy
     * @param worldsLiving worlds their team has brought to Living
     * @param extra        lines that finished relic sets have opened (Spore parity C2), as keys; usually none
     */
    public static List<Line> speech(String town, Philosophy philosophy, int worldsLiving, Gloam gloam, List<String> extra) {
        List<Line> out = new ArrayList<>();
        out.add(new Line("wake", town));
        out.add(new Line("who." + philosophy.id(), philosophy.displayName));
        out.add(worldsLiving == 0 ? new Line("worlds.none") : worldsLiving == 1 ? new Line("worlds.one") : new Line("worlds.many", Integer.toString(worldsLiving)));
        out.add(new Line("gloam." + gloam.name().toLowerCase(java.util.Locale.ROOT)));
        Ending e = ending(worldsLiving, gloam);
        String id = e.name().toLowerCase(java.util.Locale.ROOT);
        out.add(new Line("end." + id + ".1"));
        out.add(new Line("end." + id + ".2"));
        for (String x : extra) out.add(new Line(x));
        out.add(new Line("gift", Integer.toString(CHARGES)));
        return out;
    }

    // ---- who draws on which charges ----------------------------------------------------------------------------

    /**
     * The Kindling's charges, kept in pools. A pool is made when someone who holds none rekindles the hearth; it belongs
     * to them and to the town they are in, and anyone who joins that town later draws on it too. A player keeps the
     * pool they were given wherever they go, so leaving a town, founding another or lighting the hearth again never
     * makes fresh charges: every player draws on at most one pool of 42.
     */
    public static final class Pools {
        /** The pool each player draws on. */
        public final java.util.Map<java.util.UUID, java.util.UUID> ofPlayer = new java.util.LinkedHashMap<>();
        /** The pool each town draws on. */
        public final java.util.Map<java.util.UUID, java.util.UUID> ofTown = new java.util.LinkedHashMap<>();
        /** Charges used from each pool. */
        public final java.util.Map<java.util.UUID, Integer> used = new java.util.LinkedHashMap<>();

        /** The pool a player draws on: their own, or their town's; empty if neither has one. */
        public Optional<java.util.UUID> of(java.util.UUID player, Optional<java.util.UUID> town) {
            java.util.UUID own = ofPlayer.get(player);
            if (own != null) return Optional.of(own);
            return town.map(ofTown::get);
        }

        /**
         * Someone has rekindled the hearth. They and their town draw on the pool they already have, or a new one made
         * for them; nobody who already holds a pool is moved to another.
         *
         * @param fresh the id for a new pool, if one is made
         * @return whether a new pool was made
         */
        public boolean light(java.util.UUID player, Optional<java.util.UUID> town, java.util.UUID fresh) {
            Optional<java.util.UUID> had = of(player, town);
            java.util.UUID pool = had.orElse(fresh);
            ofPlayer.putIfAbsent(player, pool);
            town.ifPresent(t -> ofTown.putIfAbsent(t, pool));
            if (had.isPresent()) return false;
            used.put(pool, 0);
            return true;
        }

        /** A player joins a town: if they have no pool and it does, they draw on it from now on. */
        public void joined(java.util.UUID player, java.util.UUID town) {
            java.util.UUID pool = ofTown.get(town);
            if (pool != null) ofPlayer.putIfAbsent(player, pool);
        }

        public int used(java.util.UUID pool) {
            return used.getOrDefault(pool, 0);
        }

        public void spend(java.util.UUID pool) {
            used.merge(pool, 1, Integer::sum);
        }
    }
}
