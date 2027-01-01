package dev.primordia.core.look;

import dev.primordia.core.anim.BodyMesher;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.FightPose;
import dev.primordia.core.anim.Vec3;

import java.util.Map;

/**
 * How each kind of arm is carried while its hands are free, on top of the swing every arm shares ({@link BodyMesher#armJoints}): a crab's claw
 * low at its side, a sickle folded. Each has a pose for every day and one for when the creature is roused, and it goes from one to the other.
 * An arm unfolds out of its stance into a blow, and one with something in its hand has none, so whatever is held stays where {@link BodyMesher#holdPoint} puts it. Angles are in degrees. No game classes.
 *
 * @param shoulder how much further forward the upper arm is
 * @param elbow    how much further the forearm is folded up
 * @param wide     how far the elbow is out to the side
 * @param in       how far the forearm turns in across the chest
 * @param roll     how far the hand rolls about the forearm, thumb over
 * @param wrist    how far the hand bends toward its palm; below zero, back
 */
public record ArmStance(double shoulder, double elbow, double wide, double in, double roll, double wrist) {
    static final ArmStance NONE = new ArmStance(0, 0, 0, 0, 0, 0);

    /** How it is carried at peace, and with a foe about. */
    private record Pair(ArmStance calm, ArmStance ready) {}

    private static final Map<String, Pair> OF = Map.ofEntries(
            Map.entry("claw", new Pair(new ArmStance(-36, 50, 8, 4, 0, -14), new ArmStance(36, 44, 14, 16, 0, -4))),
            Map.entry("claw_low", new Pair(new ArmStance(-44, 46, 8, 0, 0, -16), new ArmStance(36, 44, 14, 16, 0, -4))),
            Map.entry("pincer", new Pair(new ArmStance(-22, 40, 14, 12, 40, 0), new ArmStance(4, 60, 20, 42, 76, 0))),
            Map.entry("scythe", new Pair(new ArmStance(24, 56, 10, -8, 0, 0), new ArmStance(42, 58, 18, -16, 0, 0))),
            Map.entry("ape", new Pair(new ArmStance(-4, 20, 6, 6, 0, 0), new ArmStance(40, 56, 24, 10, 0, 0))),
            Map.entry("monkey", new Pair(new ArmStance(-10, 62, 4, 18, 0, 2), new ArmStance(46, 34, 26, 0, 0, -10))),
            Map.entry("raptor", new Pair(new ArmStance(-16, 58, 6, 8, 0, 0), new ArmStance(14, 50, 26, 0, 20, 0))),
            Map.entry("walker", new Pair(new ArmStance(-10, 54, 4, 24, 20, 0), new ArmStance(8, 68, 14, 18, 0, 0))),
            Map.entry("tentacle", new Pair(new ArmStance(0, 14, 8, 0, 0, 0), new ArmStance(20, 60, 16, 0, 0, 0))),
            Map.entry("edge", new Pair(new ArmStance(-6, 10, 6, 0, 0, 0), new ArmStance(20, 56, 14, 8, 20, 0))),
            Map.entry("breaker", new Pair(new ArmStance(-6, 16, 6, 8, 0, 0), new ArmStance(-16, 90, 18, 10, 0, 0))),
            Map.entry("ender_arms", new Pair(new ArmStance(0, 70, 12, 6, 0, -14), new ArmStance(40, 62, 24, 4, 0, -40))),
            Map.entry("golem_fists", new Pair(new ArmStance(-4, 12, 8, 4, 0, 0), new ArmStance(30, 62, 24, 12, 0, 0))),
            Map.entry("shock", new Pair(new ArmStance(-10, 26, 8, 12, 60, 0), new ArmStance(8, 60, 18, 20, 70, 0))));

    /**
     * The stance of an arm part, the same at every tier.
     *
     * @param ready 0 at peace to 1 roused
     */
    static ArmStance of(String partId, double ready) {
        Pair p = OF.get(partId.substring(partId.indexOf(':') + 1).replaceFirst("^arm_", "").replaceFirst("_\\d+$", ""));
        if (p == null) return NONE;
        double r = Math.max(0, Math.min(1, ready)), k = r * r * (3 - 2 * r);
        ArmStance a = p.calm(), b = p.ready();
        return new ArmStance(mix(a.shoulder, b.shoulder, k), mix(a.elbow, b.elbow, k), mix(a.wide, b.wide, k), mix(a.in, b.in, k), mix(a.roll, b.roll, k), mix(a.wrist, b.wrist, k));
    }

