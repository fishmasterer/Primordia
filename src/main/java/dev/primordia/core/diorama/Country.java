package dev.primordia.core.diorama;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static dev.primordia.core.diorama.Backdrop.hash;
import static dev.primordia.core.diorama.Backdrop.noise;

/**
 * Wide country for a creature to stand in the middle of, out to where haze hides it: level near the creature, with hills,
 * ponds and woods farther off, or a beach with open sea. Made of the same blocks as the editor's {@link Diorama}. The same
 * setting, seed and clearing always give the same country.
 */
public final class Country {
    /** How far the blocks reach from the middle each way. */
    public static final int RADIUS = 56;
    /** How far out the sea and the shore beside it go on, as {@link Far} squares {@link #TILE} blocks wide. */
    public static final int SEA_RADIUS = 280, TILE = 8;

    /** A square of plain sea or shore beyond the blocks, by its lowest corner. */
    public record Far(int x, int z, boolean sea) {}

    /** How the land lies: how high its hills go, and how many tall things stand on it. */
    private record Lie(double hills, int woods) {}

    private static Lie lie(Setting s) {
        return switch (s) {
            case PLAINS -> new Lie(7, 34);
            case FOREST -> new Lie(9, 170);
            case JUNGLE -> new Lie(12, 190);
            case SAVANNA -> new Lie(6, 40);
            case DESERT -> new Lie(9, 46);
            case BADLANDS -> new Lie(12, 60);
            case SNOW -> new Lie(10, 110);
            case PEAKS -> new Lie(24, 40);
            case SWAMP -> new Lie(3, 90);
            case SEA -> new Lie(5, 26);
            case SEABED -> new Lie(8, 170);
            case CAVES -> new Lie(14, 130);
            case NETHER -> new Lie(14, 80);
            case END -> new Lie(7, 50);
        };
    }

    private final int clear;
    private final int[][] heights = new int[RADIUS * 2][RADIUS * 2];
    private final String[][] tops = new String[RADIUS * 2][RADIUS * 2];
    private final List<Diorama.Prop> props = new ArrayList<>();
    private final List<int[]> pool = new ArrayList<>();
    private final List<Far> far = new ArrayList<>();
    private final Diorama.Makings makings;
    private final Set<Long> shaded = new HashSet<>();
    /** Which way the sea is, as a ground direction, or null where there is none. */
    private final double[] sea;
    private final double dry;

    private Country(Diorama.Makings makings, int clear, double[] sea, double dry) {
        this.dry = dry;
        this.makings = makings;
        this.clear = clear;
        this.sea = sea;
    }

    /** Wide country inland. {@code bare} is how far the ground round the middle is trodden bare, 0 for not at all. */
    public static Country land(Setting s, String cover, int clear, double bare, long seed) { return make(s, cover, clear, bare, seed, null, 0); }

    /** A beach. The open sea starts about {@code dry} blocks from the middle, the way {@code seaX}, {@code seaZ} points. */
    public static Country shore(Setting s, String cover, int clear, double dry, double seaX, double seaZ, long seed) {
        double l = Math.hypot(seaX, seaZ);
        return make(s, cover, clear, 0, seed, l < 1e-6 ? new double[]{0, -1} : new double[]{seaX / l, seaZ / l}, dry);
    }

    private static Country make(Setting s, String cover, int clear, double bare, long seed, double[] sea, double dry) {
        Country c = new Country(Diorama.makings(s, cover), Math.max(6, Math.min(30, clear)), sea, dry);
        int sd = (int) (seed ^ (seed >>> 32)) & 0xFFFF;
        Lie lie = lie(s);
        for (int x = -RADIUS; x < RADIUS; x++) for (int z = -RADIUS; z < RADIUS; z++) c.shape(x, z, lie, bare, sd);
        // Trees cast what shade they have straight down, so woods are dark underneath.
        c.woods(lie, sd);
        c.plants(sd);
        for (Diorama.Prop p : c.props) for (Diorama.Block b : p.blocks()) if (b.y() > c.height(b.x(), b.z()) + 1 && Diorama.full(b.id())) c.shaded.add(at(b.x(), b.z()));
        if (sea != null) c.beyond();
        return c;
    }

    /** How far past the water's edge a place is, in blocks; less than 0 on land. The edge winds, and runs a little aslant. */
    private double out(double x, double z) {
        double t = z * sea[0] - x * sea[1], s = x * sea[0] + z * sea[1];
        return s - dry - t * 0.3 + 2 * Math.sin(t / 9);
    }

