package dev.primordia.core.contest;

import dev.primordia.core.companion.WingRules;
import dev.primordia.core.contest.TrialTuning.Key;
import dev.primordia.core.people.Contest;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.SplittableRandom;

/** A race round the gates of a colosseum (docs/championships.md): how fast a body is, when a gate counts, and who is ahead. Where the gates are is {@link RaceCourse}'s. */
public final class RaceRules {
    private RaceRules() {}

    /** What a race is run in. */
    public enum Medium { GROUND, AIR, WATER }

    /** Gates round the sand, rounds of them, and how many a racer passes in all. */
    public static final int GATES = 8, LAPS = 3, ALL = GATES * LAPS;
    /** Blocks from a gate's middle that still are inside it, and how far over the ground somebody is who runs under one. */
    public static final double INSIDE = 3.5, UNDER = 3;

    /** What a race of this contest is run in, in a colosseum under water or not. */
    public static Medium medium(Contest contest, boolean drowned) { return drowned ? Medium.WATER : contest == Contest.AIR_COURSE ? Medium.AIR : Medium.GROUND; }

    public static int limit() { return (int) (TrialTuning.now(Key.RACE_SECONDS) * 20); }

    /** Ticks a gate costs one who ran under it. */
    public static int penalty() { return (int) (TrialTuning.now(Key.RACE_UNDER) * 20); }

    // ---- how fast -----------------------------------------------------------------------------------------------------

    /** Blocks a tick a player runs whose body is no faster or slower than a person. */
    static final double RUN = .2806;
    /** What of a level glide's speed is left round the gates, with their climbs and turns. */
    private static final double ROUND = .9;

    /** @param pace the body's speed beside a person's. The game holds a player's within the same bounds ({@code Forms.applyStats}). */
    static double ground(double pace) { return RUN * clamp(pace, .6, 1.6); }

    static double air(WingRules.Wings w) { return w.cruise() * ROUND; }

    /** Minecraft's own push and drag under water, at a sprint: a body that swims is pushed half as its legs run, and held back no more than on land; others are as slow as anybody. */
    static double water(double pace, boolean swims) {
        double legs = .13 * clamp(pace, .6, 1.6);
        return swims ? (.02 + (legs - .02) * .5) / .277 : .02 / .1;
    }

    /** How a racer does that day: their pace times this. */
    public static double spread(long seed) { return 1 + TrialTuning.now(Key.RACE_SPREAD) * (2 * new SplittableRandom(seed).nextDouble() - 1); }

    // ---- the gates ----------------------------------------------------------------------------------------------------

    /** What somebody by a gate has done: nothing, gone through it, or passed under it, which costs them time. */
    public enum Pass { NO, THROUGH, UNDER }

    /**
     * Whether a racer passes a gate now.
     *
     * @param off   blocks from its middle, level
     * @param up    blocks over its middle, less than 0 below
     * @param high  blocks over the ground under it
     * @param flies whether the racer is on their wings
     */
    public static Pass pass(Medium in, double off, double up, double high, boolean flies) {
        if (off > INSIDE) return Pass.NO;
        return switch (in) {
            case GROUND -> Math.abs(up) <= INSIDE ? Pass.THROUGH : Pass.NO;
            case WATER -> off * off + up * up <= INSIDE * INSIDE ? Pass.THROUGH : Pass.NO;
            case AIR -> off * off + up * up <= INSIDE * INSIDE ? Pass.THROUGH : !flies && up < 0 && high <= UNDER ? Pass.UNDER : Pass.NO;
        };
    }

    /**
     * How far a racer has come.
     *
     * @param gates  how many they have passed
     * @param time   the tick they passed the last of them
     * @param under  how many of them they passed under
     * @param each   ticks that every gate costs them, for a body above the class of the race ({@link BodyClass#gate})
     */
    public record Run(int racer, int gates, int time, int under, int each) {
        public Run(int racer, int gates, int time, int under) { this(racer, gates, time, under, 0); }

        public Run passed(int now, Pass how) { return how == Pass.NO || gates >= ALL ? this : new Run(racer, gates + 1, now, under + (how == Pass.UNDER ? 1 : 0), each); }

        /** The gate they make for, from 0. */
        public int next() { return gates % GATES; }

        /** When they passed the last one, with what the others cost them. */
        public int counts() { return time + owes(); }

        /** The ticks they have to add so far. */
        public int owes() { return under * penalty() + gates * each; }

        /** Whether they have passed them all, and the time they owe has gone by. */
        public boolean home(int now) { return gates >= ALL && counts() <= now; }
    }

    /** Whoever passed more gates is ahead, then whoever was there sooner. */
    public static final Comparator<Run> AHEAD = Comparator.comparingInt((Run r) -> -r.gates()).thenComparingInt(Run::counts).thenComparingInt(Run::racer);

    public static List<Run> order(List<Run> all) {
        List<Run> out = new ArrayList<>(all);
        out.sort(AHEAD);
        return out;
    }

    /** From 1. */
    public static int place(List<Run> all, int racer) {
        List<Run> by = order(all);
        for (int i = 0; i < by.size(); i++) if (by.get(i).racer() == racer) return i + 1;
        return by.size();
    }

    /** Whether it is over: as many are home as go on, or time is up. */
    public static boolean over(List<Run> all, int through, int now) { return now >= limit() || all.stream().filter(r -> r.home(now)).count() >= through; }

    /** Ticks somebody takes for a race of so many blocks a round. */
    public static double takes(Build b, Medium in, double round, double spread) {
        return LAPS * round / (b.pace(in) * spread) + (in == Medium.AIR && b.air() <= 0 ? ALL * penalty() : 0);
    }

    static double clamp(double v, double lo, double hi) { return Math.max(lo, Math.min(hi, v)); }
}
