package dev.primordia.core.voyage;

import java.util.Optional;

/**
 * What can go wrong at a colony (the anti-grind contract: nothing bad happens while you can't answer it). At most once
 * a day, and never while the whole team is offline, a colony may be raided or its land fall sick. With one of the team
 * online who has a ship it is a fight they can go to; if nobody comes the colony's turrets settle it, and the most it
 * can cost is a quarter of the spice in the store. Pure.
 */
public final class Threats {
    private Threats() {}

    /** Dawns between threats, on average, at one colony. */
    public static final int ONE_IN = 8;
    /** Dawns a new colony is left alone. */
    public static final int PEACE = 3;
    /** Ticks the team has to reach a colony in their system before its turrets settle it. */
    public static final int ANSWER_WITHIN = 20 * 60 * 5;
    /** The same when nobody is flying in that system: they are at home with a ship to fetch, or at another star. */
    public static final int ANSWER_FROM_HOME = 2 * ANSWER_WITHIN;

    public enum Kind {
        RAID("raid"), BLIGHT("blight");

        public final String id;

        Kind(String id) {
            this.id = id;
        }
    }

    /** What happens to a colony today, the same however often it is asked. */
    public static Optional<Kind> today(long seed, String colony, long day, long founded) {
        return today(seed, colony, day, founded, 1);
    }

    /** As above, with raids that many times more rarely (Pirates-B-Gone's 3); blights come as often. */
    public static Optional<Kind> today(long seed, String colony, long day, long founded, int raidsRarer) {
        if (day - founded < PEACE) return Optional.empty();
        long h = SpiceRules.mix(seed ^ SpiceRules.mix(colony.hashCode() * 31L + day));
        if (Math.floorMod(h, (long) ONE_IN) != 0) return Optional.empty();
        Kind k = ((h >> 20) & 1) == 0 ? Kind.RAID : Kind.BLIGHT;
        if (k == Kind.RAID && Math.floorMod(h >> 24, (long) Math.max(1, raidsRarer)) != 0) return Optional.empty();
        return Optional.of(k);
    }

    /**
     * Spice lost when nobody answered. A turret halves it and two stop it.
     *
     * @param rank the town's highest rank among those on, which sets the share, as in Spore: up to a quarter
     * @param full the server plays for full stakes: the whole store is at risk
     */
    public static int loss(int stored, int turrets, boolean full, int rank) {
        if (turrets >= 2) return 0;
        int most = full ? stored : (int) (stored * dev.primordia.core.voyage.fight.RankScale.taken(rank));
        return turrets == 1 ? most / 2 : most;
    }

    /** What comes to land at this level: raiders wear the Gloam's body, and the Gloam never come onto Living land. */
    public static Kind at(Kind kind, TerraRules.Stage stage) {
        return stage == TerraRules.Stage.LIVING ? Kind.BLIGHT : kind;
    }

    /** How many come when it is a fight. */
    public static int party(TerraRules.Stage stage) {
        return 3 + stage.ordinal();
    }
}
