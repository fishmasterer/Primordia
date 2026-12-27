package dev.primordia.core.anim;

/** A body thrown back from its place by a blow, and walking back into it: how far off it is drawn, in blocks. Ticked, and read between ticks. */
public final class Shove {
    /** The furthest from its place anyone is drawn, however many strike it. */
    static final double MOST = 0.6;
    private static final double SLOWS = 0.5, BACK = 0.84;

    private double x, z, px, pz, vx, vz, nextX, nextZ;
    private int in;

    /** Thrown so many blocks along a way of length 1, once both have held still for {@code hold} ticks. */
    public void kick(double wayX, double wayZ, double blocks, int hold) {
        double v = blocks * (1 - SLOWS);
        if (in > 0) { // two at once
            nextX += wayX * v;
            nextZ += wayZ * v;
        } else {
            nextX = wayX * v;
            nextZ = wayZ * v;
            in = hold + 1;
        }
    }

    /** @param lies whether it is down: it stays where it was thrown until it is up */
    public void tick(boolean lies) {
        px = x;
        pz = z;
        if (in > 0 && --in == 0) {
            vx += nextX;
            vz += nextZ;
        }
        if (vx == 0 && vz == 0 && x == 0 && z == 0) return;
        x += vx;
        z += vz;
        vx *= SLOWS;
        vz *= SLOWS;
        if (Math.hypot(vx, vz) < 0.01) {
            vx = vz = 0;
            if (!lies) {
                x *= BACK;
                z *= BACK;
            }
        }
        double off = Math.hypot(x, z);
        if (off > MOST) {
            x *= MOST / off;
            z *= MOST / off;
        } else if (off < 0.004 && vx == 0 && vz == 0) x = z = 0;
    }

    public void stop() {
        x = z = px = pz = vx = vz = 0;
        in = 0;
    }

    public double x(double pt) { return px + (x - px) * pt; }

    public double z(double pt) { return pz + (z - pz) * pt; }
}