    private void shape(int x, int z, Lie lie, double bare, int sd) {
        double r = Math.hypot(x + 0.5, z + 0.5), rise = Math.max(0, Math.min(1, (r - clear) / (12 + lie.hills)));
        double out = sea == null ? 0 : out(x + 0.5, z + 0.5), sand = clear * 1.6;
        if (sea != null) rise *= Math.max(0, Math.min(1, (-out - sand) / 14)); // dunes, not a cliff, behind the beach
        int h = (int) Math.round((noise(x * 0.06, z * 0.06, sd + 3, 0) * 1.3 - 0.35) * lie.hills * rise);
        boolean wet = makings.liquid().length() > 0;
        h = Math.max(wet ? -3 : 0, h);
        String top = noise(x * 0.4, z * 0.4, sd + 7, 0) > 0.72 ? makings.patch() : makings.top();
        if (sea != null) {
            if (out > 0) h = Math.max(-4, -1 - (int) (out / 5));
            else h = Math.max(0, h);
            top = out > -sand - 3 ? "sand" : "grass_block";
        }
        if (h < 0) {
            if (makings.liquid().isEmpty() && sea == null) h = 0;
            else {
                top = sea != null ? "sand" : makings.poolBed();
                pool.add(new int[]{x, z});
            }
        }
        if (r + (noise(x * 0.6, z * 0.6, sd + 2, 0) - 0.5) * 1.6 < bare && h == 0) top = switch (makings.top()) {
            case "grass_block" -> "coarse_dirt";
            case "snow_block" -> "coarse_dirt";
            default -> makings.top();
        };
        heights[x + RADIUS][z + RADIUS] = h;
        tops[x + RADIUS][z + RADIUS] = top;
    }

    private void woods(Lie lie, int sd) {
        String[] tall = sea != null ? new String[]{"tree:oak", "rock:cobblestone"} : makings.tall();
        Set<Long> taken = new HashSet<>();
        int left = lie.woods;
        for (int i = 0; i < lie.woods * 8 && left > 0; i++) {
            int x = (int) (hash(sd, i, 81) * (RADIUS * 2 - 8)) - RADIUS + 4, z = (int) (hash(sd, i, 82) * (RADIUS * 2 - 8)) - RADIUS + 4;
            if (Math.hypot(x + 0.5, z + 0.5) < clear + 5 || noise(x * 0.06, z * 0.06, sd + 13, 0) < 0.42) continue; // in groves, with gaps
            int h = height(x, z);
            if (h < 0 || sea != null && !tops[x + RADIUS][z + RADIUS].equals("grass_block") || !taken.add(at(Math.floorDiv(x, 4), Math.floorDiv(z, 4)))) continue;
            // Trees stand thicker than rocks: the first kind named is the usual one.
            String kind = tall[hash(sd, i, 83) < 0.6 ? 0 : (int) (hash(sd, i, 84) * 0.9999 * tall.length)];
            List<Diorama.Block> b = new ArrayList<>();
            int top = 0;
            for (Diorama.Block q : Diorama.build(kind, x, z, sd + i * 17, true, 2, (a, c) -> height(a, c) >= 0)) {
                int y = q.y() + h;
                if (y < height(q.x(), q.z())) continue; // inside the hill
                // What stands beside a drop goes down to the ground there.
                if (q.y() == 0) for (int d = height(q.x(), q.z()); d < y; d++) b.add(new Diorama.Block(q.x(), d, q.z(), q.id()));
                b.add(new Diorama.Block(q.x(), y, q.z(), q.id()));
                top = Math.max(top, q.y() + 1);
            }
            if (b.isEmpty()) continue;
            props.add(new Diorama.Prop(x + 0.5, z + 0.5, top, List.copyOf(b)));
            left--;
        }
    }

