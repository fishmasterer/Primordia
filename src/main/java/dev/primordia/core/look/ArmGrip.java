package dev.primordia.core.look;

import dev.primordia.core.anim.Vec3;

import java.util.HashMap;
import java.util.Map;

/**
 * How a hand moves, from the clips of its own art (tools/art/redesign/fine_arms.py), so each kind closes in its own way: a pincer snaps, a
 * sickle flicks out and folds, a tentacle winds. {@code grip} runs from open (0) to shut (1), {@code strike} over one blow in its place, and
 * {@code idle} plays over it while the body stands. Art without the last two closes with the grip alone, as every arm once did. No game classes.
 */
public final class ArmGrip {
    private ArmGrip() {}

    /** What an idle hand does is let go of over this much of a blow, and comes back over as much of its end. */
    private static final double LET_GO = 0.12;

    /**
     * How the bones of a hand are turned, to add to how they were drawn.
     *
     * @param grip    0 open to 1 shut, as the arm swings
     * @param rest    what it is when there is no blow
     * @param attack  how far through a blow, 0 to 1; 0 for none
     * @param time    seconds, a different start for each hand
     * @param still   1 standing, 0 walking
     * @param full    1 with something in this hand: it does nothing of its own then
     * @param haft    1 with its fingers round a handle, which {@link Fist} closes in place of the grip
     */
    static Map<String, Vec3> pose(PartAnim anim, double grip, double rest, double attack, double time, double still, double full, double haft) {
        Map<String, Vec3> pose = new HashMap<>();
        PartAnim.Clip close = anim.clip("grip"), strike = anim.clip("strike"), idle = anim.clip("idle");
        double ends = attack <= 0 ? 1 : Math.max(0, Math.max(1 - attack / LET_GO, 1 - (1 - attack) / LET_GO)); // how near a blow is to its start or its end
        double blow = attack > 0 && strike != null ? 1 - full : 0;
        if (blow > 0) CreatureLook.add(pose, strike.sampleFraction(attack), blow * (1 - haft));
        if (close != null) CreatureLook.add(pose, close.sampleFraction(blow > 0 ? rest : grip), Math.max(1 - blow, ends) * (1 - haft));
        if (idle != null) CreatureLook.add(pose, idle.sample(time), (1 - full) * still * ends);
        return pose;
    }

    /** When a hand's idle began: no two bodies keep time, nor the two hands of one. */
    static double start(long seed, int side) { return Math.floorMod(seed, 997L) * 0.1 + side * 1.37; }
}
