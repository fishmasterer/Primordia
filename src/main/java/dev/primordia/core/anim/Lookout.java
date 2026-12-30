package dev.primordia.core.anim;

import dev.primordia.core.anim.FightPose.Ch;

/**
 * Rearing up to look over the grass: a small body's own way to see far. It dips first, comes up a little too far and settles,
 * and then stands swaying with its front feet tucked in and its tail down behind as a prop. Its head stays level and turns as its owner looks. Two legs can't rear, so such a
 * body stretches up on its toes with its arms out; one without legs lifts its front off the ground as a snake does.
 * {@link BodyTalk#LOOKOUT} is the pose, and {@link #rise} how much higher the eyes are.
 */
public final class Lookout {
    private Lookout() {}

    /** How much of the way to the pose a body goes each tick: quick, so that the dip and the swing past the top show. */
    static final double QUICK = 0.55;
    /** Ticks of the dip before it comes up, and ticks it takes to come up. */
    static final double DIP = 4, UP = 8;
    /** How far the front comes up, rise over run, for a body that rears and one that lifts off its belly. */
    static final double LEAN = 1.05, BELLY_LEAN = 1.5;
    /** The eyes of a reared body are never higher than this, in blocks: a meerkat, no giraffe. */
    public static final double CEILING = 2.6;
    /** How much of the body ahead of where it turns ends up as height: for one that rears or lifts off its belly, and for one on two legs. */
    static final double GAIN = 0.7, TIPTOE = 0.3;

    /**
     * How much higher the eyes are when it is up, in blocks.
     *
     * @param scale blocks to one of the body's own units, as it is drawn
     * @param eyes  how high its eyes are as it stands, in blocks
     */
    public static double rise(dev.primordia.core.genome.Genome g, dev.primordia.core.part.PartLookup parts, double scale, double eyes) {
        var legs = GaitPlanner.extractLegs(g, parts);
        double from = legs.isEmpty() ? CreatureRig.COIL_FROM : legs.stream().mapToDouble(GaitPlanner.Leg::seg).min().orElse(0.5);
        double rise = (legs.size() == 2 ? TIPTOE : GAIN) * (1 - from) * g.spineLength() * scale;
        return Math.max(0, Math.min(rise, CEILING - eyes));
    }

    /** How far up it is so many ticks after it began: 0, a little past 1, then 1. */
    static double up(double ticks) {
        double u = (ticks - DIP * 0.6) / UP;
        return u <= 0 ? 0 : 1 - Math.exp(-4.5 * u) * Math.cos(5.5 * u);
    }

    /** The dip before it: 0, up to 1, and 0 again as it comes up. */
    static double dip(double ticks) {
        double u = ticks / DIP;
        return u <= 0 || u >= 2 ? 0 : Math.sin(Math.PI * u / 2) * Math.sin(Math.PI * u / 2);
    }

    static FightPose pose(double ticks, int legs) {
        double t = ticks / 20, up = up(ticks), dip = dip(ticks), held = Math.max(0, Math.min(1, (ticks - DIP - UP) / 10));
        // Standing there it is never still: it breathes, shifts its weight, and now and then stretches a little higher to sniff.
        double sway = Math.sin(2 * Math.PI * 0.21 * t) * held, shift = Math.sin(2 * Math.PI * 0.13 * t + 1) * held;
        double peer = Math.pow(Math.max(0, Math.sin(2 * Math.PI * 0.09 * t - 1.2)), 6) * held;
        if (legs == 2) return FightPose.of(Ch.LEAN, 0.3 * up - 0.1 * dip + 0.03 * peer, Ch.SINK, 0.4 * dip - 0.16 * up - 0.05 * peer, Ch.LEVEL, Math.min(1, up), Ch.HEAD, -0.06 * peer + 0.2 * dip,
                Ch.TWIST, 0.05 * shift, Ch.ROLL, 0.1 * sway, Ch.WIDE, 0.35 * up + 0.05 * sway, Ch.ARMS, 0.15 * up, Ch.TAIL, -0.35 * up, Ch.FLARE, 0.35 * up + 0.3 * peer);
        if (legs == 0) return FightPose.of(Ch.LEAN, BELLY_LEAN * up - 0.08 * dip + 0.04 * sway + 0.06 * peer, Ch.REACH, -0.06 * dip, Ch.LEVEL, Math.min(1, up), Ch.HEAD, 0.15 * dip - 0.06 * peer,
                Ch.TWIST, 0.12 * shift, Ch.ROLL, 0.08 * sway, Ch.CURL, 0.25 * shift, Ch.FLARE, 0.35 * up + 0.3 * peer);
        return FightPose.of(Ch.LEAN, LEAN * up - 0.1 * dip + 0.025 * sway + 0.06 * peer, Ch.FEET, Math.min(1, 1.6 * up), Ch.SINK, 0.45 * dip + 0.1 * up,
                Ch.LEVEL, Math.min(1, up), Ch.HEAD, 0.2 * dip - 0.06 * peer, Ch.TWIST, 0.05 * shift, Ch.ROLL, 0.1 * sway * (1 - peer), Ch.TAIL, -0.45 * up, Ch.CURL, 0.15 * shift,
                Ch.FLARE, 0.35 * up + 0.3 * peer, Ch.WIDE, 0.2 * up, Ch.ELBOW, 0.5 * up);
    }
}
