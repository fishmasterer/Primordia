package dev.primordia.core.anim;

import java.util.ArrayList;
import java.util.List;

/**
 * The flag of an army on the march (docs/squads.md): one troop carries it for all of them, in a leather saddle that any body can
 * wear, and the number on the cloth is how many there are. The pole stands on the body; the cloth hangs from a crossbar that
 * turns to whoever looks, so the number is read from every side.
 */
public final class ArmyFlag {
    private ArmyFlag() {}

    /** The pole above the back, and the cloth, in blocks whatever the size of the bearer. */
    public static final double POLE = 3.4, WIDE = 2.2, TALL = 1.5;
    private static final int FOLDS = 8;
    private static final Vec3 X = new Vec3(1, 0, 0), Y = new Vec3(0, 1, 0), Z = new Vec3(0, 0, 1);
    /** Each digit in rows of three, from the top left. */
    private static final int[] DIGITS = {0b111101101101111, 0b010110010010111, 0b111001111100111, 0b111001111001111, 0b101101111001001,
            0b111100111001111, 0b111100111101111, 0b111001001001001, 0b111101111101111, 0b111101111001111};

    /** Where the pole ends, in rig space, on a body drawn {@code scale} times its rig. */
    public static Vec3 top(CreatureRig rig, CreatureRig.Pose pose, double scale) {
        Vec3 mid = middle(pose);
        return new Vec3(mid.x(), mid.y() + radius(rig) + POLE / scale, mid.z());
    }

    /** The saddle and the pole, in rig space: {@code DETAIL} leather, {@code BASE} wood, {@code ACCENT} gold. */
    public static List<OrientedBox> pole(CreatureRig rig, CreatureRig.Pose pose, double scale) {
        List<OrientedBox> out = new ArrayList<>();
        Vec3 mid = middle(pose);
        double r = radius(rig), u = 1 / scale, up = mid.y() + r, x = mid.x(), z = mid.z();
        out.add(box(x, up + 0.08 * u, z, r * 0.62, 0.09 * u, 0.28 * u, OrientedBox.Paint.DETAIL));
        out.add(box(x, up + 0.2 * u, z, 0.16 * u, 0.09 * u, 0.16 * u, OrientedBox.Paint.BASE));
        for (int side = -1; side <= 1; side += 2) {
            out.add(box(x + side * (r + 0.04 * u), mid.y(), z, 0.035 * u, r + 0.08 * u, 0.09 * u, OrientedBox.Paint.DETAIL));
            out.add(box(x + side * (r + 0.05 * u), mid.y() + r * 0.35, z, 0.045 * u, 0.08 * u, 0.11 * u, OrientedBox.Paint.ACCENT));
        }
        out.add(box(x, mid.y() - r - 0.03 * u, z, r + 0.05 * u, 0.035 * u, 0.09 * u, OrientedBox.Paint.DETAIL));
        out.add(box(x, up + POLE * u / 2, z, 0.055 * u, POLE * u / 2, 0.055 * u, OrientedBox.Paint.BASE));
        out.add(box(x, up + (POLE + 0.1) * u, z, 0.1 * u, 0.1 * u, 0.1 * u, OrientedBox.Paint.ACCENT));
        return out;
    }

    /**
     * The cloth with its number, in blocks round the pole's end, its front to +z: {@code BASE} the cloth, {@code WHITE} the number,
     * {@code DETAIL} the crossbar and {@code ACCENT} the hem.
     *
     * @param time in seconds, for the wind in it
     */
    public static List<OrientedBox> cloth(int number, double time) {
        List<OrientedBox> out = new ArrayList<>();
        double front = 0.13, top = -0.12, fold = WIDE / FOLDS;
        out.add(box(0, top + 0.03, 0.06, WIDE / 2 + 0.12, 0.05, 0.05, OrientedBox.Paint.DETAIL));
        for (int i = 0; i < FOLDS; i++) {
            double x = -WIDE / 2 + (i + 0.5) * fold, z = front + 0.02 * Math.sin(i * 0.9 + time * 3), tall = TALL - (i % 2 == 0 ? 0 : 0.1);
            out.add(box(x, top - tall / 2, z, fold / 2 + 0.003, tall / 2, 0.02, OrientedBox.Paint.BASE));
            out.add(box(x, top - 0.09, z, fold / 2 + 0.004, 0.05, 0.027, OrientedBox.Paint.ACCENT));
        }
        String s = Integer.toString(Math.max(0, Math.min(999, number)));
        double u = TALL * 0.66 / 5, w = (s.length() * 4 - 1) * u;
        for (int c = 0; c < s.length(); c++)
            for (int b = 0; b < 15; b++)
                if ((DIGITS[s.charAt(c) - '0'] >> 14 - b & 1) != 0)
                    out.add(box(-w / 2 + (c * 4 + b % 3 + 0.5) * u, top - TALL * 0.16 - (b / 3 + 0.5) * u, front + 0.055, u / 2 + 0.002, u / 2 + 0.002, 0.01, OrientedBox.Paint.WHITE));
        return out;
    }

    /** The colour a box of the {@link #cloth} is drawn in, on a flag of this colour: a dark number on a light one. */
    public static int cloth(int rgb, OrientedBox.Paint paint) {
        double light = (0.3 * (rgb >> 16 & 255) + 0.59 * (rgb >> 8 & 255) + 0.11 * (rgb & 255)) / 255;
        return 0xFF000000 | switch (paint) {
            case BASE -> rgb;
            case WHITE -> light > 0.55 ? 0x2A2320 : 0xF4EDDC;
            default -> pole(paint);
        };
    }

    /** The colour a box of the {@link #pole} is drawn in. */
    public static int pole(OrientedBox.Paint paint) {
        return 0xFF000000 | switch (paint) {
            case BASE -> 0x7A5733;
            case ACCENT -> 0xE2B33C;
            default -> 0x5A3A24;
        };
    }

    private static Vec3 middle(CreatureRig.Pose pose) {
        List<Vec3> spine = pose.spine();
        int n = spine.size() - 1;
        return n < 1 ? spine.get(0) : spine.get(n / 2).add(spine.get(n / 2 + 1)).scale(0.5);
    }

    private static double radius(CreatureRig rig) {
        return rig.radiusAt(0.5);
    }

    private static OrientedBox box(double x, double y, double z, double hx, double hy, double hz, OrientedBox.Paint paint) {
        return new OrientedBox(new Vec3(x, y, z), X, Y, Z, hx, hy, hz, paint);
    }
}
