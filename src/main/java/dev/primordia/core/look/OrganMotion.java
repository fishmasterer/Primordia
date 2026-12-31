package dev.primordia.core.look;

import dev.primordia.core.anim.Vec3;

import java.util.Map;

/**
 * How the organs that hold a power fill and let go. A bone's name says what it does (tools/art/redesign/fine_organs.py):
 *
 * <ul>
 *   <li>{@code fill0, fill1 ...}: a bag. It breathes, swells before the blow and goes slack as it lets go. A row of them fills one after another.</li>
 *   <li>{@code rise0 ...}: a ring or a pipe that stands up out of the hide as its organ fills.</li>
 *   <li>{@code lid0l, lid0r ...}: lips over something that shines, which open sideways.</li>
 *   <li>{@code spout0 ...}: lengths of a nozzle that kick back.</li>
 *   <li>{@code feel0r_0 ...}: a feeler, by its length from the root, that bends to its twin.</li>
 *   <li>{@code flap0 ...}: a flap of hide, hinged at its front, that stands open.</li>
 *   <li>{@code prong0r_0 ...}: a length of a prong that lies back along the body and closes on its twin.</li>
 *   <li>{@code row0 ...}: a row of a hide, that lifts a hair with each breath.</li>
 * </ul>
 */
public final class OrganMotion {
    private OrganMotion() {}

    /** Where in an attack's swing the organ lets go. */
    private static final double SHOT = 0.35;

    /** How full an organ is: 0 at rest, 1 about to burst, below 0 just emptied. {@code late} holds a bag back behind those before it, 0..1. */
    static double full(double windup, double attack, double late) {
        if (attack <= 0) return smooth((windup - 0.5 * late) / (1 - 0.5 * late));
        if (attack < SHOT) return Math.max(smooth(windup), smooth((attack / SHOT - 0.5 * late) / (1 - 0.5 * late)));
        double after = (attack - SHOT) / (1 - SHOT);
        return after < 0.18 ? 1 - after / 0.18 * 1.5 : -0.5 * (1 - smooth((after - 0.18) / 0.82));
    }

    private static double smooth(double v) {
        v = Math.max(0, Math.min(1, v));
        return v * v * (3 - 2 * v);
    }

    /** Whether any of the part's bones moves this way. */
    static boolean has(PartArt art) {
        return art.geo().bone("fill0").isPresent() || art.geo().bone("row0").isPresent();
    }

    /** Whether the part is an organ, which can grow anywhere on a creature ({@link OrganSeat}). */
    public static boolean organ(PartArt art) {
        return art.geo().bone("fill0").isPresent();
    }

    /** Adds the turns of the part's bones to {@code pose} and how many times their size they are, along their own axes, to {@code size}. */
    static void add(Map<String, Vec3> pose, Map<String, Vec3> size, PartArt art, double t, double windup, double attack, double rest, long seed) {
        double off = (seed & 0xFFFF) / 65536.0 * 2 * Math.PI, breath = Math.sin(2 * Math.PI * 0.28 * t + off);
        int bags = 0;
        for (GeoModel.Bone b : art.geo().bones()) if (b.name().startsWith("fill")) bags++;
        for (GeoModel.Bone b : art.geo().bones()) {
            String n = b.name();
            int i = DetailMotion.index(n);
            double side = Math.signum(b.pivot().x());
            if (n.startsWith("fill")) {
                double f = full(windup, attack, bags < 2 ? 0 : (double) i / (bags - 1));
                double shiver = f > 0.7 ? 0.02 * Math.sin(2 * Math.PI * 11 * t + i) : 0;
                double by = 1 + 0.035 * Math.sin(2 * Math.PI * 0.28 * t + off - 0.9 * i) * (1 - 0.4 * rest) + (f > 0 ? 0.3 : 0.4) * f + shiver;
                size.put(n, new Vec3(by, 1 + (by - 1) * 1.25, by));
            } else if (n.startsWith("rise")) {
                double f = full(windup, attack, 0);
                size.put(n, new Vec3(1 + 0.12 * f, Math.max(0.7, 1 + 0.05 * breath + 0.4 * f), 1 + 0.12 * f));
            } else if (n.startsWith("lid")) {
                pose.merge(n, new Vec3(0, 0, -side * (3 + 3 * breath + 46 * Math.max(0, full(windup, attack, 0)))), Vec3::add);
            } else if (n.startsWith("flap")) {
                pose.merge(n, new Vec3(-(3 + 3 * Math.sin(2 * Math.PI * 0.28 * t + off - 0.7 * i) + 32 * Math.max(0, full(windup, attack, 0.2 * i))), 0, 0), Vec3::add);
            } else if (n.startsWith("prong")) {
                int joint = n.charAt(n.length() - 1) - '0';
                double f = full(windup, attack, 0);
                pose.merge(n, new Vec3(-7 * f + Math.sin(2 * Math.PI * 0.4 * t + off - 0.8 * joint), -side * (2 * breath + 7 * f), 0), Vec3::add);
            } else if (n.startsWith("spout")) {
                double f = full(windup, attack, 0);
                pose.merge(n, new Vec3((i == 0 ? 10 : 6) * f + 1.5 * breath, 0, 0), Vec3::add);
            } else if (n.startsWith("feel")) {
                int joint = n.charAt(n.length() - 1) - '0';
                double f = full(windup, attack, 0);
                pose.merge(n, new Vec3(2 * Math.sin(2 * Math.PI * 0.4 * t + off - 0.8 * joint), 0, side * (2.5 * breath + 15 * f)), Vec3::add);
            } else if (n.startsWith("row") && b.name().length() == 4) {
                double up = Math.sin(2 * Math.PI * 0.28 * t + off - 0.5 * i) * (1 - 0.3 * rest);
                size.put(n, new Vec3(1 + 0.012 * up, 1 + 0.03 * up, 1));
            }
        }
    }
}
