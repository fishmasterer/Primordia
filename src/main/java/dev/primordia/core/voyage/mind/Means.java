package dev.primordia.core.voyage.mind;

import dev.primordia.core.voyage.SpiceRules;
import dev.primordia.core.voyage.Temperament;

import java.util.SplittableRandom;

/**
 * What an empire has to act with, besides its stars (brief I, "means"; Spore's {@code cEmpire} keeps the same fields):
 * its quirk, the level of its arms (1 to 5), and what follows from that for fights nobody watches: fighters, bombers,
 * turret damage and health, how far its ships go, and the sum and chance with which it sues for peace. Everything here
 * comes from the seed and stays. As in Spore, an empire has no purse: what it does costs it nothing. Pure.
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
                5_000 * (1 + a + r.nextInt(3)), 0.1 + 0.05 * r.nextInt(5));
    }

    // ---- strength ------------------------------------------------------------------------------------

    /** Strength in every fight nobody watches: stars, arms and allies. Never below 1. */
    public static int strength(int stars, int arms, int allies) {
        return Math.max(1, 2 * stars + 3 * arms + 4 * allies);
    }
}
