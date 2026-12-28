package dev.primordia.core.ground;

/**
 * A plant pushed over by bodies that go through it, and rising again when they have gone. It has four stems, one near each corner
 * of its block, which are pushed and spring back by themselves; what grows between them leans by its share of each. So a plant
 * parts round a body, and the side that is touched first bends first. How far a stem leans is the angle of its top, in radians:
 * it bends over from its root, which stays upright ({@link PlantBend}).
 */
public final class PlantLean {
    /**
     * What a plant is like: how far its tops bend over at most, how stiff it is and how much of its
     * swing it keeps (per tick), and how much of its own way each blade goes rather than staying joined to those beside it.
     */
    public enum Kind {
        GRASS(1.45, 0.075, 0.80, 0.7),
        FLOWER(1.2, 0.08, 0.80, 0.12),
        /** In water a plant goes slowly and hardly swings. */
        WATER(1.4, 0.045, 0.74, 0.7),
        /** Bushes and saplings: wood gives way less, and is back sooner. */
        WOOD(0.75, 0.13, 0.78, 0.2);

        public final double most, stiff, keep, apart;

        Kind(double most, double stiff, double keep, double apart) {
            this.most = most;
            this.stiff = stiff;
            this.keep = keep;
            this.apart = apart;
        }
    }

    /** How far from the middle of the block its stems stand, both ways. */
    static final double OUT = 0.36;
    /** How far to the sides of a body plants are touched. */
    public static final double TOUCH = 0.55;
    /** Blocks a tick at which a body takes plants along the way it goes rather than only out of its way. */
    private static final double PACE = 0.1;

    private static final class Stem {
        final double dx, dz, stiff;
        double x, z, vx, vz, ox, oz, wantX, wantZ;

        Stem(double dx, double dz, double stiff) {
            this.dx = dx;
            this.dz = dz;
            this.stiff = stiff;
        }
    }

    private final Kind kind;
    private final long seed;
    private final Stem[] stems = new Stem[4];
    private int idle;

    public PlantLean(Kind kind, long seed) {
        this.kind = kind;
        this.seed = seed;
        // No two stems swing in time.
        for (int i = 0; i < 4; i++) stems[i] = new Stem((i & 1) == 0 ? -OUT : OUT, i < 2 ? -OUT : OUT, kind.stiff * (1 + 0.22 * noise(seed, i)));
    }

    /**
     * A body whose middle is ({@code dx}, {@code dz}) from the plant's, which goes ({@code vx}, {@code vz}) a tick, and touches
     * plants this far from its middle.
     */
    public void push(double dx, double dz, double vx, double vz, double reach) {
        double pace = Math.hypot(vx, vz), along = pace < 1e-4 ? 0 : 1.25 * Math.min(1, pace / PACE) / pace;
        // Where it will be when the stems have given way.
        dx += vx * 2;
        dz += vz * 2;
        for (Stem s : stems) {
            double ax = s.dx - dx, az = s.dz - dz, d = Math.hypot(ax, az);
            if (d >= reach) continue;
            // Outwards, and along with a body that moves: a stem it has gone over then doesn't whip round to lie the other way.
            double out = d < 1e-6 ? 0 : Math.min(1, d / 0.15) / d, x = ax * out + vx * along, z = az * out + vz * along;
            double len = Math.hypot(x, z);
            if (len < 0.2) { // stood right upon: it stays the way it lies
                x += s.x + 0.05 * noise(seed, 8);
                z += s.z + 0.05;
                len = Math.hypot(x, z);
            }
            if (len < 1e-6) continue;
            double near = Math.min(1, (1 - d / reach) * 1.7), by = kind.most * near * near * (3 - 2 * near) / len;
            s.wantX += x * by;
            s.wantZ += z * by;
        }
    }

