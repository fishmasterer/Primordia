package dev.primordia.core.anim;

import java.util.List;

import static dev.primordia.core.anim.FightPose.Ch.*;

/** What troops do between blows, each in its own way: how they hold themselves, fidget, take a hit, cheer and fall. */
public final class FightGestures {
    private FightGestures() {}

    /** Ticks a knocked-out body takes to lie down. */
    public static final int TUMBLES = 9;

    /**
     * How a troop that is knocked down goes over, each its own way: to one side or the other, straight or half turned, at once or
     * after a stagger. It lies as any body that is down.
     *
     * @param age ticks since
     * @return the degrees it is rolled over, 80 or -80 in the end, and those it is turned about
     */
    public static double[] tumble(long seed, double age) {
        long h = (seed ^ 0x51ED270B35A3L) * 0x9E3779B97F4A7C15L;
        h ^= h >>> 32;
        int side = (h & 1) == 0 ? 1 : -1;
        double turn = ((h >>> 1 & 7) - 3.5) * 13, eager = 1.4 + (h >>> 4 & 3) * 0.6, lasts = TUMBLES - 3 + (h >>> 6 & 3), k = Math.max(0, Math.min(1, age / lasts));
        double bounce = age <= lasts ? 0 : 7 * Math.max(0, 1 - (age - lasts) / 5) * Math.abs(Math.sin(Math.PI * (age - lasts) / 5));
        return new double[]{side * (80 * Math.pow(k, eager) - bounce), turn * k};
    }

    private static FightPose p(Object... v) {
        return FightPose.of(v);
    }

    /** On top of how its part stands ready: as it is, low, tall, side-on, drawn back, leaning in, head cocked, coiled round. */
    static final List<FightPose> STANCES = List.of(FightPose.NONE, p(SINK, 0.1, HEAD, 0.05, LEAN, -0.03, TAIL, -0.35), p(LEAN, 0.11, HEAD, -0.09, TAIL, 0.1),
            p(SPIN, 20, YAW, -0.33, TWIST, 0.03, CURL, -0.8), p(REACH, -0.11, SINK, 0.04, HEAD, -0.03, TAIL, -0.2, CURL, 0.5), p(REACH, 0.1, LEAN, -0.05, HEAD, 0.06, TAIL, 0.15),
            p(ROLL, 0.32, YAW, 0.2, CURL, 0.9), p(TWIST, 0.1, SPIN, -12, YAW, 0.2, TAIL, -0.3, CURL, -0.9));

    /** The same on its guard: braced, hunched, reared back, shoulder first, on its heels, pushing back, head turned away, tail round. */
    static final List<FightPose> GUARDS = List.of(FightPose.NONE, p(SINK, 0.12, HEAD, 0.05, LEAN, -0.09), p(LEAN, 0.17, REACH, -0.05, HEAD, -0.12, TAIL, -0.3),
            p(SPIN, 30, YAW, -0.38, TWIST, 0.04), p(REACH, -0.16, SINK, 0.04, STEP, -0.08, CURL, -1.2), p(REACH, 0.14, STEP, 0.08, LEAN, -0.06),
            p(ROLL, 0.28, YAW, 0.3), p(TWIST, 0.13, SPIN, -24, YAW, 0.35, TAIL, 0.3));

    /** Something done now and then while it waits: there, there again {@code beats} times, and back. */
    record Fidget(FightPose to, double seconds, double beats) {}

    static final List<Fidget> FIDGETS = List.of(
            new Fidget(p(PAW, 1, HEAD, 0.12), 1.6, 0), // scrapes the ground
            new Fidget(p(HEAD, -0.38, LEAN, 0.06, JAW, 0.35), 1.1, 0), // throws its head up
            new Fidget(p(YAW, 0.65, HEAD, -0.05), 1.8, 0), // looks along the line
            new Fidget(p(ROLL, 0.4, YAW, 0.15), 1.3, 2), // shakes its head
            new Fidget(p(FLARE, 0.9, LEAN, 0.05), 1.2, 1), // shows off
            new Fidget(p(JAW, 0.45, HEAD, 0.05), 0.9, 2), // snaps at the air
            new Fidget(p(TWIST, 0.1, ROLL, 0.12, SINK, 0.04), 1.8, 1), // shifts its weight
            new Fidget(p(CURL, 0.9, TAIL, 0.2), 1.4, 1), // lashes its tail
            new Fidget(p(SINK, 0.14, HEAD, 0.05), 1.0, 2), // bounces on its legs
            new Fidget(p(REACH, 0.14, HEAD, 0.12, NECK, 0.4), 0.9, 0), // makes as if to go
            new Fidget(p(WORK, 0.6, FLARE, 0.4), 1.2, 2)); // works its weapon

