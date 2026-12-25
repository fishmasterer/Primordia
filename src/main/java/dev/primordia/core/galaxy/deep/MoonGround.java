package dev.primordia.core.galaxy.deep;

import dev.primordia.core.galaxy.PlanetCharacter.Moon;
import dev.primordia.core.galaxy.PlanetCharacter.MoonKind;

import java.util.List;

/**
 * A moon that only hangs in a planet's sky: what its {@link MoonKind} makes of its colour. The same face is on it from
 * the planet's ground ({@code SkyPixels}) and from the Deep. Pure.
 */
public final class MoonGround implements Globe {
    private static final int PLATES = 16, VENTS = 13;
    private final MoonKind kind;
    private final int colour;
    private final long seed;
    /** Middles of a cracked moon's plates, a volcanic one's vents or a lump's pits. */
    private final double[][] marks;
    /** A lump's longest way, its middle one and its shortest. */
    private final double[][] axes;

    private MoonGround(MoonKind kind, int colour, long seed) {
        this.kind = kind;
        this.colour = colour;
        this.seed = seed;
        marks = new double[kind == MoonKind.CRACKED ? PLATES : VENTS][];
        for (int i = 0; i < marks.length; i++) marks[i] = kind == MoonKind.CRACKED ? spread(i, seed) : way(seed + 50 + i * 2L);
        double[] a = way(seed + 7), b = way(seed + 11), c = unit(cross(a, b));
        axes = new double[][]{a, cross(c, a), c};
    }

    /** A moon's surface. {@code index} is its place among its planet's moons, so that two alike are not the same. */
    public static Globe of(Moon m, int index) {
        long seed = m.seed(index);
        if (m.kind() == MoonKind.CRATERED)
            return new BallGround(new BallLook(List.of(m.colour(), Grain.scale(m.colour(), 0.82), Grain.mix(m.colour(), 0xFFFFFF, 0.2)), 0, 0, false, 0, 0, 0, true, -1), seed);
        return new MoonGround(m.kind(), m.colour(), seed);
    }

    private static double[] way(long seed) {
        double y = 2 * Grain.unit(seed) - 1, a = 2 * Math.PI * Grain.unit(seed + 7777), r = Math.sqrt(1 - y * y);
        return new double[]{Math.cos(a) * r, y, Math.sin(a) * r};
    }

    /** Plates' middles are spread evenly over the moon, then pushed a little out of line. */
    private static double[] spread(int i, long seed) {
        double y = 1 - 2 * (i + 0.5) / PLATES, a = i * 2.399963 + 2 * Math.PI * Grain.unit(seed), r = Math.sqrt(1 - y * y);
        double[] off = way(seed + 50 + i * 2L);
        return unit(new double[]{Math.cos(a) * r + 0.3 * off[0], y + 0.3 * off[1], Math.sin(a) * r + 0.3 * off[2]});
    }

    private static double[] cross(double[] a, double[] b) {
        return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    private static double[] unit(double[] v) {
        double l = Math.max(1e-6, Math.sqrt(dot(v, v)));
        return new double[]{v[0] / l, v[1] / l, v[2] / l};
    }

    private static double dot(double[] a, double[] b) { return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]; }

    private double noise(double[] n, int salt, double fine, int layers) {
        return Grain.hills(seed + salt, n[0] * fine + 40, n[1] * fine + 40, n[2] * fine + 40, layers);
    }

    @Override
    public double shape(double[] n) {
        if (kind != MoonKind.LUMPY) return 1;
        // A long potato of a rock, dented where something hit it.
        double a = dot(n, axes[0]), b = dot(n, axes[1]) / 0.74, c = dot(n, axes[2]) / 0.6;
        double r = 1 / Math.sqrt(a * a + b * b + c * c) + 0.36 * (noise(n, 3, 1.6, 3) - 0.5);
        for (int i = 0; i < 4; i++) r -= 0.3 * Math.max(0, dot(n, marks[i]) - 0.8);
        return Math.max(0.4, Math.min(1, r));
    }

