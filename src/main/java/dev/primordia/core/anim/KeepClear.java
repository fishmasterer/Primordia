package dev.primordia.core.anim;

import dev.primordia.core.look.CreatureLook;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Keeps a drawn body out of the walls and ledges beside it. The game's hitboxes are square and slim, so that creatures fit through gaps and
 * find their way, but a body is long, and its head, tail and legs reach out of the box. This finds how far to draw the body from its place
 * so that as little of it as can be is inside blocks. Only the picture moves: never the hitbox, and so never where it can walk.
 */
public final class KeepClear {
    /** The furthest from its place a body is drawn, in blocks, for each block of its scale; and the least any body may be. */
    static final double MOST = 1.0, LEAST = 0.35;
    /** How much of the way it goes in a tick, and the most it goes, in blocks. */
    private static final double EASE = 0.3, FASTEST = 0.12;
    /** The columns of an outline are this wide, in rig units. */
    private static final double COLUMN = 0.2;
    /** What a body all inside blocks costs, against a block of the way from its place, from where it is drawn now, and down. */
    private static final double CLIPS = 8, FAR = 0.35, CHANGE = 0.08, DOWN = 0.15;
    /** It is never drawn standing over a drop deeper than this, in blocks. */
    private static final double DEEPEST = 1.1;
    /** What a foot steps up on, for each block the body stands high, and the least: anything higher is a wall to it. */
    private static final double STEP = 0.7, LEAST_STEP = 0.3;
    private static final int WAYS = 16, STEPS = 8;

    private double x, z, px, pz;

    /** One tick nearer to {@code to}, a way in blocks (east, south). */
    public void tick(double[] to) {
        px = x;
        pz = z;
        double dx = to[0] - x, dz = to[1] - z, far = Math.hypot(dx, dz);
        if (far < 0.004) {
            x = to[0];
            z = to[1];
            return;
        }
        double go = Math.min(FASTEST, far * EASE) / far;
        x += dx * go;
        z += dz * go;
    }

    /** Right there: nobody saw it before. */
    public void put(double[] to) {
        x = px = to[0];
        z = pz = to[1];
    }

    public double x(double pt) { return px + (x - px) * pt; }

    public double z(double pt) { return pz + (z - pz) * pt; }

    /** A column of a body at rest, in rig units. */
    record Column(double x, double z, double low, double high) {}

    /** Where a body is, as it stands at rest: its columns, its feet, how high it stands, and how far any of it reaches from its middle. */
    public record Outline(List<Column> columns, Vec3[] feet, double bodyHeight, double reach) {
        /** @param parts for which parts are legs: those bend, so only their upper half counts, out where the foot stands */
        public static Outline of(dev.primordia.core.genome.Genome genome, dev.primordia.core.part.PartLookup parts, CreatureRig rig, CreatureLook look) {
            CreatureRig.Motion rest = new CreatureRig.Motion(0, 0, 0, 0);
            CreatureRig.Pose pose = rig.pose(rest, CreatureRig.FLAT, look == null ? 0 : look.lift());
            BodyMesher.Built all = BodyMesher.built(genome, parts, rig, pose, rest, 0, look, dev.primordia.core.look.FaceInput.NONE);
            Map<Long, double[]> cells = new HashMap<>();
            for (int i = 0; i < all.boxes().size(); i++) {
                int of = i < all.owners().size() ? all.owners().get(i) : -1;
                if (of >= 0 && of < genome.parts().size() && parts.get(genome.parts().get(of).partId())
                        .filter(d -> d.slot().is(dev.primordia.core.part.PartSlot.LEG)).isPresent()) continue;
                OrientedBox b = all.boxes().get(i);
                for (int c = 0; c < 9; c++) {
                    Vec3 p = c == 8 ? b.center() : b.corner(c);
                    long key = (long) Math.floor(p.x() / COLUMN) << 32 ^ (long) Math.floor(p.z() / COLUMN) & 0xFFFFFFFFL;
                    double[] at = cells.computeIfAbsent(key, k -> new double[]{0, 0, 0, Double.MAX_VALUE, -Double.MAX_VALUE});
                    at[0] += p.x();
                    at[1] += p.z();
                    at[2]++;
                    at[3] = Math.min(at[3], p.y());
                    at[4] = Math.max(at[4], p.y());
                }
            }
            List<Column> out = new ArrayList<>();
            for (double[] at : cells.values()) out.add(new Column(at[0] / at[2], at[1] / at[2], at[3], at[4]));
            for (CreatureRig.LegPose leg : pose.legs()) { // one more on the outer side of a foot set out to keep clear of the others: a leg has a width
                out.add(new Column(leg.foot().x(), leg.foot().z(), leg.hip().y() * 0.5, leg.hip().y()));
                if (Math.abs(leg.foot().x()) > Math.abs(leg.hip().x()) + 0.2 * leg.leg().reach()) out.add(new Column(leg.foot().x() + leg.leg().side() * COLUMN / 2, leg.foot().z(), leg.hip().y() * 0.3, leg.hip().y() * 0.6));
            }
            double reach = 0;
            for (Column c : out) reach = Math.max(reach, Math.hypot(c.x(), c.z()));
            return new Outline(List.copyOf(out), rig.restFeet(), rig.bodyHeight(), reach);
        }
    }