    /** A wind along ({@code x}, {@code z}), 0 to 1 hard. */
    public void blow(double x, double z, double hard) {
        for (Stem s : stems) {
            s.wantX += x * kind.most * 0.75 * hard;
            s.wantZ += z * kind.most * 0.75 * hard;
        }
    }

    /** One tick: goes toward where it was pushed since the last, then forgets the pushes. */
    public void step() {
        boolean moves = false;
        for (Stem s : stems) {
            s.ox = s.x;
            s.oz = s.z;
            double len = Math.hypot(s.wantX, s.wantZ);
            boolean pushed = len > 1e-3;
            if (len > kind.most) {
                s.wantX *= kind.most / len;
                s.wantZ *= kind.most / len;
            }
            // A foot pushes a stem down faster than the stem gets up again.
            double stiff = pushed ? Math.max(0.42, s.stiff * 2) : s.stiff, keep = pushed ? 0.62 : kind.keep;
            s.vx = (s.vx + (s.wantX - s.x) * stiff) * keep;
            s.vz = (s.vz + (s.wantZ - s.z) * stiff) * keep;
            s.x += s.vx;
            s.z += s.vz;
            double far = Math.hypot(s.x, s.z);
            if (far > kind.most) { // flat on the ground: it goes no further
                s.x *= kind.most / far;
                s.z *= kind.most / far;
            }
            s.wantX = s.wantZ = 0;
            moves |= pushed || Math.hypot(s.x, s.z) > 0.012 || Math.hypot(s.vx, s.vz) > 0.004;
        }
        idle = moves ? 0 : idle + 1;
    }

    /** The lean along x of what grows at ({@code x}, {@code z}) in the plant's block, 0 to 1 each. */
    public double x(double x, double z, double partial) {
        double w = share(x), h = share(z);
        return (1 - h) * ((1 - w) * at(stems[0].ox, stems[0].x, partial) + w * at(stems[1].ox, stems[1].x, partial))
                + h * ((1 - w) * at(stems[2].ox, stems[2].x, partial) + w * at(stems[3].ox, stems[3].x, partial));
    }

    public double z(double x, double z, double partial) {
        double w = share(x), h = share(z);
        return (1 - h) * ((1 - w) * at(stems[0].oz, stems[0].z, partial) + w * at(stems[1].oz, stems[1].z, partial))
                + h * ((1 - w) * at(stems[2].oz, stems[2].z, partial) + w * at(stems[3].oz, stems[3].z, partial));
    }

    /** How far it leans there, whichever way. */
    double far(double x, double z, double partial) {
        double w = share(x), h = share(z), far = 0;
        for (int i = 0; i < 4; i++) {
            Stem s = stems[i];
            double a = at(s.ox, s.x, partial), b = at(s.oz, s.z, partial);
            far += ((i & 1) == 0 ? 1 - w : w) * (i < 2 ? 1 - h : h) * Math.sqrt(a * a + b * b);
        }
        return far;
    }

    private static double share(double at) { return Math.max(0, Math.min(1, (at - 0.5 + OUT) / (2 * OUT))); }
    private static double at(double from, double to, double partial) { return from + (to - from) * partial; }

    /** How many ticks it has stood straight and still. */
    public int idle() { return idle; }

    /** Whether it stands straight, so that it can be drawn as it is. */
    public boolean straight() {
        for (Stem s : stems) if (Math.abs(s.x) + Math.abs(s.z) + Math.abs(s.ox) + Math.abs(s.oz) > 2e-3) return false;
        return true;
    }

    Kind kind() { return kind; }
    long seed() { return seed; }

    /** -1 to 1, always the same for the same two numbers. */
    static double noise(long seed, long i) {
        long h = (seed * 0x9E3779B97F4A7C15L + i) * 0xBF58476D1CE4E5B9L;
        h = (h ^ h >>> 29) * 0x94D049BB133111EBL;
        return ((h ^ h >>> 32) & 0xFFFF) / 32767.5 - 1;
    }
}
