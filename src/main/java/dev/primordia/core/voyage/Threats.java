package dev.primordia.core.voyage;

import java.util.Optional;

/**
 * What can go wrong at a colony (the anti-grind contract: nothing bad happens while you can't answer it). At most once
 * a day, and never while the whole team is offline, a colony may be raided or its land fall sick. With one of the team
 * in the same star system it is a fight they can go to; otherwise the colony's turrets settle it, and the most it can
 * cost is a quarter of the spice in the store. Pure.
 */
public final class Threats {
    private Threats() {}

    /** Dawns between threats, on average, at one colony. */
    public static final int ONE_IN = 8;
    /** Dawns a new colony is left alone. */
    public static final int PEACE = 3;
    /** Ticks the team has to reach a colony in their system before its turrets settle it. */
    public static final int ANSWER_WITHIN = 20 * 60 * 5;

    public enum Kind {
        RAID("raid"), BLIGHT("blight");

        public final String id;

        Kind(String id) {
            this.id = id;
        }
    }

    /** What happens to a colony today, the same however often it is asked. */
    public static Optional<Kind> today(long seed, String colony, long day, long founded) {
        if (day - founded < PEACE) return Optional.empty();
        long h = SpiceRules.mix(seed ^ SpiceRules.mix(colony.hashCode() * 31L + day));
        if (Math.floorMod(h, (long) ONE_IN) != 0) return Optional.empty();
        return Optional.of(((h >> 20) & 1) == 0 ? Kind.RAID : Kind.BLIGHT);
    }

    /**
     * Spice lost when nobody answered. A turret halves it and two stop it.
     *
     * @param full the server plays for full stakes: the whole store is at risk, not a quarter
     */
    public static int loss(int stored, int turrets, boolean full) {
        if (turrets >= 2) return 0;
        int most = full ? stored : stored / 4;
        return turrets == 1 ? most / 2 : most;
    }

    /** How many come when it is a fight. */
    public static int party(TerraRules.Stage stage) {
        return 3 + stage.ordinal();
    }
}
