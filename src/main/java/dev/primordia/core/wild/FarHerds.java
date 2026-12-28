package dev.primordia.core.wild;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.SplittableRandom;

/**
 * The herds one sees far off. Wild creatures are only there near a player ({@code WildSpawner}), so the land further out would look
 * empty; these stand for who lives there. They are worked out from the world's seed, the place and the day, never kept, and are
 * figures to look at only: nobody can reach one, since they are not drawn near by, where the real ones come.
 */
public final class FarHerds {
    private FarHerds() {}

    /** One herd at most in each square this wide. */
    public static final int CELL = 96;
    /** Nearer than this none is drawn; from {@link #WHOLE} on they have their full size. Real wildlife is gone beyond the spawner's far range. */
    public static final int NEAREST = 100, WHOLE = 112;
    /** The most herds told to one player, and figures drawn. */
    public static final int MOST = 12, FIGURES = 60;
    /** The share of squares with a herd, and how long one stays, in ticks. */
    static final double CHANCE = 0.6;
    static final long STAY = 24000;
    /** A herd grazes, then goes on: how long the two take together, and the share it walks. */
    static final int ROUND = 700;
    static final double WALKS = 0.4;
    /** How far a herd's middle strays from its spot, and its members from the middle. */
    static final double STRAY = 18, WIDE = 14;
    /** No member, nor any of its body, comes further than this from its herd's spot: so far from a city or camp a herd is shown. */
    public static final int REACH = (int) (STRAY + WIDE) + 6;

    /**
     * One herd.
     *
     * @param slot which of its land's species it is, from the biggest: two in three herds are of the two biggest; {@link #SHOAL} for one in the sea
     * @param seed what its members' places are drawn from
     */
    public record Spot(int x, int z, int slot, int count, int seed) {}

    /** The slot of a shoal: it lives down in the sea far out, and only now and then a back breaks the surface or one leaps. */
    public static final int SHOAL = 16;

    /** How often a member of a shoal may come up, in ticks, the share of those times it does, and the share of these it leaps. */
    static final int BREATH = 500;
    static final double COMES_UP = 0.6, LEAPS = 0.2;
    /** How long it takes to come up and go down again, in ticks: to show its back, and to leap. */
    static final int ROLL = 110, LEAP = 45;
    /** How much of its height is out of the water when it shows its back, and how far its feet clear the water in a leap. */
    static final double BACK = 0.3, CLEARS = 0.7;

    /**
     * How high a member's feet are over the water, at its own size, or NaN while it is down out of sight, which is most of the time.
     *
     * @param tall how high its body is
     */
    public static double overWater(Spot s, int i, double time, double tall) {
        double t = time / BREATH + new SplittableRandom(s.seed * 53L + i).nextDouble() * 5;
        long round = (long) Math.floor(t);
        SplittableRandom r = new SplittableRandom(s.seed * 53L + i * 977L + round);
        if (r.nextDouble() >= COMES_UP) return Double.NaN;
        boolean leaps = r.nextDouble() < LEAPS;
        double k = (t - round) * BREATH / (leaps ? LEAP : ROLL);
        if (k >= 1) return Double.NaN;
        double down = -tall - 0.3, top = leaps ? CLEARS : -tall * (1 - BACK); // from wholly under, so that none appears or goes in plain sight
        return down + (top - down) * Math.sin(Math.PI * k);
    }

    /** Where one member is, which way it faces (degrees, as a body's yaw) and how far it is through a step, or less than 0: it stands. */
    public record Place(double x, double z, double yaw, double step) {}

    /** The herd of a square now, if it has one. */
    public static Optional<Spot> at(long world, int cx, int cz, long time) {
        SplittableRandom square = new SplittableRandom(world ^ cx * 0x9E3779B97F4A7C15L ^ cz * 0xC2B2AE3D27D4EB4FL);
        long day = Math.floorDiv(time + square.nextInt((int) STAY), STAY); // they don't all change at once
        SplittableRandom r = new SplittableRandom(square.nextLong() + day * 0x165667B19E3779F9L);
        if (r.nextDouble() >= CHANCE) return Optional.empty();
        int edge = (int) STRAY;
        return Optional.of(new Spot(cx * CELL + edge + r.nextInt(CELL - 2 * edge), cz * CELL + edge + r.nextInt(CELL - 2 * edge), Math.max(0, r.nextInt(6) - 2), 7 + r.nextInt(5), r.nextInt()));
    }

    /** The herds between two distances of a place, nearest first. */
    public static List<Spot> around(long world, double x, double z, double from, double to, long time) {
        List<Spot> out = new ArrayList<>();
        for (int cx = Math.floorDiv((int) (x - to), CELL); cx <= Math.floorDiv((int) (x + to), CELL); cx++)
            for (int cz = Math.floorDiv((int) (z - to), CELL); cz <= Math.floorDiv((int) (z + to), CELL); cz++)
                at(world, cx, cz, time).filter(s -> Math.hypot(s.x - x, s.z - z) >= from && Math.hypot(s.x - x, s.z - z) <= to).ifPresent(out::add);
        out.sort(java.util.Comparator.comparingDouble(s -> Math.hypot(s.x - x, s.z - z)));
        return out;
    }

    /** Member {@code i} of a herd at a time, in ticks. The same on every client. */
    public static Place place(Spot s, int i, double time) {
        double t = time / ROUND + (s.seed & 1023) / 1024.0;
        long round = (long) Math.floor(t);
        double[] from = stop(s, round), to = stop(s, round + 1);
        SplittableRandom r = new SplittableRandom(s.seed * 31L + i);
        // Each starts a little after the one before it.
        double way = Math.max(0, Math.min(1, ((t - round) - (1 - WALKS) + 0.1 * (r.nextDouble() - 0.5) - 0.05) / (WALKS - 0.1)));
        double a = r.nextDouble() * Math.PI * 2, d = WIDE * Math.sqrt(r.nextDouble()), dx = to[0] - from[0], dz = to[1] - from[1];
        double x = from[0] + dx * way + Math.cos(a) * d, z = from[1] + dz * way + Math.sin(a) * d;
        if (way <= 0 || way >= 1) {
            double faces = new SplittableRandom(s.seed * 31L + i * 977L + (way >= 1 ? round + 1 : round)).nextDouble() * 360;
            return new Place(x, z, faces, -1);
        }
        double gone = way * Math.hypot(dx, dz);
        return new Place(x, z, Math.toDegrees(Math.atan2(-dx, dz)), (gone / 1.6 + r.nextDouble()) % 1);
    }

    private static double[] stop(Spot s, long round) {
        SplittableRandom r = new SplittableRandom(s.seed * 0x9E3779B97F4A7C15L + round);
        double a = r.nextDouble() * Math.PI * 2, d = STRAY * Math.sqrt(r.nextDouble());
        return new double[]{s.x + Math.cos(a) * d, s.z + Math.sin(a) * d};
    }

    /** Far figures are drawn this much bigger than life, and more so the further off: at their own size they could not be told from the grass. */
    static final double BIGGER = 1.6, MORE = 1;

    /** How big a figure is drawn at a distance: it sinks out of sight before anybody comes near. */
    public static double size(double distance) {
        double k = Math.max(0, Math.min(1, (distance - NEAREST) / (WHOLE - NEAREST)));
        return (BIGGER + MORE * Math.max(0, Math.min(1, (distance - WHOLE) / 90))) * k * k * (3 - 2 * k);
    }
}
