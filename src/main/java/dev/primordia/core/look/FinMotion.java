package dev.primordia.core.look;

import dev.primordia.core.anim.Vec3;

import java.util.List;
import java.util.Map;

/**
 * What a fin does of its own accord, on top of the sway or the rowing that {@link LocomotionLook} gives the whole of it. The art says what
 * moves by the names of its bones (tools/art/redesign/fine_fins.py):
 *
 * <ul>
 *   <li>fin_r0, fin_r1 ...: the rays of a fan, front to back. Standing in a row along the back they are a sail: a ripple runs down it, and it lies
 *       half down until its owner moves. Sharing one root they are a hand of cards that opens on the push and closes on the way back.</li>
 *   <li>fin_1, fin_2 ...: a paddle's lengths from the root out, each bending a beat after the one before it.</li>
 *   <li>fin_up_1 ... and fin_low_1 ...: the two lobes of a tail, whose ends trail behind its sweep.</li>
 * </ul>
 */
final class FinMotion {
    private FinMotion() {}

    /** How far a sail lies back while its owner stands about, degrees. */
    private static final double LAID = 24;

    /** Whether the fin's rays stand in a row, each on a root of its own. */
    static boolean sail(PartArt art) {
        GeoModel.Bone a = art.geo().bone("fin_r0").orElse(null), b = art.geo().bone("fin_r1").orElse(null);
        return a != null && b != null && a.pivot().sub(b.pivot()).length() > 0.5;
    }

    /**
     * Adds the turns of the fin's own bones to {@code pose}.
     *
     * @param wave  the angle of the stroke or sway that moves the whole fin, radians
     * @param power how hard it swims, 0..1
     * @param calm  1 while it stands about, 0 when it sits or lies: then its fins keep still
     */
    static void add(Map<String, Vec3> pose, PartArt art, double t, double wave, double moving, double power, double calm) {
        List<GeoModel.Bone> bones = art.geo().bones();
        boolean sail = sail(art), tail = art.geo().bone("tail_end").isPresent();
        int rays = 0;
        for (GeoModel.Bone b : bones) if (b.name().startsWith("fin_r")) rays++;
        double slow = Math.sin(2 * Math.PI * 0.11 * t);
        for (GeoModel.Bone b : bones) {
            String n = b.name();
            if (!n.startsWith("fin_")) continue;
            char last = n.charAt(n.length() - 1);
            if (last < '0' || last > '9') continue;
            int i = last - '0';
            if (n.startsWith("fin_r")) {
                double off = i - (rays - 1) / 2.0;
                if (sail) {
                    double up = Math.min(1, 0.45 + 0.25 * calm * slow + 0.5 * moving + 0.8 * power);
                    double amp = 2.5 * calm + 2 * moving + 8 * power;
                    pose.put(n, new Vec3(LAID * (1 - up) * (0.6 + 0.1 * i), 0, amp * Math.sin(wave - 0.8 * i)));
                } else if (tail) {
                    pose.put(n, new Vec3((1 + 3 * power) * calm * Math.sin(wave - 0.5 * i), off * (2.5 * slow * calm - 2 * moving - 3 * power * Math.sin(wave)), 0));
                } else {
                    double shut = 0.5 - 0.5 * Math.sin(wave + 0.9);
                    double closes = (3 * calm + 3 * moving + 8 * power) * shut;
                    pose.put(n, new Vec3(-off * closes, 0, (2 * calm + 2 * moving + 7 * power) * Math.sin(wave - 1.2 - 0.35 * i)));
                }
            } else {
                double bend = (tail ? 2 * calm + 3 * moving + 7 * power : 2 * calm + 3 * moving + 11 * power) * Math.sin(wave - 0.7 * i);
                pose.put(n, n.startsWith("fin_low_") ? new Vec3(0, 0, -bend) : tail ? new Vec3(0, 0, bend) : new Vec3(0.4 * bend, 0, bend));
            }
        }
    }
}