    private void plants(int sd) {
        Set<Long> taken = new HashSet<>();
        for (Diorama.Prop p : props) for (Diorama.Block b : p.blocks()) if (b.y() <= height(b.x(), b.z())) taken.add(at(b.x(), b.z()));
        String[] plants = makings.plants();
        double thick = Math.min(0.6, makings.thick() / 100.0);
        for (int x = -RADIUS; x < RADIUS; x++) for (int z = -RADIUS; z < RADIUS; z++) {
            int h = height(x, z);
            double r = Math.hypot(x + 0.5, z + 0.5);
            String on = tops[x + RADIUS][z + RADIUS];
            if (h < 0 || r > 40 || r < 2 || taken.contains(at(x, z))) continue;
            String id;
            if (sea != null && on.equals("sand")) {
                if (r < 3 || hash(x, z, sd + 5) > 0.012) continue;
                id = "dead_bush";
            } else if (sea != null) {
                if (hash(x, z, sd + 5) > 0.4) continue;
                id = "short_grass";
            } else {
                if (plants.length == 0 || on.equals("sandstone") || on.equals("coarse_dirt") || on.endsWith("terracotta")) continue;
                // In drifts, thick and thin.
                if (hash(x, z, sd + 5) > thick * (0.55 + noise(x * 0.15, z * 0.15, sd + 17, 0) * 0.9)) continue;
                id = plants[(int) (hash(x, z, sd + 6) * 0.9999 * plants.length)];
                // Flowers and mushrooms are half as many as on the small slice, where there are few of anything.
                if (!id.endsWith("grass") && !id.equals("fern") && hash(x, z, sd + 8) > 0.45) id = plants[0];
            }
            props.add(new Diorama.Prop(x + 0.5, z + 0.5, 1, List.of(new Diorama.Block(x, h, z, id))));
        }
    }

    private void beyond() {
        for (int x = -SEA_RADIUS; x < SEA_RADIUS; x += TILE) for (int z = -SEA_RADIUS; z < SEA_RADIUS; z += TILE) {
            if (x >= -RADIUS && x < RADIUS && z >= -RADIUS && z < RADIUS) continue;
            far.add(new Far(x, z, out(x + TILE / 2.0, z + TILE / 2.0) > 0));
        }
    }

    /** How far from the middle nothing tall stands. */
    public int clear() { return clear; }

    /** How high the ground's top is: 0 round the middle, under 0 below water. Past the edge it goes on as at the edge. */
    public int height(int x, int z) {
        return heights[Math.max(0, Math.min(RADIUS * 2 - 1, x + RADIUS))][Math.max(0, Math.min(RADIUS * 2 - 1, z + RADIUS))];
    }

    /** Whether there is dry level ground at a place, for a shadow to fall on. */
    public boolean firm(int x, int z) { return height(x, z) == 0; }

    /** Tall things and plants, in blocks whose heights count from the middle's ground. */
    public List<Diorama.Prop> props() { return props; }

    /** The x and z of every block of open water, lava or ice. */
    public List<int[]> pool() { return pool; }

    public String liquid() { return pool.isEmpty() ? "" : sea != null ? "water" : makings.liquid(); }

    public List<Far> far() { return far; }

    /** The sides of the ground that show. */
    public List<Diorama.Face> ground() {
        List<Diorama.Face> out = new ArrayList<>();
        Diorama.Solid solid = (x, y, z) -> y < height(x, z);
        for (int x = -RADIUS; x < RADIUS; x++) for (int z = -RADIUS; z < RADIUS; z++) {
            int h = height(x, z);
            String top = tops[x + RADIUS][z + RADIUS];
            float dim = shaded.contains(at(x, z)) ? 0.72f : 1;
            Diorama.Block b = new Diorama.Block(x, h - 1, z, top);
            out.add(dim(Diorama.face(solid, b, 1), dim));
            for (int s = 2; s < 6; s++) for (int y = h - 1; y >= height(x + Diorama.SIDES[s][0], z + Diorama.SIDES[s][2]); y--) {
                String id = y == h - 1 ? top : y > h - 4 ? makings.under() : makings.deep();
                out.add(dim(Diorama.face(solid, new Diorama.Block(x, y, z, sea != null && !top.equals("grass_block") ? "sand" : id), s), dim));
            }
        }
        return out;
    }

    private static Diorama.Face dim(Diorama.Face f, float by) {
        if (by < 1) for (int i = 0; i < 4; i++) f.shade()[i] *= by;
        return f;
    }

    /**
     * How much of a plant near the middle to show, from 0 to 1: it sinks into the ground before it would stand between the
     * viewer and the creature, or right in front of the viewer's eye.
     *
     * @param toward how far it stands toward the viewer from the creature's middle, in blocks (negative: behind)
     * @param aside  how far to the side
     * @param clear  how far the creature reaches from its middle
     * @param eye    how far off the viewer stands
     */
    public static double shown(double toward, double aside, double clear, double eye) {
        double past = Math.max(0, Math.min(1, (Math.abs(aside) - clear - 1) / 1.5)), behind = Math.max(0, Math.min(1, -toward - clear * 0.6));
        double near = Math.max(0, Math.min(1, (Math.hypot(toward - eye, aside) - 3) / 1.5));
        return Math.min(near, Math.max(past, behind));
    }

    private static long at(int x, int z) { return (x + 4096L) << 20 | (z + 4096L); }
}