    /** Hit: on top of whatever it does. */
    static final List<FightPose> HITS = List.of(p(REACH, -0.18, LEAN, 0.12, HEAD, -0.3), p(SINK, 0.2, HEAD, 0.35, LEAN, -0.06), p(TWIST, 0.12, YAW, 0.6, ROLL, 0.3, REACH, -0.08),
            p(SPIN, 24, YAW, -0.5, SINK, 0.08), p(HEAD, -0.5, ROLL, 0.4, JAW, 0.4), p(ROLL, -0.5, TWIST, -0.1, SINK, 0.12, TAIL, 0.4), p(REACH, -0.24, SINK, 0.1, HEAD, 0.2, TAIL, 0.3));

    /** A cheer goes from one pose to the other and back, so many times a second. */
    record Cheer(FightPose down, FightPose up, double pace) {}

    static final List<Cheer> CHEERS = List.of(
            new Cheer(p(SINK, 0.12, HEAD, 0.1), p(LEAN, 0.36, HEAD, -0.5, JAW, 0.8, FLARE, 1), 0.7), // rears and roars
            new Cheer(p(LEAN, -0.14, SINK, 0.08, HEAD, 0.5, PAW, 1), p(LEAN, -0.04, HEAD, -0.3, PAW, 1, FLARE, 0.8), 1.2), // stamps
            new Cheer(p(TWIST, -0.16, YAW, -0.65, ROLL, -0.45, CURL, -1.2, TAIL, -0.2), p(TWIST, 0.16, YAW, 0.65, ROLL, 0.45, CURL, 1.2, TAIL, -0.2, JAW, 0.4), 0.8), // sways
            new Cheer(p(LEAN, -0.24, SINK, 0.2, HEAD, 0.6, TAIL, 0.4), p(LEAN, -0.06, HEAD, -0.65, JAW, 0.9, TAIL, -0.2), 0.5), // bows and bellows
            new Cheer(p(SPIN, 30, SINK, 0.08, WORK, -0.7, FLARE, -0.6), p(SPIN, 40, YAW, -0.5, HEAD, -0.2, WORK, 0.8, FLARE, 1.2), 1.5), // shows its weapon off, side-on
            new Cheer(p(SINK, 0.16, SPIN, -34, YAW, 0.4), p(HOP, 0.2, SPIN, 34, YAW, -0.4, HEAD, -0.2, JAW, 0.5, TAIL, 0.3), 0.9), // hops from side to side
            new Cheer(p(LEAN, 0.12, SINK, 0.1, HEAD, -0.2), p(LEAN, -0.34, HEAD, 0.3, TAIL, 0.5, CURL, 0.5), 1.0), // bucks
            new Cheer(p(SPIN, -70, SINK, 0.1, YAW, 0.7, HEAD, -0.2, JAW, 0.5), p(SPIN, 70, SINK, 0.02, YAW, -0.7, HEAD, -0.3, JAW, 0.7, FLARE, 1), 0.4)); // turns to all the others

    /** Falling, by way of one pose to another where it lies. */
    record Fall(FightPose by, FightPose to) {}

    static final List<Fall> FALLS = List.of(
            new Fall(p(TWIST, 0.1, HEAD, -0.3, ROLL, 0.4, KEEL, 14), p(SINK, 0.3, HEAD, 0.2, KEEL, 84)), // onto its side
            new Fall(p(LEAN, -0.2, SINK, 0.24, HEAD, 0.4), p(LEAN, -0.22, SINK, 0.4, REACH, 0.1, HEAD, 0.6, KEEL, 40)), // to its knees, and over
            new Fall(p(LEAN, 0.5, REACH, -0.1, HEAD, -0.6, JAW, 0.6), p(SINK, 0.3, HEAD, 0.1, KEEL, 88)), // rears up and topples
            new Fall(p(SPIN, 60, TWIST, 0.14, YAW, -0.6), p(SPIN, 110, SINK, 0.34, HEAD, 0.4, KEEL, 80)), // spun round
            new Fall(p(SINK, 0.3, REACH, -0.16, HEAD, 0.2), p(SINK, 0.4, REACH, -0.2, HEAD, 0.7, YAW, 0.5, KEEL, 24))); // sinks down where it is
}