    private static double mix(double a, double b, double k) { return a + (b - a) * k; }

    /**
     * The joints of an arm as it is carried in this motion, from how it hangs. {@link Grasp} finds what is in the hand by the same.
     *
     * @param floats what it holds hangs in the air before its palm ({@link Grasp#floats}), so it keeps its stance with something there
     */
    static Held carried(String partId, BodyMesher.ArmJoints j, Vec3 radial, double bend, CreatureRig.Motion motion, double attack, int side, boolean floats) {
        FightPose f = motion == null ? FightPose.NONE : motion.life().fight();
        double full = floats ? Math.max(0, Math.min(1, f.get(FightPose.Ch.OWN))) : busy(motion, side);
        return of(partId, Math.max(f.get(FightPose.Ch.ROUSED), f.get(FightPose.Ch.ON))).at(j, radial, bend, shown(attack, f, full));
    }

    /** How far an arm has something to do: what it holds, or a job that says where it goes. 0 to 1. */
    static double busy(CreatureRig.Motion motion, int side) {
        if (motion == null) return 0;
        FightPose f = motion.life().fight();
        return Math.max(0, Math.min(1, Math.max(f.get(FightPose.Ch.OWN), f.get(side == 0 ? FightPose.Ch.GRIP : FightPose.Ch.GRIP_LEFT))));
    }

    /** How much of the stance shows: none for an arm with something to do ({@code full} 1), and none at the full reach of a blow. */
    static double shown(double attack, FightPose fight, double full) {
        double busy = Math.abs(fight.get(FightPose.Ch.ARMS)) + Math.abs(fight.get(FightPose.Ch.ELBOW));
        return (attack > 0 ? 1 - Math.sin(Math.min(1, attack) * Math.PI) : 1) / (1 + busy) * (1 - full);
    }

    /** An arm's joints in this stance, and the axes of its hand. */
    record Held(BodyMesher.ArmJoints joints, Vec3 handDir, Vec3 handLateral) {}

    /**
     * @param radial out from the body at the shoulder
     * @param bend   the arm's Bend slider: a stance keeps a third of what it does
     * @param k      how much of the stance to show, 0 to 1
     */
    Held at(BodyMesher.ArmJoints j, Vec3 radial, double bend, double k) {
        Vec3 lat = j.lateral();
        if (this == NONE || k <= 0) return new Held(j, j.foreDir(), lat);
        Vec3 upper = j.elbow().sub(j.shoulder());
        double long1 = upper.length(), long2 = j.wrist().sub(j.elbow()).length();
        Vec3 out = new Vec3(radial.x(), 0, radial.z()), u0 = upper.scale(1 / long1);
        double swing = -0.5 * j.angles().shoulder(); // a carried arm swings half as far
        Vec3 u = toward(BodyMesher.rotate(u0, lat, k * (Math.toRadians(shoulder) + swing)), out, k * Math.toRadians(wide));
        // The forearm folds from where it was against the upper arm.
        double fold = Math.acos(Math.max(-1, Math.min(1, u0.dot(j.foreDir())))) + k * (Math.toRadians(elbow) - 0.55 * bend);
        Vec3 f = toward(BodyMesher.rotate(u, lat, fold), out.scale(-1), k * Math.toRadians(in));
        Vec3 l = lat.sub(f.scale(lat.dot(f))).normalize();
        Vec3 elbowAt = j.shoulder().add(u.scale(long1)), wristAt = elbowAt.add(f.scale(long2));
        Vec3 hand = BodyMesher.rotate(f, l, -k * Math.toRadians(wrist)).normalize();
        double right = radial.dot(lat) >= 0 ? 1 : -1;
        return new Held(new BodyMesher.ArmJoints(j.shoulder(), elbowAt, wristAt, f, l, j.angles()), hand, BodyMesher.rotate(l, hand, k * right * Math.toRadians(roll)));
    }

    /** A direction turned by an angle toward another, the short way round. */
    private static Vec3 toward(Vec3 v, Vec3 to, double angle) {
        Vec3 axis = v.cross(to);
        return axis.length() < 1e-6 ? v : BodyMesher.rotate(v, axis.normalize(), angle).normalize();
    }
}
