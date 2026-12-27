package dev.primordia.core.air;

import java.util.List;
import java.util.Random;

/**
 * A few small animals that are only there to be seen: birds crossing the sky or pecking at the ground until somebody comes near,
 * and fish under the water. They hold nothing, hurt nobody and are on one player's screen only.
 */
public final class Flock {
    public enum Kind { SKY, GROUND, FISH }

    /** One body that may scare them: where it is, how near it may come, and whether it is a hunter on the run. */
    public record Threat(double x, double y, double z, double near, boolean hunts) {}

    /** One animal. {@code flap}: how far its wings or tail are through a beat, in radians. */
    public static final class One {
        public double x, y, z, ox, oy, oz, vx, vy, vz, yaw, flap;
        /** Its place in the group, along and across the way it goes. */
        private double along, across;
        public boolean sits;
        private int hop;
    }

    /** The longest any stay, in ticks, and how long birds fly on once they were put up. */
    static final int LIFE = 1800, GONE = 260;
    /** Fish keep within this of their middle. */
    static final double SHOAL = 2.6;

    public final Kind kind;
    public final One[] all;
    private final Random random;
    private double x, y, z, yaw;
    private int age, upFor, scared;

    /** @param yaw the way they go, in radians from +z toward -x, as a body's yaw is */
    public Flock(Kind kind, long seed, int many, double x, double y, double z, double yaw) {
        this.kind = kind;
        this.x = x;
        this.y = y;
        this.z = z;
        this.yaw = yaw;
        random = new Random(seed);
        all = new One[many];
        for (int i = 0; i < many; i++) {
            One o = all[i] = new One();
            int row = (i + 1) / 2;
            o.along = kind == Kind.SKY ? -row * 1.7 + random.nextDouble() * 0.5 : random.nextGaussian() * 1.5;
            o.across = kind == Kind.SKY ? (i % 2 == 0 ? 1 : -1) * row * 1.6 : random.nextGaussian() * 1.5;
            double[] at = place(o);
            o.ox = o.x = at[0];
            o.oy = o.y = y;
            o.oz = o.z = at[1];
            o.yaw = kind == Kind.SKY ? yaw : random.nextDouble() * Math.PI * 2;
            o.flap = random.nextDouble() * 6.28;
            o.sits = kind == Kind.GROUND;
        }
    }

    private double[] place(One o) {
        double fx = -Math.sin(yaw), fz = Math.cos(yaw);
        return new double[]{x + fx * o.along - fz * o.across, z + fz * o.along + fx * o.across};
    }

    public double x() { return x; }

    public double y() { return y; }

    public double z() { return z; }

    /** Whether it is time to take them away. */
    public boolean over() { return age > LIFE || upFor > GONE; }

    /** Whether they were put up in the last tick. */
    public boolean startled() { return kind == Kind.GROUND ? upFor == 1 : scared == 60; }

    public void tick(List<Threat> threats) {
        age++;
        if (scared > 0) scared--;
        Threat by = threat(threats);
        for (One o : all) {
            o.ox = o.x;
            o.oy = o.y;
            o.oz = o.z;
        }
        switch (kind) {
            case SKY -> sky(by);
            case GROUND -> ground(by);
            case FISH -> fish(by);
        }
    }

    private Threat threat(List<Threat> threats) {
        for (Threat t : threats) {
            if (kind == Kind.SKY) {
                if (t.hunts && scared == 0 && y - t.y < 32 && Math.hypot(t.x - x, t.z - z) < 9) return t;
                continue;
            }
            for (One o : all) if (Math.hypot(t.x - o.x, t.z - o.z) < t.near && Math.abs(t.y - o.y) < 6) return t;
        }
        return null;
    }

    private void sky(Threat by) {
        yaw += 0.003 * Math.sin(age * 0.02);
        x -= Math.sin(yaw) * 0.32;
        z += Math.cos(yaw) * 0.32;
        if (by != null) {
            scared = 61;
            for (One o : all) {
                double a = random.nextDouble() * Math.PI * 2;
                o.vx += Math.cos(a) * 0.5;
                o.vz += Math.sin(a) * 0.5;
                o.vy += 0.1 + random.nextDouble() * 0.3;
            }
        }
        double pull = scared > 25 ? 0.001 : 0.012;
        for (One o : all) {
            double[] at = place(o);
            o.vx = (o.vx + (at[0] - o.x) * pull) * 0.9 + -Math.sin(yaw) * 0.032;
            o.vz = (o.vz + (at[1] - o.z) * pull) * 0.9 + Math.cos(yaw) * 0.032;
            o.vy = (o.vy + (y + Math.sin(age * 0.05 + o.along) * 0.4 - o.y) * pull) * 0.9;
            move(o, scared > 0 ? 0.9 : 0.42);
        }
    }

    private void ground(Threat by) {
        if (upFor == 0 && (by != null || age > LIFE - GONE - 1)) {
            double away = by == null ? random.nextDouble() * 6.28 : Math.atan2(z - by.z, x - by.x);
            for (One o : all) {
                double a = away + random.nextGaussian() * 0.5;
                o.sits = false;
                o.vx = Math.cos(a) * 0.25;
                o.vz = Math.sin(a) * 0.25;
                o.vy = 0.22 + random.nextDouble() * 0.12;
            }
            upFor = 1;
        } else if (upFor > 0) upFor++;
        for (One o : all) {
            if (o.sits) { // it pecks, and hops on now and then
                if (o.hop == 0 && random.nextInt(50) == 0) {
                    o.yaw += random.nextGaussian();
                    o.hop = 5;
                }
                if (o.hop > 0) {
                    o.hop--;
                    o.x -= Math.sin(o.yaw) * 0.06;
                    o.z += Math.cos(o.yaw) * 0.06;
                    o.y += o.hop > 2 ? 0.05 : o.hop > 0 ? -0.05 : 0;
                }
                continue;
            }
            double k = Math.min(1, 0.45 / Math.max(0.01, Math.hypot(o.vx, o.vz)));
            o.vx *= k < 1 ? k : 1.02;
            o.vz *= k < 1 ? k : 1.02;
            o.vy = Math.max(0.08, o.vy * 0.985);
            move(o, 0.9);
        }
    }

    private void fish(Threat by) {
        if (by != null && scared == 0) scared = 61;
        if (random.nextInt(60) == 0) yaw += random.nextGaussian();
        for (One o : all) {
            if (by != null && scared == 61) { // they dart off, and gather again
                double a = Math.atan2(o.z - by.z, o.x - by.x) + random.nextGaussian() * 0.4;
                o.vx = Math.cos(a) * 0.3;
                o.vz = Math.sin(a) * 0.3;
            }
            double far = Math.hypot(o.x - x, o.z - z), home = scared > 30 ? 0 : far > SHOAL ? 0.006 : 0;
            o.vx = o.vx * 0.94 + (x - o.x) * home - Math.sin(yaw + o.along) * 0.002;
            o.vz = o.vz * 0.94 + (z - o.z) * home + Math.cos(yaw + o.along) * 0.002;
            move(o, 0.4);
        }
    }

    private static void move(One o, double beat) {
        o.x += o.vx;
        o.y += o.vy;
        o.z += o.vz;
        if (o.vx * o.vx + o.vz * o.vz > 1e-6) {
            double want = Math.atan2(-o.vx, o.vz), turn = Math.IEEEremainder(want - o.yaw, Math.PI * 2);
            o.yaw += turn * 0.25;
        }
        o.flap += beat;
    }
}
