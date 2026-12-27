package dev.primordia.core.dwell;

import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;
import dev.primordia.core.look.Img;
import dev.primordia.core.look.Skin;

import java.util.ArrayList;
import java.util.List;

/**
 * Which parts of a body give light, and how much: found from what glows on its skin, so a lure lights the ground before the
 * face and a glowing tail the ground behind. The more of a part glows, the stronger its light; a few lit dots, such as an
 * eye's, shine themselves but light nothing. {@link GlowLight} says how the light falls off. Pure.
 */
public final class GlowLamps {
    private GlowLamps() {}

    /** At most this many lights on one body. */
    public static final int MOST = 3;
    /** Less glowing skin than this, in square blocks, lights nothing: about 30 of the skin's pixels at scale 1. */
    static final double LEAST = 0.12;
    /** The strongest light but for a body whose glow keeps the Dark away ({@link GlowLight#AT_BODY}). */
    static final double STRONGEST = 10;
    /** What glows within this many blocks of each other at scale 1 is one light. */
    private static final double NEAR = 0.6;

    /** A light at a place in the body's own space, 0 to {@link GlowLight#AT_BODY} strong. */
    public record Lamp(Vec3 at, double power) {}

    /** The strength of the light of so many square blocks of glowing skin. */
    static double power(double area) { return area < LEAST ? 0 : Math.min(STRONGEST, 3 + 9 * Math.sqrt(area)); }

    /** The lights of a body, strongest first. {@code boxes} are at scale 1; {@code scale} is how big it is in the world. */
    public static List<Lamp> of(List<OrientedBox> boxes, Img glow, double scale) {
        List<double[]> found = new ArrayList<>(); // x y z area
        for (OrientedBox b : boxes) {
            double area = b.skin() == null || !b.skin().glow() ? 0 : area(b, glow);
            if (area == 0) continue;
            Vec3 p = b.center();
            double[] into = null;
            for (double[] f : found) if (p.distanceTo(new Vec3(f[0], f[1], f[2])) < NEAR) { into = f; break; }
            if (into == null) found.add(new double[]{p.x(), p.y(), p.z(), area});
            else {
                double k = area / (into[3] += area);
                into[0] += (p.x() - into[0]) * k;
                into[1] += (p.y() - into[1]) * k;
                into[2] += (p.z() - into[2]) * k;
            }
        }
        found.sort((a, b) -> Double.compare(b[3], a[3]));
        List<Lamp> out = new ArrayList<>();
        for (double[] f : found) {
            Lamp l = new Lamp(new Vec3(f[0], f[1], f[2]), power(f[3] * scale * scale));
            if (l.power == 0 || out.size() == MOST) break;
            // One that a stronger light beside it outshines adds nothing.
            if (out.stream().noneMatch(o -> GlowLight.at(o.power, o.at.distanceTo(l.at) * scale) >= l.power)) out.add(l);
        }
        return out;
    }

    /** How much of a box glows, in square blocks at scale 1: dim pixels count for less. */
    private static double area(OrientedBox b, Img glow) {
        double sum = 0;
        for (int face = 0; face < 6; face++) {
            double size = 4 * switch (face) {
                case 0, 1 -> b.hy() * b.hz();
                case 2, 3 -> b.hx() * b.hz();
                default -> b.hx() * b.hy();
            };
            Skin s = b.skin();
            int i = face * 4;
            int u0 = clamp(Math.min(s.uv()[i], s.uv()[i + 2]), glow.w()), u1 = clamp(Math.ceil(Math.max(s.uv()[i], s.uv()[i + 2])), glow.w());
            int v0 = clamp(Math.min(s.uv()[i + 1], s.uv()[i + 3]), glow.h()), v1 = clamp(Math.ceil(Math.max(s.uv()[i + 1], s.uv()[i + 3])), glow.h());
            int all = (u1 - u0) * (v1 - v0);
            if (all <= 0) continue;
            double lit = 0;
            for (int v = v0; v < v1; v++) for (int u = u0; u < u1; u++) {
                int c = glow.get(u, v), most = Math.max(c >> 16 & 255, Math.max(c >> 8 & 255, c & 255));
                if (most >= 60) lit += most / 255.0;
            }
            sum += size * lit / all;
        }
        return sum;
    }

    private static int clamp(double v, int most) { return (int) Math.max(0, Math.min(most, v)); }
}
