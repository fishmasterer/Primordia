package dev.primordia.core.look;

import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.FightPose;
import dev.primordia.core.anim.Vec3;

import java.util.Map;

/**
 * How the pieces of an apex's sculpture move by themselves, by the names of their bones and in degrees on top of how they were
 * drawn, as {@link TroopMotion} has it: wings spread and beat, quills and caps stand up, a split jaw opens sideways, and
 * feelers sway. {@link FightPose.Ch#FLARE} raises them and {@link FightPose.Ch#WORK} beats the wings: up at -1, down at 1.
 * {@link FightPose.Ch#OVER} brings a sting forward over the back, and
 * {@link FightPose.Ch#WORK} then stabs with it; below 0 the tail lies out flat behind.
 */
final class ApexParts {
    private ApexParts() {}

    /** How far a sting's tail leans forward at its root and opens at each joint after it, coming over the back and then stabbing: degrees. */
    private static final double STING_ROOT = -62, STING_EACH = 10, STAB_ROOT = -82, STAB_EACH = 15, STAB_ASIDE = 24, FLAT_ROOT = 24, FLAT_EACH = 27;

    /** Whether a bone is part of a shell that can be left: all that grows on it is under one of these. */
    static boolean shell(PartArt art, GeoModel.Bone b) { return art.geo().under(b, "reef_h") || art.geo().under(b, "reef_c"); }

    static void add(Map<String, Vec3> pose, PartArt art, FightPose f, CreatureRig.Motion m) {
        double flare = f.get(FightPose.Ch.FLARE), work = Math.max(-1, Math.min(1, f.get(FightPose.Ch.WORK))), t = m.timeSeconds();
        double over = f.get(FightPose.Ch.OVER);
        double flight = m.airborne() * (1 - m.swim()), beat = flight * (1 - 0.6 * m.glide()), open = Math.max(flight, Math.min(1, 1.6 * Math.abs(work)));
        double up = beat * Math.sin(CreatureRig.flapAngle(t)) - work;
        for (GeoModel.Bone b : art.geo().bones()) {
            String n = b.name();
            double side = Math.signum(b.pivot().x());
            Vec3 turn = null;
            if (n.startsWith("wing")) turn = new Vec3(0, 0.7 * open * -b.rotation().y(), side * (-26 * open + 42 * up));
            else if (n.startsWith("span")) turn = new Vec3(0, 0.7 * open * -b.rotation().y(), side * (40 * open + 14 * up));
            else if (n.startsWith("tip")) turn = new Vec3(0, 0.7 * open * -b.rotation().y(), side * (18 * open + 16 * up));
            else if (n.startsWith("quill")) turn = new Vec3(-26 * flare, 0, 0);
            else if (n.startsWith("cap")) turn = new Vec3(-10 * flare, 0, -8 * side * Math.max(0, flare));
            else if (n.startsWith("half")) turn = new Vec3(0, -26 * side * flare, 0);
            else if (n.startsWith("feeler")) turn = new Vec3(-14 * Math.max(0, -flare), 7 * Math.sin(2 * Math.PI * 0.45 * t + side - 0.8 * (n.charAt(n.length() - 1) - '0')), 0);
            else if (n.startsWith("whip_t") && over != 0) {
                int joint = n.charAt(n.length() - 1) - '0';
                double lean = over < 0 ? -over * (joint == 0 ? FLAT_ROOT : FLAT_EACH) : over * (joint == 0 ? STING_ROOT : STING_EACH);
                turn = new Vec3((joint > 5 ? 0 : lean) + Math.max(0, work) * (joint == 0 ? STAB_ROOT : joint > 5 ? 0 : STAB_EACH), joint == 0 ? STAB_ASIDE * Math.max(0, work) : 0, 0);
            }
            if (turn != null) pose.merge(n, turn, Vec3::add);
        }
    }
}