    @Override
    public Spot at(double[] n) {
        double fine = Grain.value(seed + 17, n[0] * 17 + 40, n[1] * 17 + 40, n[2] * 17 + 40), tone = 0.92 + 0.16 * fine;
        return switch (kind) {
            case ICY -> {
                // Bright and smooth, scored by long blue and rusty lines.
                boolean blue = Math.abs(noise(n, 5, 1.7, 3) - 0.5) < 0.016, rust = Math.abs(noise(n, 6, 1.4, 3) - 0.47) < 0.012;
                int ice = Grain.mix(0xE4F0F8, colour, 0.14);
                if (blue || rust) yield new Spot(0, 0, Grain.scale(rust ? 0xA8765C : 0x6E9CC8, tone), false);
                yield new Spot(1, 0.12, Grain.scale(noise(n, 9, 2.4, 3) > 0.55 ? Grain.mix(ice, 0xA8CCE8, 0.6) : ice, tone), false);
            }
            case VOLCANIC -> {
                // Sulphur yellows, with black calderas that glow inside.
                for (int i = 0; i < VENTS; i++) {
                    double out = Math.acos(Math.min(1, dot(n, marks[i]))) / (0.1 + 0.14 * Grain.unit(seed + 90 + i));
                    if (out < 0.5) yield new Spot(1, 0.1, Grain.mix(0xFF7A22, 0xFFD060, fine), true);
                    if (out < 1.05) yield new Spot(3, 0.5, Grain.scale(0x3A2A24, tone), false);
                    if (out < 1.7 && fine > 0.4) yield new Spot(1, 0.25, Grain.scale(0xB84E24, tone), false);
                }
                double patch = noise(n, 9, 2.6, 4);
                yield new Spot(1, 0.2, Grain.scale(Grain.mix(patch < 0.44 ? 0xD8913C : patch < 0.56 ? 0xE6CC5E : 0xF2EAB4, colour, 0.12), tone), false);
            }
            case CRACKED -> {
                // Broken into plates that have drifted a little apart.
                double[] bent = {n[0] + 0.35 * (noise(n, 21, 3, 2) - 0.5), n[1] + 0.35 * (noise(n, 22, 3, 2) - 0.5), n[2] + 0.35 * (noise(n, 23, 3, 2) - 0.5)};
                double[] even = unit(bent);
                double first = -9, second = -9;
                int plate = 0;
                for (int i = 0; i < PLATES; i++) {
                    double d = dot(even, marks[i]);
                    if (d > first) {
                        second = first;
                        first = d;
                        plate = i;
                    } else if (d > second) second = d;
                }
                int stone = Grain.mix(0x8A8490, colour, 0.45);
                if (Math.acos(Math.max(-1, Math.min(1, second))) - Math.acos(Math.min(1, first)) < 0.085) yield new Spot(0, 0, Grain.scale(0x1E1A24, tone), false);
                yield new Spot(2 + plate % 3, 0.4 + 0.12 * (plate % 3), Grain.scale(stone, tone * (0.72 + 0.4 * Grain.unit(seed + 130 + plate))), false);
            }
            default -> {
                // Dark rubble with a few deep pits.
                double pit = 1;
                for (int i = 0; i < VENTS; i++) pit = Math.min(pit, Math.acos(Math.min(1, dot(n, marks[i]))) / (0.1 + 0.2 * Grain.unit(seed + 90 + i)));
                int rock = Grain.mix(0x7A6656, colour, 0.35);
                if (noise(n, 9, 3, 3) > 0.56) rock = Grain.scale(rock, 0.78);
                yield new Spot(pit < 0.7 ? 0 : 1, 3 * shape(n) - 2 - (pit < 0.7 ? 0.3 : 0), Grain.scale(rock, tone * (pit < 0.7 ? 0.62 : pit < 1 ? 1.14 : 1)), false);
            }
        };
    }
}
