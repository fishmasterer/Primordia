package dev.primordia.core.ground;

/**
 * A plant pushed over by bodies that walk through it, and springing back when they have gone. How far its top leans is kept in
 * blocks sideways for each block of height.
 */
public final class PlantLean {
    /** The furthest a plant leans, and how stiff and how heavily damped its spring is (per tick). */
    public static final double MOST = 1.15;
    static final double STIFF = 0.16, DAMP = 0.74;

    private double x, z, vx, vz, ox, oz, wantX, wantZ;
    private int idle;

    /** A body whose middle is ({@code dx}, {@code dz}) from the plant and which reaches this far around itself. */
    public void push(double dx, double dz, double reach) {
        double d = Math.hypot(dx, dz);
        if (d >= reach) return;
        double by = MOST * Math.min(1, 1.6 * (1 - d / reach));
        if (d < 1e-3) {
            wantZ += by;
            return;
        }
        wantX -= dx / d * by;
        wantZ -= dz / d * by;
    }

    /** A wind along ({@code x}, {@code z}), 0 to 1 hard. */
    public void blow(double x, double z, double hard) {
        wantX += x * MOST * 0.8 * hard;
        wantZ += z * MOST * 0.8 * hard;
    }

    /** One tick: goes toward where it was pushed since the last, then forgets the pushes. */
    public void step() {
        ox = x;
        oz = z;
        double len = Math.hypot(wantX, wantZ);
        boolean pushed = len > 1e-3;
        if (len > MOST) {
            wantX *= MOST / len;
            wantZ *= MOST / len;
        }
        // A foot pushes a stem down faster than the stem gets up again.
        double stiff = pushed ? STIFF * 2.2 : STIFF;
        vx = (vx + (wantX - x) * stiff) * DAMP;
        vz = (vz + (wantZ - z) * stiff) * DAMP;
        x += vx;
        z += vz;
        double far = Math.hypot(x, z);
        if (far > MOST) { // flat on the ground: it goes no further
            x *= MOST / far;
            z *= MOST / far;
        }
        wantX = wantZ = 0;
        idle = pushed || Math.hypot(x, z) > 0.012 || Math.hypot(vx, vz) > 0.004 ? 0 : idle + 1;
    }

    public double x(double partial) { return ox + (x - ox) * partial; }
    public double z(double partial) { return oz + (z - oz) * partial; }

    /** How many ticks it has stood straight and still. */
    public int idle() { return idle; }

    /** How tall it still stands, 0 to 1, for a lean this far: a stem keeps its length, so what goes sideways comes off the top. */
    public static double height(double lean) { return 1 / Math.sqrt(1 + lean * lean); }
}