    /** The blocks round a body, in small cells about its feet. Columns of 64 cells, one bit each. */
    public static final class Blocks {
        private static final double CELL = 0.125;
        private static final int BELOW = 24;
        private final double cell, half;
        private final int n;
        private final long[] columns;
        private boolean any;

        /** @param half how far out it goes on each side, in blocks; the cells are bigger for a big body */
        public Blocks(double half) {
            this.half = half;
            cell = CELL * Math.max(1, Math.ceil(half / 4));
            n = (int) Math.ceil(2 * half / cell);
            columns = new long[n * n];
        }

        /** How far below and above the feet it goes, in blocks. */
        public double below() { return BELOW * cell; }

        public double above() { return (64 - BELOW) * cell; }

        /** One solid box, from the body's feet. */
        public void add(double x0, double y0, double z0, double x1, double y1, double z1) {
            int ax = from(x0 + half), bx = to(x1 + half), az = from(z0 + half), bz = to(z1 + half);
            int ay = Math.max(0, (int) Math.round(y0 / cell) + BELOW), by = Math.min(64, (int) Math.round(y1 / cell) + BELOW);
            if (by <= ay) return;
            long bits = bits(ay, by);
            if (by > BELOW + 1) any = true;
            for (int i = ax; i < bx; i++) for (int k = az; k < bz; k++) columns[i * n + k] |= bits;
        }

        private int from(double at) { return Math.max(0, (int) Math.round(at / cell)); }

        private int to(double at) { return Math.min(n, (int) Math.round(at / cell)); }

        private static long bits(int from, int to) { return (to >= 64 ? -1L : (1L << to) - 1) & -1L << from; }

        /** Whether anything stands higher than the feet at all: if not, nothing can be in the way. */
        public boolean any() { return any; }

        private long column(double x, double z) {
            int i = (int) Math.floor((x + half) / cell), k = (int) Math.floor((z + half) / cell);
            return i < 0 || k < 0 || i >= n || k >= n ? 0 : columns[i * n + k];
        }

        private boolean solid(double x, double z, double low, double high) {
            int a = Math.max(0, Math.min(63, (int) Math.floor(low / cell) + BELOW)), b = Math.max(a + 1, Math.min(64, (int) Math.ceil(high / cell) + BELOW));
            return (column(x, z) & bits(a, b)) != 0;
        }

        /** The ground a foot finds that can step up {@code step}: its own level before anything higher, and {@code down} below it over a drop. */
        private double ground(double x, double z, double step, double down) {
            long c = column(x, z);
            int top = Math.max(1, Math.min(63, (int) Math.round(step / cell) + BELOW));
            if ((c >> top & 1) != 0) return 0;
            c &= bits(0, top);
            return c == 0 ? -down : Math.max(-down, (64 - Long.numberOfLeadingZeros(c) - BELOW) * cell);
        }
    }

    /** One body as it stands before one look: its columns and feet, turned the way it faces, in blocks. */
    private static final class Facing {
        private final Blocks blocks;
        private final Vec3[] feet;
        private final double[] x, z, along, low, high, footX, footZ;
        private final double scale, step;

