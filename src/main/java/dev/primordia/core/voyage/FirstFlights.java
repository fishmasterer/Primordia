package dev.primordia.core.voyage;

import dev.primordia.core.progress.CreatureGoals.Goal;

import java.util.Optional;

/**
 * Spore's opening story jobs, its Flight School and the signal after it (SPMissionFlight101, SPMissionStory201), as
 * each new pilot's own first flights: marks over their town, a scan, an animal carried, a sick herd; a wreck on another
 * planet of the home star that holds a drive, the star it names, its ruins and what guards them; then a colony, an
 * empire and a first sale. A step belongs to its pilot, so a friend's is never done for them; the sick herd is shared. Pure.
 */
public final class FirstFlights {
    private FirstFlights() {}

    /** How near a mark a pilot must fly, how high over the ground marks hang, and how far from the pad, in blocks. */
    public static final double MARK_REACH = 9, MARK_UP = 30, MARK_OUT = 72;
    /** How far a scan reaches a flight's own things: on foot with the lens, and with the ship's scanner. */
    public static final double LENS = 24, SCANNER = 64;
    /** How near the pad counts as home, and how near the town's hall as in it. */
    public static final double HOME = 96, TOWN = 64;
    /** Seconds a pilot who isn't shot down must last against the drones, and how much of the hull is left when they break off. */
    public static final int LAST = 90;
    public static final double BREAK_OFF = 0.3;
    /** How far the wreck and the ruins lie from where a pilot first comes down. */
    public static final double AWAY = 90;

    /** What a step is, in order. */
    public enum Step {
        MARKS("marks", 7, 0), SCAN("scan", 1, 0), LIFT("lift", 1, 0), SICK("sick", 5, 1_000),
        WRECK("wreck", 1, 0), RUINS("ruins", 1, 0), DRONES("drones", 3, 0), HOME("home", 1, 2_000),
        COLONY("colony", 1, 1_000), EMPIRE("empire", 1, 0), SELL("sell", 1, 0), BACK("back", 1, 1_000);

        public final String id;
        public final int need;
        /** Money when it is done: at the end of each of Spore's missions. The amounts are ours. */
        public final int pay;

        Step(String id, int need, int pay) {
            this.id = id;
            this.need = need;
            this.pay = pay;
        }
    }

    /**
     * Where a pilot stands.
     *
     * @param step  the step they are on, or as many as there are once all are done
     * @param done  how much of it
     * @param place where its wreck, herd or ruins are, as "dimension|x|z", or ""
     * @param star  the star the wreck names, or -1
     */
    public record State(int step, int done, String place, int star) {
        public static final State FIRST = new State(0, 0, "", -1);

        public Optional<Step> at() {
            return step >= 0 && step < Step.values().length ? Optional.of(Step.values()[step]) : Optional.empty();
        }

        public boolean on(Step s) {
            return step == s.ordinal();
        }

        /** More of this step done; on to the next with the last of it. */
        public State counted(int n) {
            Step s = at().orElse(null);
            if (s == null) return this;
            return done + n >= s.need ? new State(step + 1, 0, "", star) : new State(step, done + n, place, star);
        }

        public State withPlace(String p) {
            return new State(step, done, p, star);
        }

        public State withStar(int s) {
            return new State(step, done, place, s);
        }

        /** Whether the ship has no drive for the stars yet: the wreck holds it. */
        public boolean grounded() {
            return step <= Step.WRECK.ordinal();
        }
    }

    /** Where one of the marks over the town hangs, from the pad: a ring, each a little higher or lower than the last. */
    public static double[] mark(int n) {
        double a = 2 * Math.PI * n / Step.MARKS.need;
        return new double[]{Math.sin(a) * MARK_OUT, MARK_UP + (n % 2 == 0 ? 0 : 10), -Math.cos(a) * MARK_OUT};
    }

    /** The goal tracker's line. {@code star} is the name of the star the wreck names, {@code drive} the level of the pilot's drive. */
    public static Optional<Goal> goal(State s, String star, int drive) {
        return s.at().map(at -> new Goal(switch (at) {
            case MARKS -> "Fly your ship through the marks of light over your town";
            case SCAN -> "Scan the shining animal near your Launch Pad";
            case LIFT -> "Lift an animal with the Lift beam and set it down in your town";
            case SICK -> "Destroy the sick animals near your Launch Pad";
            case WRECK -> "A signal: land on another planet of your home star and scan the wreck there";
            case RUINS -> drive < 2 ? "Fly home and fit the wreck's Far drive in the Shipyard" : "Warp to " + star + ", land on a planet and scan the ruins there";
            case DRONES -> "Fly up and shoot down the drones that guard the ruins";
            case HOME -> "Fly home to your Launch Pad";
            case COLONY -> "Found an outpost with the Outpost Kit you were given";
            case EMPIRE -> VoyageGuide.meetEmpire(drive);
            case SELL -> "Sell spice to an envoy at a Trade Post";
            case BACK -> "Fly home to your Launch Pad";
        }, s.done(), at.need));
    }
}
