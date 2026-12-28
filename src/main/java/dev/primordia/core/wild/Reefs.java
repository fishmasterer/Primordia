package dev.primordia.core.wild;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

/**
 * The reefs of the home world's seas (docs/habitats.md, "Reefs"): where they stand, how their rock is shaped, and what
 * grows on it. All of it follows from the seed and the place, so each chunk can lay its own part of a reef without
 * asking its neighbours. Heights here are counted from the seabed at the middle of the reef. Pure.
 */
public final class Reefs {
    private Reefs() {}

    /** One reef at most stands in a square of this many blocks, and this share of the squares has one. */
    public static final int CELL = 80;
    public static final double SHARE = 0.75;
    /** Nothing of a reef is further than this from its middle, blocks. */
    public static final int REACH = 26;
    /** Water over the highest rock, and the least depth a reef stands in, blocks. */
    public static final int OVER = 3, LEAST = 8;

    /** The three looks, by how warm the sea is. */
    public enum Kind {
        /** Coral in every colour, sea fans, sponges and anemones. */
        WARM(List.of("andesite", "tuff", "stone"), List.of("tube_coral_block", "bubble_coral_block", "brain_coral_block", "fire_coral_block", "horn_coral_block"),
                List.of("teal_anemone", "rose_anemone", "amber_anemone", "violet_anemone"), List.of("tube", "bubble", "brain", "fire", "horn"),
                0.42, 0.10, 0.09, 0.05, 0.02, 0.10, 0.16),
        /** Mossy rock under kelp, with gold sponges. */
        MILD(List.of("andesite", "mossy_cobblestone", "tuff"), List.of("moss_block", "moss_block", "horn_coral_block", "moss_block", "brain_coral_block"),
                List.of("teal_anemone", "amber_anemone"), List.of("horn", "brain"),
                0.10, 0.09, 0.09, 0.02, 0.17, 0.24, 0.06),
        /** Dark rock with pale crusts and blue coral, where the anemones are the brightest thing there is. */
        COLD(List.of("tuff", "deepslate", "andesite"), List.of("calcite", "tube_coral_block", "calcite", "bubble_coral_block", "calcite"),
                List.of("teal_anemone", "violet_anemone"), List.of("tube", "bubble"),
                0.16, 0.20, 0.05, 0, 0.04, 0.05, 0.06);

        public final List<String> rock, crust, anemones, corals;
        final double coral, anemone, sponge, pickle, kelp, grass, fans;

        Kind(List<String> rock, List<String> crust, List<String> anemones, List<String> corals,
             double coral, double anemone, double sponge, double pickle, double kelp, double grass, double fans) {
            this.rock = rock;
            this.crust = crust;
            this.anemones = anemones;
            this.corals = corals;
            this.coral = coral;
            this.anemone = anemone;
            this.sponge = sponge;
            this.pickle = pickle;
            this.kelp = kelp;
            this.grass = grass;
            this.fans = fans;
        }
    }

    /** The reef of an ocean biome, by its path; null for any other place. */
    public static Kind of(String biome) {
        return switch (biome) {
            case "warm_ocean", "lukewarm_ocean", "deep_lukewarm_ocean" -> Kind.WARM;
            case "ocean", "deep_ocean" -> Kind.MILD;
            case "cold_ocean", "deep_cold_ocean", "frozen_ocean", "deep_frozen_ocean" -> Kind.COLD;
            default -> null;
        };
    }

    /** The middle of a reef. */
    public record Spot(int x, int z, long seed) {}

    /** The reefs with anything in the square of 16 blocks that starts at {@code x0}, {@code z0}. */
    public static List<Spot> near(long world, int x0, int z0) {
        List<Spot> out = new ArrayList<>();
        for (int cx = Math.floorDiv(x0 - REACH, CELL); cx <= Math.floorDiv(x0 + 15 + REACH, CELL); cx++)
            for (int cz = Math.floorDiv(z0 - REACH, CELL); cz <= Math.floorDiv(z0 + 15 + REACH, CELL); cz++) {
                Spot s = in(world, cx, cz);
                if (s != null && s.x + REACH >= x0 && s.x - REACH <= x0 + 15 && s.z + REACH >= z0 && s.z - REACH <= z0 + 15) out.add(s);
            }
        return out;
    }

    /** The reef of one square, or null. Reefs of two squares never touch. */
    static Spot in(long world, int cx, int cz) {
        long seed = mix(world ^ 0x5EA2EEFL, cx, 0, cz);
        var r = new SplittableRandom(seed);
        if (r.nextDouble() >= SHARE) return null;
        int room = CELL - 2 * REACH;
        return new Spot(cx * CELL + REACH + r.nextInt(room), cz * CELL + REACH + r.nextInt(room), seed);
    }