        Facing(Outline body, Blocks blocks, double yawDeg, double scale) {
            this.blocks = blocks;
            this.scale = scale;
            feet = body.feet();
            step = Math.max(LEAST_STEP, STEP * body.bodyHeight() * scale);
            double yaw = Math.toRadians(yawDeg), cos = Math.cos(yaw), sin = Math.sin(yaw);
            int n = body.columns().size();
            x = new double[n];
            z = new double[n];
            along = new double[n];
            low = new double[n];
            high = new double[n];
            for (int i = 0; i < n; i++) {
                Column c = body.columns().get(i);
                x[i] = -(c.x() * cos + c.z() * sin) * scale;
                z[i] = (c.z() * cos - c.x() * sin) * scale;
                along[i] = c.z() * scale;
                // What only brushes the ground is the pose's to settle: the lowest of each column is left out.
                low[i] = (c.low() + Math.max(0.2, 0.35 * (c.high() - c.low()))) * scale;
                high[i] = Math.max(low[i], c.high() * scale);
            }
            footX = new double[feet.length];
            footZ = new double[feet.length];
            for (int i = 0; i < feet.length; i++) {
                footX[i] = -(feet[i].x() * cos + feet[i].z() * sin) * scale;
                footZ[i] = (feet[i].z() * cos - feet[i].x() * sin) * scale;
            }
        }

        /** How much of it is inside blocks that far from its place, 0 to 1; it stops counting past {@code enough}. */
        double clipped(double dx, double dz, double enough) {
            int[] foot = {0};
            CreatureRig.Terrain t = CreatureRig.fitTerrain(feet, (rx, rz) -> {
                int i = foot[0]++;
                return blocks.ground(dx + footX[i], dz + footZ[i], step, CreatureRig.LOOK_DOWN * scale) / scale;
            });
            int in = 0, n = x.length;
            for (int i = 0; i < n; i++) {
                double up = t.lift() * scale + t.slope() * along[i];
                if (blocks.solid(dx + x[i], dz + z[i], low[i] + up, high[i] + up) && ++in > enough * n) break;
            }
            return in / (double) Math.max(1, n);
        }
    }

    /**
     * Where to draw it: the way from its place, in blocks (east, south), with the least of it inside blocks for the shortest way.
     *
     * @param width its hitbox's width: the body is never drawn so far off that it is outside its own box
     */
    public double[] best(Outline body, Blocks blocks, double yawDeg, double scale, double width) {
        double[] best = {0, 0};
        if (!blocks.any()) return best;
        Facing f = new Facing(body, blocks, yawDeg, scale);
        double least = f.clipped(0, 0, 1) * CLIPS + CHANGE * Math.hypot(x, z);
        if (least < 1e-9) return best;
        double most = most(body, scale, width);
        boolean[] shut = new boolean[WAYS];
        for (int s = 1; s <= STEPS; s++) for (int w = 0; w < WAYS; w++) {
            if (shut[w]) continue;
            double far = most * s / STEPS, dx = Math.cos(2 * Math.PI * w / WAYS) * far, dz = Math.sin(2 * Math.PI * w / WAYS) * far;
            double drop = Math.max(0, -blocks.ground(dx, dz, f.step, CreatureRig.LOOK_DOWN * Math.max(1, scale)));
            if (drop > DEEPEST || blocks.solid(dx, dz, f.step, f.step + 0.1)) { // over a cliff, or its middle in the wall or through it
                shut[w] = true;
                continue;
            }
            double cost = FAR * far + CHANGE * Math.hypot(dx - x, dz - z) + DOWN * drop;
            if (cost >= least) continue;
            cost += CLIPS * f.clipped(dx, dz, (least - cost) / CLIPS);
            if (cost < least) {
                least = cost;
                best = new double[]{dx, dz};
            }
        }
        return best;
    }

    /** The furthest from its place this body may be drawn. */
    public static double most(Outline body, double scale, double width) {
        return Math.max(LEAST, Math.min(MOST * Math.max(1, scale), body.reach() * scale - width / 2));
    }
}
