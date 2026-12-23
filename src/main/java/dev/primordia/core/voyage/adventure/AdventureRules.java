package dev.primordia.core.voyage.adventure;

import dev.primordia.core.voyage.adventure.Adventure.Act;
import dev.primordia.core.voyage.adventure.Adventure.Goal;

import java.util.List;
import java.util.SplittableRandom;

/**
 * How an adventure goes: once a second its party's state is looked at ({@link Seen}) and moves it on ({@link #step}).
 * What comes for a party grows with the planet's ring and never with how many players there are. Pure.
 */
public final class AdventureRules {
    private AdventureRules() {}

    /** The most foes a file may ask for at a time, and the most there are in all once the place adds its own. */
    public static final int MOST_FOES = 4, MOST_AT_ONCE = 8;
    /** Seconds between two waves of a defence. */
    public static final int WAVE = 20;
    /** How near its party has to be: to have reached a site, to be defending it, and to hand over at the end of the way. */
    public static final double REACH = 8, HOLD = 16, ARRIVE = 5;
    /** How near a foe gnaws at what is kept, and how near what is carried is taken up. */
    public static final double GNAW = 3, TAKE = 3;
    /** Two adventures are never played closer than this, nor one nearer than this to somebody's land. */
    public static final int APART = 200, CLEAR_OF_LAND = 48;
    /** How far from where ships land a site lies. */
    public static final int NEAREST = 90, FURTHEST = 170;
    /** Places tried for a site before a planet is called full. */
    public static final int TRIES = 32;
    /** Who shares a goal and its reward: players of the party this near the site. */
    public static final double PARTY_RANGE = 160;
    /** One relic site in this many starts an adventure. */
    public static final int RELIC_ONE_IN = 2;

    /** How far along it is: the goal it is on, the seconds counted there, and what is left of the thing kept or carried. */
    public record State(int goal, int count, int left) {}

    public enum Outcome { GOES_ON, NEXT, DONE, FAILED }

    public record Step(State state, Outcome outcome) {}

    /**
     * What the party's second was like.
     *
     * @param near    whether one of them is where the goal is
     * @param hits    how many hits the thing kept or carried took
     * @param arrived whether who is walked, or what is carried, is at the end of the way
     * @param dead    whether the beast, or who is walked, has died
     */
    public record Seen(boolean near, int hits, boolean arrived, boolean dead) {}

    public static State start(Adventure a) {
        return at(a, 0);
    }

    private static State at(Adventure a, int goal) {
        return new State(goal, 0, goal < a.goals().size() ? a.goals().get(goal).strength() : 0);
    }

    /** The goal the party is on. A saved number past the end of a file that got shorter is its last. */
    public static Goal goal(Adventure a, State s) {
        return a.goals().get(Math.max(0, Math.min(s.goal(), a.goals().size() - 1)));
    }

    /** One second of an adventure. */
    public static Step step(Adventure a, State s, Seen seen) {
        Goal g = goal(a, s);
        int left = Math.max(0, s.left() - Math.max(0, seen.hits()));
        boolean keeps = g.act() == Act.DEFEND || g.act() == Act.CARRY;
        if (keeps && left == 0 || g.act() == Act.ESCORT && seen.dead()) return new Step(new State(s.goal(), s.count(), left), Outcome.FAILED);
        // A defence waits while nobody is there: it is no use standing far off until the time is up.
        int count = s.count() + (seen.near() ? 1 : 0);
        boolean done = switch (g.act()) {
            case REACH -> seen.near();
            case DEFEND -> count >= g.seconds();
            case ESCORT, CARRY -> seen.arrived();
            case DEFEAT -> seen.dead();
        };
        if (!done) return new Step(new State(s.goal(), count, left), Outcome.GOES_ON);
        State next = at(a, s.goal() + 1);
        return new Step(next, next.goal() >= a.goals().size() ? Outcome.DONE : Outcome.NEXT);
    }

    /** Whether a defence's next wave comes in this second: at the start and every {@link #WAVE} seconds, but not in the last ten. */
    public static boolean wave(Goal g, int count) {
        return g.act() == Act.DEFEND && count % WAVE == 0 && count + 10 <= g.seconds();
    }

    /** How many foes come at a time on a planet of this ring, with this many of them there already. */
    public static int foes(Goal g, int ring, int there) {
        if (g.foes() == 0) return 0;
        return Math.max(0, Math.min(g.foes() + Math.max(0, ring) / 2, MOST_AT_ONCE - there));
    }

    /** How full the bar on the screen is. {@code way} is how much of the way is behind them, 0 to 1. */
    public static float bar(Goal g, State s, double way) {
        double v = switch (g.act()) {
            case REACH -> 0;
            case DEFEND -> (double) s.count() / g.seconds();
            case ESCORT -> way;
            case CARRY -> (double) s.left() / g.strength();
            case DEFEAT -> 1 - way;
        };
        return (float) Math.max(0, Math.min(1, v));
    }

    /** DNA for finishing: all of it once, then a third, and nothing twice in a day. */
    public static int dna(Adventure a, int before, boolean today) {
        return today ? 0 : before == 0 ? a.dna() : a.dna() / 3;
    }

    /** Days left when a new day starts: a day nobody of the party played isn't counted. */
    public static int daysLeft(int left, boolean played) {
        return played ? left - 1 : left;
    }

    /** The {@code n}th place to try for a site, counted from where ships land: the same for the same party and planet. */
    public static int[] place(long seed, int n) {
        SplittableRandom r = new SplittableRandom(seed * 31 + n * 0x9E3779B97F4A7C15L);
        double a = r.nextDouble() * Math.PI * 2, d = NEAREST + (FURTHEST - NEAREST) * r.nextDouble() + 24 * (n / 8);
        return new int[]{(int) Math.round(Math.cos(a) * d), (int) Math.round(Math.sin(a) * d)};
    }

    /** Whether a place is far enough from every one already taken. */
    public static boolean apart(int x, int z, List<int[]> taken, double by) {
        for (int[] t : taken) if (Math.hypot(t[0] - x, t[1] - z) < by) return false;
        return true;
    }
}
