package dev.primordia.core.voyage.mind;

import dev.primordia.core.voyage.SpiceRules;
import dev.primordia.core.voyage.Temperament;

import java.util.SplittableRandom;

/**
 * What an empire has to act with, besides its stars (brief I, "means"; Spore's {@code cEmpire} keeps the same fields):
 * its quirk, the level of its arms (1 to 5), and what follows from that for fights nobody watches: fighters, bombers,
 * turret damage and health, how far its ships go, and the sum and chance with which it sues for peace. Everything here
 * comes from the seed and stays; only the treasury moves, and it is kept apart ({@link EmpireTurns.World#treasury}).
 * Pure.
 */
public record Means(Quirk quirk, int arms, int fighters, int bombers, int turretDamage, int turretHealth, double travel, int sueSum, double sueChance) {
    public static final int ARMS_MIN = 1, ARMS_MAX = 5;

    public Means {
        arms = Math.max(ARMS_MIN, Math.min(ARMS_MAX, arms));
    }

    /** An empire's means from the seed. A temperament that fights has its arms one level up. */
    public static Means of(long seed, String empireId, Temperament t) {
        SplittableRandom r = new SplittableRandom(SpiceRules.mix(seed ^ empireId.hashCode() * 0x2545F4914F6CDD1DL));
        int arms = 1 + r.nextInt(4) + (t.fights() ? 1 : 0);
        return withArms(Quirk.roll(seed, empireId), arms, r.nextLong());
    }

    /** The means that follow from a quirk and a level of arms (an old save brings both). */
    public static Means withArms(Quirk quirk, int arms, long salt) {
        SplittableRandom r = new SplittableRandom(salt);
        int a = Math.max(ARMS_MIN, Math.min(ARMS_MAX, arms));
        return new Means(quirk, a, 2 + a + r.nextInt(2), 1 + a / 2 + r.nextInt(2), 2 + a, 10 + 5 * a, 1 + 0.1 * a,
                100 * (1 + a + r.nextInt(3)), 0.1 + 0.05 * r.nextInt(5));
    }

    // ---- strength and money ------------------------------------------------------------------------------------

    /** Strength in every fight nobody watches: stars, arms and allies. Never below 1. */
    public static int strength(int stars, int arms, int allies) {
        return Math.max(1, 2 * stars + 3 * arms + 4 * allies);
    }

    /** What an empire starts with in its treasury. */
    public int startTreasury() {
        return 60 + 20 * arms;
    }

    /** Credits a treasury gains at a dawn the empire is awake, and the most it holds. */
    public static final int PER_STAR = 4, PER_PACT = 3, TREASURY_MAX = 2000;

    public static long income(int stars, int pacts) {
        return (long) PER_STAR * stars + (long) PER_PACT * pacts;
    }

    /** A treasury after a dawn's income. */
    public static long grown(long treasury, int stars, int pacts) {
        return Math.min(TREASURY_MAX, Math.max(0, treasury) + income(stars, pacts));
    }

    /** A word for a treasury, never the sum: what an empire tells of itself. */
    public static String wealth(long treasury) {
        return treasury < 60 ? "poor" : treasury < 250 ? "modest" : treasury < 800 ? "rich" : "vast";
    }
}
