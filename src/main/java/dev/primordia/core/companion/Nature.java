package dev.primordia.core.companion;

import dev.primordia.core.anim.Personality;
import dev.primordia.core.part.CreatureProfile;
import dev.primordia.core.part.Stats;
import dev.primordia.core.progress.Diet;


/**
 * What a creature is like, read from its body with a small lean of its own: how bold and how patient, each from about -1
 * to 1. The two make one of the four {@link Personality temperaments}. It changes how far, when and in what manner a
 * companion does a thing, never whether it does it, and no nature is stronger than another. Players are never told which
 * one a creature has: it shows in how it moves.
 */
public record Nature(double bold, double patient) {
    /** How far its own lean goes either way: two of one species may differ, but a bulwark is never timid. */
    public static final double LEAN = 0.35;

    /** @param alpha grown from a herd's leader, which stands its ground. */
    public static Nature of(CreatureProfile body, Diet diet, boolean alpha, long seed) {
        Stats s = body.stats();
        // Measured from the middle of what wild species come out with, so a biome holds some of each.
        double bold = cap((s.health() - 14) / 18, 0.5) + cap((s.defence() - 6) / 10, 0.4) + cap((s.attack() - 2) / 5, 0.4)
                + (diet == Diet.CARNIVORE ? 0.2 : diet == Diet.HERBIVORE ? -0.2 : 0) + (alpha ? 0.4 : 0);
        double patient = cap((0.222 - s.speed()) * 14, 0.7) + cap((s.perception() - 11) / 12, 0.4)
                + (body.abilities().contains(Abilities.STEALTH) ? 0.2 : 0) - (body.abilities().contains(Abilities.SPRINT) ? 0.15 : 0);
        return new Nature(clamp(bold + lean(seed, 0x4E), 1), clamp(patient + lean(seed, 0x50), 1));
    }

    private static double cap(double v, double most) { return clamp(v, most); }

    private static double clamp(double v, double most) { return Math.max(-most, Math.min(most, v)); }

    private static double lean(long seed, int which) {
        long h = (seed ^ which * 0x9E3779B97F4A7C15L) * 0xBF58476D1CE4E5B9L;
        h ^= h >>> 29;
        h *= 0x94D049BB133111EBL;
        h ^= h >>> 32;
        return ((h >>> 11) * 0x1.0p-53 * 2 - 1) * LEAN;
    }

    /** The same creature, this much bolder (or, below 0, warier). */
    public Nature bolder(double by) { return new Nature(bold + by, patient); }

    public Personality temperament() {
        return bold >= 0 ? patient >= 0 ? Personality.LAZY : Personality.PLAYFUL : patient >= 0 ? Personality.CURIOUS : Personality.SKITTISH;
    }

    // ---- how each goes about a hunt -------------------------------------------------------------------------------

    /** How fast it creeps to its place. */
    public static double creep(Personality p) {
        return switch (p) {
            case LAZY -> 0.65;
            case CURIOUS -> 0.75;
            case PLAYFUL -> 0.95;
            case SKITTISH -> 0.85;
        };
    }

    /** Ticks before it makes for its place: a lazy one is slow to get going. */
    public static int settles(Personality p) { return p == Personality.LAZY ? 30 : 0; }

    /** What a packmate sees as the owner strikes. */
    public record Moment(int since, boolean danger, boolean preyTurnedAway, boolean anotherIsIn, boolean alone) {}

    /** The longest any of them holds back once its owner has struck, ticks. */
    public static final int LONGEST_WAIT = 40;

    /**
     * Whether it goes in now: a playful one is first, a lazy one a beat late, a curious one waits for the prey to look
     * away, and a skittish one for somebody else to go first. None waits while its owner is being hurt.
     *
     * @param shy it hangs back from this kind, which has knocked it out before.
     */
    public static boolean goesIn(Personality p, Moment m, boolean shy) {
        if (m.danger()) return true;
        int since = m.since() - (shy ? 20 : 0);
        if (since < 0) return false;
        return since >= LONGEST_WAIT || switch (p) {
            case PLAYFUL -> true;
            case LAZY -> since >= 12;
            case CURIOUS -> m.preyTurnedAway() || since >= 30;
            case SKITTISH -> m.anotherIsIn() || m.alone() && since >= 15;
        };
    }

}