    /** One piece of rock. A pillar leans; a mound is a low pillar with a cave through it. */
    private record Pillar(double x, double z, double high, double wide, double leanX, double leanZ, int salt) {}

    /** One reef, laid out. */
    public static final class Reef {
        public final Kind kind;
        private final long seed;
        /** No rock is this high. */
        public final int top;
        private final double turnX, turnZ, span, rise, thick, caveX, caveZ, caveTurnX, caveTurnZ;
        private final boolean arch;
        private final List<Pillar> pillars = new ArrayList<>();

        /** @param room blocks of water over the seabed in the middle */
        public Reef(long seed, Kind kind, int room) {
            this.kind = kind;
            this.seed = seed;
            top = room - OVER;
            var r = new SplittableRandom(seed + 1);
            double tall = Math.clamp(room / 20.0, 0.6, 1.6);
            double a = r.nextDouble(Math.PI);
            turnX = Math.cos(a);
            turnZ = Math.sin(a);
            arch = r.nextInt(4) != 0;
            span = 6.2 + r.nextDouble(2.2);
            rise = Math.min(top - 1.5, (8 + r.nextDouble(3)) * tall);
            thick = 2.4 + r.nextDouble(1.2);
            // The mound stands to one side of the arch, with its cave across it.
            double side = r.nextBoolean() ? 1 : -1, off = 11 + r.nextDouble(2);
            double mx = -turnZ * off * side, mz = turnX * off * side;
            pillars.add(new Pillar(mx, mz, 5.5 * Math.min(tall, 1.2), 7, 0, 0, 1));
            caveX = mx;
            caveZ = mz;
            double b = a + 0.5 + r.nextDouble(1);
            caveTurnX = Math.cos(b);
            caveTurnZ = Math.sin(b);
            int more = 4 + r.nextInt(4);
            for (int i = 0; i < more; i++) {
                double way = (i + r.nextDouble(0.7)) * 2 * Math.PI / more, far = (arch ? 13 : 4) + r.nextDouble(arch ? 6 : 14);
                double high = (i % 3 == 2 ? 2 + r.nextDouble(2) : 5 + r.nextDouble(8)) * tall;
                pillars.add(new Pillar(Math.cos(way) * far, Math.sin(way) * far, high, 2.4 + r.nextDouble(1.8), r.nextDouble(-0.18, 0.18), r.nextDouble(-0.18, 0.18), i + 2));
            }
        }

        /** Whether there is rock {@code x}, {@code z} from the middle and {@code y} over the seabed there. Under the seabed it goes on as it stands. */
        public boolean rock(int x, int y, int z) {
            if (y >= top || x * x + z * z > REACH * REACH) return false;
            int up = Math.max(y, 0);
            double rough = noise(x * 0.3, up * 0.3, z * 0.3, 1);
            if (y > 0 && y < 5) {
                double along = (x - caveX) * caveTurnX + (z - caveZ) * caveTurnZ, across = (z - caveZ) * caveTurnX - (x - caveX) * caveTurnZ;
                if (Math.abs(along) < 12 && Math.hypot(across / 2.1, (y - 1.8) / 2.4) < 1) return false;
            }
            if (arch) {
                double u = x * turnX + z * turnZ, v = z * turnX - x * turnZ;
                if (Math.abs(Math.hypot(u / span, up / rise) - 1) < 0.21 + 0.2 * rough && Math.abs(v) < thick + 3 * noise(x * 0.24, up * 0.24, z * 0.24, 2)) return true;
            }
            for (Pillar p : pillars) {
                double far = Math.hypot(x - p.x - p.leanX * up, z - p.z - p.leanZ * up);
                if (far > p.wide + 2) continue;
                double wide = p.wide * (1 - 0.45 * Math.clamp(up / p.high, 0, 1)) + 3 * noise(x * 0.33, up * 0.33, z * 0.33, 10 + p.salt);
                if (far < wide && up < p.high + 3 * noise(x * 0.25, 0, z * 0.25, 40)) return true;
            }
            return false;
        }

