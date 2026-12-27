package dev.primordia.core.diorama;

import dev.primordia.core.anim.OrientedBox;
import dev.primordia.core.anim.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** A Nest big enough to stand in: a ring of woven twigs, straw strewn inside it, and two eggs to one side. */
public final class NestBed {
    private NestBed() {}

    /** A box with the side of a block for its picture, and the colour that is tinted. */
    public record Piece(OrientedBox box, String block, int tint) {}

    private static final int[] TWIGS = {0xCC9E66, 0xA8784D, 0xEDC780, 0x8F6645};
    private static final String[] BARK = {"stripped_oak_log", "oak_log", "hay_block"};
    /** Half the width and the middle's height of each layer of an egg, from the bottom. */
    private static final double[][] EGG = {{0.11, 0.05}, {0.15, 0.14}, {0.15, 0.24}, {0.11, 0.33}, {0.06, 0.39}};

    /** How far from its middle the ring lies, for a creature {@code size} blocks across, in half blocks. */
    public static double radius(double size) { return Math.round(Math.max(2, Math.min(9, size * 0.62 + 1)) * 2) / 2.0; }

    /**
     * @param radius how far from the middle the ring lies, in blocks
     * @param back   the ground direction away from the viewer: the ring is lower on their side, and the eggs lie to the far left
     */
    public static List<Piece> of(double radius, Vec3 back, long seed) {
        double turn = Math.atan2(-back.x(), -back.z()); // from the side the viewer is on, where z points at them
        return pieces(radius, seed).stream().map(p -> new Piece(p.box.turned(turn, 0), p.block, p.tint)).toList();
    }

    private static List<Piece> pieces(double radius, long seed) {
        Random r = new Random(seed * 31 + 7);
        List<Piece> out = new ArrayList<>();
        // A bigger Nest has thicker twigs as well as more of them.
        double k = Math.sqrt(radius / 2.75);
        int round = (int) Math.round(46 * radius / 2.75 / k);
        for (int layer = 0; layer < 4; layer++) for (int i = 0; i < round; i++) {
            double a = i * Math.PI * 2 / round + layer * 0.07 + r.nextGaussian() * 0.03, at = radius + (0.10 * layer + r.nextGaussian() * 0.09) * k;
            if (layer > 1 && Math.cos(a) > 0.8) continue;
            Vec3 c = new Vec3(at * Math.sin(a), (0.07 + layer * 0.12 + r.nextDouble() * 0.05) * k, at * Math.cos(a));
            out.add(new Piece(box(c, (0.28 + r.nextDouble() * 0.22) * k, 0.055 * k, 0.055 * k, a + r.nextGaussian() * 0.16, r.nextGaussian() * 0.12), BARK[r.nextInt(3)], TWIGS[r.nextInt(4)]));
        }
        int straw = (int) Math.round(120 * radius / 2.75);
        for (int i = 0; i < straw; i++) {
            double a = r.nextDouble() * Math.PI * 2, at = radius * 0.91 * Math.pow(r.nextDouble(), 0.6);
            out.add(new Piece(box(new Vec3(at * Math.sin(a), 0.022 + r.nextDouble() * 0.02, at * Math.cos(a)), 0.12 + r.nextDouble() * 0.18, 0.012, 0.03, r.nextDouble() * Math.PI * 2, 0), "hay_block", 0xFFEDB3));
        }
        double[][] eggs = {{-0.71, -0.33, 0xF2E6C7}, {-0.59, -0.455, 0xDBCCA8}};
        for (double[] e : eggs) for (double[] l : EGG)
            out.add(new Piece(box(new Vec3(e[0] * radius, (l[1] + 0.02) * k, e[1] * radius), l[0] * k, 0.05 * k, l[0] * k, 0.5, 0), "bone_block", (int) e[2]));
        return out;
    }

    /** A box lying along x, tipped up by {@code roll} and then turned by {@code yaw} about the upright. */
    private static OrientedBox box(Vec3 c, double hx, double hy, double hz, double yaw, double roll) {
        double cy = Math.cos(yaw), sy = Math.sin(yaw), cr = Math.cos(roll), sr = Math.sin(roll);
        return new OrientedBox(c, new Vec3(cr * cy, sr, -cr * sy), new Vec3(-sr * cy, cr, sr * sy), new Vec3(sy, 0, cy), hx, hy, hz, OrientedBox.Paint.WHITE);
    }
}
