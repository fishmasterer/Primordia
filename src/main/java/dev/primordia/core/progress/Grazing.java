package dev.primordia.core.progress;

/**
 * Grazing with a herd (0.17.2), the plant-eater's own verb on land. A herbivore was left with crops and Impress,
 * which copies Spore's much-mocked "two-button Simon Says" befriending, while meat-eaters had the hunt. Now a
 * herbivore can sneak (head down, grazing) among a wild plant-eating herd: the herd doesn't shy away, and after
 * {@link #SECONDS} seconds close to it the herd takes you in. That counts as befriending the species, toward
 * Allied, the way hunting counts toward Dominated. Herd animals in Tokyo Jungle and real grazers work this way:
 * safety in numbers, by staying with the group. Pure rules, so the core tests can check them.
 */
public final class Grazing {
    private Grazing() {}

    /** Stay within this many blocks of the herd, sneaking. */
    public static final double RANGE = 8;
    /** At least this many wild members of one species must be close for it to count as a herd. */
    public static final int MIN_HERD = 2;
    /** Seconds of grazing for the herd to take you in. */
    public static final int SECONDS = 20;
    /** Leave the herd for this long and the time spent so far is lost. */
    public static final int FORGET_SECONDS = 10;

    /** Whether a creature with this diet can graze with herds: plant-eaters only (omnivores can hunt). */
    public static boolean grazes(Diet diet) {
        return diet == Diet.HERBIVORE;
    }

    /** Seconds after another {@code step} seconds with the herd; {@code close} false means you drifted off. */
    public static int advance(int seconds, int step, boolean close, int awaySeconds) {
        if (close) return Math.min(SECONDS, seconds + step);
        return awaySeconds >= FORGET_SECONDS ? 0 : seconds;
    }

    public static boolean accepted(int seconds) {
        return seconds >= SECONDS;
    }
}
