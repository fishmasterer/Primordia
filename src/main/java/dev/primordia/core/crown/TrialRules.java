package dev.primordia.core.crown;

import dev.primordia.core.social.Display;
import dev.primordia.core.social.SocialRules;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.random.RandomGenerator;

/**
 * The trial of whoever came to befriend an apex: it attacks one of them for a bout, and then shows a row of moods to answer. Trust is
 * counted in rows. The four trials are in {@link Crown.Step}, set to last about as long as that land's fight (docs/crowns.md).
 */
public final class TrialRules {
    private TrialRules() {}

    /**
     * @param moods    how many it shows in one row
     * @param seconds  how long each may be answered
     * @param attacks  how many it makes in a bout before
     * @param rows     how many rows without a slip win one player its trust
     * @param patience how many failed rows running lose it
     */
    public record Trial(int moods, double seconds, int attacks, int rows, int patience) {
        public int ticks() { return (int) Math.round(seconds * 20); }

        /** The trust it takes from a group of so many, in rows: more for more of them, as it has more health in a fight. */
        public double goal(int players) { return rows * ArenaRules.health(players); }
    }

    /** What is lost, in rows: by a wrong or late answer, by a light and a heavy blow that lands, and by going down. */
    public static final double SLIP = 0.25, LIGHT = 0.5, HEAVY = 1, DOWN = 1;
    /** What its favourite food is worth, in rows; {@link SocialRules#MAX_FOOD_GIFTS} times at most. */
    public static final double FOOD = 0.5;
    /** The least and the most a row is worth, by how the displays compare with its own. */
    public static final double WORST = 0.85, BEST = 1.25;

    /** A bout is over after this long, even if it has not made all its attacks. The row after it is then worth less, but at least {@link #UNTESTED}. */
    public static final int BOUT_MOST = 20 * 20;
    public static final double UNTESTED = 0.25;
    /** With no attack at all by now somebody hides from it. They are told so this often, and the bout goes on until they come out. */
    public static final int HIDDEN = 8 * 20;

    /** Whether a bout is over after so many ticks and attacks. One without any never is: nobody wins its trust by hiding. */
    public static boolean over(int ticks, int made, int attacks) { return made >= attacks || made > 0 && ticks >= BOUT_MOST; }
    /** It turns to them for at least the first of these before it shows a mood, and comes nearer for at most the second. */
    public static final int TURN = 20, TURN_MOST = 100;
    /** Between two moods of a row. */
    public static final int PAUSE = 12;
    /** How far off, from edge to edge, it can still see an answer, and how near it comes for one. */
    public static final double SEES = 12, NEARS = 5;

    /** What one display is worth, as a share of a row's part. */
    public static double quality(int power, int its) { return Math.clamp(SocialRules.quality(power, its), WORST, BEST); }

    /** What a clean row is worth: the mean of its answers, less if it was not tested by all the attacks before. */
    public static double row(double qualities, int moods, int made, int attacks) {
        return qualities / moods * Math.clamp(made / (double) attacks, UNTESTED, 1);
    }

    /** What it asks for next: something the one before it can do, and not the same twice running if they can do more than one. */
    public static Display asks(Map<Display, Integer> powers, Display last, RandomGenerator rng) {
        List<Display> can = new ArrayList<>();
        for (Display d : Display.values()) if (powers.getOrDefault(d, 0) > 0) can.add(d);
        if (can.size() > 1) can.remove(last);
        return can.isEmpty() ? Display.CALL : can.get(rng.nextInt(can.size()));
    }
}
