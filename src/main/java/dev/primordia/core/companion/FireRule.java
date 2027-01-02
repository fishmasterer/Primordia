package dev.primordia.core.companion;

/**
 * How a {@link Shot} fires in a player's hands (Sky, 23 Dec 2026: "it's not fun when ALL the shooting weapons have wind
 * ups"). Every part shoots its own way, after Starfield's guns, and all but the rail spine fire the moment the trigger is
 * pulled. Creatures don't use this: they keep the tells and the pace in {@link Shot}, so that what they do can be dodged.
 *
 * @param mode what holding the trigger does
 * @param every ticks from one shot to the next, at the least
 * @param charge ticks it winds up first; 0 for all but the rail spine
 * @param damage what each projectile does, as a share of the shooter's attack
 * @param pool what an acid pool does each time it burns, as a share of attack
 * @param shots how many in a row overheat it ({@link Strain})
 * @param coolTicks from full heat to cold, at the first level of a part
 * @param reach how far it flies, blocks
 * @param speed how fast, blocks per tick; at most {@link #FASTEST}
 * @param spread how far off it may go when fired without aiming, degrees
 */
public record FireRule(Mode mode, int every, int charge, double damage, double pool, int shots, int coolTicks, double reach, double speed, double spread) {
    public enum Mode {
        /** Fires for as long as the trigger is held. */
        AUTO,
        /** A shot for each pull. */
        SEMI,
        /** Three at once for each pull: best up close. */
        SCATTER,
        /** An arc onto where you look. */
        LOB,
        /** Winds up, then waits for the trigger to be let go. */
        CHARGE;

        public String id() { return name().toLowerCase(java.util.Locale.ROOT); }
    }

    private static final FireRule
            SPIT = new FireRule(Mode.SEMI, 10, 0, 0.3, 0, 8, 160, 36, 2.4, 1.5),
            QUILLS = new FireRule(Mode.SCATTER, 16, 0, 0.4, 0, 6, 200, 28, 2.4, 1),
            ACID = new FireRule(Mode.LOB, 24, 0, 0.6, 0.2, 4, 220, 26, 0, 0),
            BEAM = new FireRule(Mode.AUTO, 4, 0, 0.22, 0, 30, 120, 64, 3.8, 1.5),
            RAIL = new FireRule(Mode.CHARGE, 14, 22, 2.0, 0, 5, 180, 96, 3.85, 0.5),
            STUN = new FireRule(Mode.SEMI, 8, 0, 0.45, 0, 12, 144, 48, 2.8, 1),
            SPARKS = new FireRule(Mode.SCATTER, 16, 0, 0.4, 0, 6, 170, 20, 2.4, 1);

    public static FireRule of(Shot s) {
        return switch (s) {
            case SPIT -> SPIT;
            case QUILLS -> QUILLS;
            case ACID -> ACID;
            case BEAM -> BEAM;
            case RAIL -> RAIL;
            case STUN -> STUN;
            case SPARKS -> SPARKS;
        };
    }

    /** A click this long before the part is ready again still counts, ticks, so quick clicking never drops a shot. */
    public static final int EARLY_TICKS = 6;
    /** A target this near where you look pulls the shot onto it, degrees: less when you aim yourself. */
    public static final double HELP_DEG = 6, HELP_AIMED_DEG = 3;
    /** And only this close, blocks: beyond it, the aim is all yours. */
    public static final double HELP_RANGE = 32;
    /** Ticks a shot flies at the most. */
    public static final int LIFE_TICKS = 60;

    /** The most the game tells a client of how fast something flies is 3.9 blocks a tick: nothing may be faster. */
    public static final double FASTEST = 3.89;

    /** The same, flying so many times as fast and as far, as far as the game can show it. What it does on the way is the first rule's to say. */
    public FireRule further(double times) {
        return new FireRule(mode, every, charge, damage, pool, shots, coolTicks, reach * times, Math.max(speed, Math.min(FASTEST, speed * times)), spread);
    }

    /** What one projectile does. A weak body's shot has the same floor as a creature's, scaled down with it. */
    public double hit(Shot s, double attack) { return s.hit(attack) * damage / s.damage; }

    /** What an acid pool does each time it burns. */
    public double pool(double attack) { return Math.max(Shot.MIN_DAMAGE / 2, attack * pool); }

    /** What is left of a hit after flying {@code blocks}: full for half its reach, half at the end of it; a rail spike loses nothing. */
    public double left(double blocks) { return mode == Mode.CHARGE ? 1 : Shot.falloff(blocks, reach / 2, reach); }

    /** Everything one pull does to a target that takes all of it, in attacks. */
    public double worth(Shot s) { return s.count * damage + pool * Shot.POOL_TICKS / Shot.POOL_EVERY; }

    /** Ticks one shot of a burst takes. */
    public int pace() { return every + charge; }

    /** How far a glob of spit falls over {@code dist} blocks: aimed this much higher, it lands where it was meant to. */
    public double drop(double dist) {
        double ticks = speed <= 0 ? 0 : dist / speed;
        return 0.5 * Shot.GRAVITY * ticks * ticks * 1.05;
    }
}