        /** The block of a piece of rock. {@code open}: water over it. {@code side}: water beside it. */
        public String block(int x, int y, int z, boolean open, boolean side) {
            double patch = noise(x * 0.22, y * 0.22, z * 0.22, 3), pick = roll(x, y, z, 1);
            if ((open && patch > -0.14 || side && patch > 0.13) && pick < 0.92)
                return kind.crust.get(Math.clamp((int) ((noise(x * 0.13, y * 0.13, z * 0.13, 4) * 1.7 + 0.5) * kind.crust.size()), 0, kind.crust.size() - 1));
            double vein = noise(x * 0.2, y * 0.2, z * 0.2, 5);
            return kind.rock.get(vein > 0.1 ? 1 : vein < -0.12 ? 2 : 0);
        }

        /** What stands on top of a block at {@code x}, {@code y}, {@code z}: a block's name, "coral", "fan", "kelp", or null for bare. */
        public String growth(int x, int y, int z, boolean onRock) {
            double k = roll(x, y, z, 2);
            if (!onRock) {
                // The seabed round the rock: weed in drifts, and a few things that glow in it.
                if (Math.hypot(x, z) > REACH - 6 * roll(x, 0, z, 3)) return null;
                if (k > 0.965) return anemone(x, y, z);
                if (k > 0.945) return sponge(x, y, z);
                double drift = noise(x * 0.15, 0, z * 0.15, 6);
                if (drift > 0.16 && k < kind.kelp) return "kelp";
                return k > 0.2 && k < 0.2 + (drift + 0.35) * (0.3 + kind.grass) ? "seagrass" : null;
            }
            if ((k -= kind.coral) < 0) return roll(x, y, z, 4) < 0.5 ? "coral" : "fan";
            if ((k -= kind.anemone) < 0) return anemone(x, y, z);
            if ((k -= kind.sponge) < 0) return sponge(x, y, z);
            if ((k -= kind.pickle) < 0) return "sea_pickle";
            if ((k -= kind.kelp) < 0) return "kelp";
            return k < kind.grass ? "seagrass" : null;
        }

        /** Neighbours share a colour. */
        private String anemone(int x, int y, int z) {
            int n = kind.anemones.size();
            return kind.anemones.get(Math.clamp((int) ((noise(x * 0.11, y * 0.11, z * 0.11, 7) * 1.8 + 0.5) * n), 0, n - 1));
        }

        private String sponge(int x, int y, int z) { return kind != Kind.MILD && roll(x, y, z, 5) < 0.4 ? "violet_tube_sponge" : "gold_tube_sponge"; }

        /** The coral of a spot, such as "tube". */
        public String coral(int x, int y, int z) { return kind.corals.get((int) (roll(x, y, z, 6) * kind.corals.size())); }

        /** What clings to the side of the rock beside a spot of water: "fan", "glow_lichen" or null. */
        public String side(int x, int y, int z) {
            double k = roll(x, y, z, 7);
            return k < kind.fans ? "fan" : k > 0.95 ? "glow_lichen" : null;
        }

        /** Whether light clings to the rock over a spot: the roofs of the caves and the undersides of the arches. */
        public boolean lit(int x, int y, int z) { return roll(x, y, z, 8) < 0.2; }

        /** How tall kelp grows on a spot, blocks. */
        public int kelp(int x, int z) { return 4 + (int) (roll(x, 0, z, 9) * 11); }

        /** An even number from 0 to 1 for one use of one spot. */
        public double roll(int x, int y, int z, int use) { return (mix(seed + use * 0x9E3779B97F4A7C15L, x, y, z) >>> 11) * 0x1.0p-53; }

        /** Smooth, from -0.5 to 0.5. */
        private double noise(double x, double y, double z, int use) {
            int ix = (int) Math.floor(x), iy = (int) Math.floor(y), iz = (int) Math.floor(z);
            double fx = ease(x - ix), fy = ease(y - iy), fz = ease(z - iz), sum = 0;
            for (int i = 0; i < 8; i++) {
                int dx = i & 1, dy = i >> 1 & 1, dz = i >> 2;
                sum += (dx == 1 ? fx : 1 - fx) * (dy == 1 ? fy : 1 - fy) * (dz == 1 ? fz : 1 - fz) * roll(ix + dx, iy + dy, iz + dz, 100 + use);
            }
            return sum - 0.5;
        }

        private static double ease(double t) { return t * t * (3 - 2 * t); }
    }

    private static long mix(long seed, int x, int y, int z) {
        long h = seed ^ x * 0x9E3779B97F4A7C15L ^ y * 0xC2B2AE3D27D4EB4FL ^ z * 0x165667B19E3779F9L;
        h = (h ^ h >>> 30) * 0xBF58476D1CE4E5B9L;
        h = (h ^ h >>> 27) * 0x94D049BB133111EBL;
        return h ^ h >>> 31;
    }
}
