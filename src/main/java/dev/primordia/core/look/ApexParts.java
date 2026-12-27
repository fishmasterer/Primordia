package dev.primordia.core.look;

import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.FightPose;
import dev.primordia.core.anim.Vec3;

import java.util.Map;

/**
 * How the pieces of an apex's sculpture move by themselves, by the names of their bones and in degrees on top of how they were
 * drawn, as {@link TroopMotion} has it: wings spread and beat, quills and caps stand up, a split jaw opens sideways, and
 * feelers sway. {@link FightPose.Ch#FLARE} raises them and {@link FightPose.Ch#WORK} beats the wings: up at -1, down at 1.
 */
final class ApexParts {
    private ApexParts() {}

    static void add(Map<String, Vec3> pose, PartArt art, FightPose f, CreatureRig.Motion m) {
        double flare = f.get(FightPose.Ch.FLARE), work = Math.max(-1, Math.min(1, f.get(FightPose.Ch.WORK))), t = m.timeSeconds();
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
            if (turn != null) pose.merge(n, turn, Vec3::add);
        }
    }
}
