package dev.primordia.core.arena;

import java.util.List;

/**
 * The ground of its own that the screen before a fight stands on (docs/arenas.md): a level clearing in the style of the apex's arena, with
 * banks, trees or walls round it that hide where it ends. Nothing of the real lair is in the picture, so no slope, tree or water there can get
 * in its way. The fire is over the middle block, at y 0, and the viewer to the south.
 */
public final class LairStage {
    /** It reaches this far from its middle, and from {@link #LOW} up to {@link #HIGH}. */
    public static final int HALF = 32, LOW = -4, HIGH = 26;
    /** The ground is level and bare this far round the fire, and nothing stands before the viewer. */
    public static final double CLEAR = 18.5;
    /** A little way before the viewer nothing is laid but the ground: it would be right before their eyes. */
    private static final double SIDES = 1.75;

    private final ArenaCanvas blocks;
    private final ArenaLand land;

    private LairStage(ArenaLand land) {
        this.land = land;
        blocks = new ArenaCanvas(land.ordinal() * 7919L + 17, HALF);
        blocks.drowned = land == ArenaLand.CITY;
        lay(blocks, land);
    }

    public static LairStage of(ArenaLand land) { return new LairStage(land); }

    public ArenaLand land() { return land; }

    /** Whether somebody can stand on the block there. */
    public boolean firm(int x, int y, int z) { return ArenaCanvas.solid(blocks.get(x, y, z)); }

    /** All the kinds of block there are in it, as a command writes them, and the number of the one at a spot; 0 is air. */
    public List<String> palette() { return blocks.palette(); }

    public int number(int x, int y, int z) { return Math.hypot(x, z) > HALF - 1 ? 0 : blocks.number(x, y, z); }

    /** Whether it is lit by the sky, and not only by its fire and its lamps. */
    public boolean open() { return land != ArenaLand.CAVE; }

    /**
     * How bright the fire, the torches and the lamps make it there, 0 to 15. It is never quite dark, so that everybody can be seen at any hour.
     *
     * @param x blocks from the fire, with {@code y} and {@code z}
     */
    public static int glow(double x, double y, double z) {
        double best = 15 - 0.75 * Math.sqrt(x * x + y * y + z * z);
        for (double[] t : LairGround.TORCHES) for (int side = -1; side <= 1; side += 2) {
            double dx = x - side * t[1], dy = y - 2.2, dz = z - t[0];
            best = Math.max(best, 14 - 0.8 * Math.sqrt(dx * dx + dy * dy + dz * dz));
        }
        return (int) Math.clamp(Math.round(best), 8, 15);
    }

    // ---- laying it -------------------------------------------------------------------------------------------------

    /** Something that stands at the edge. */
    private interface Prop { void at(int x, int y, int z, int i); }

    /** So many things in a bow round the back and the sides, {@code far} from the fire, a little out of line. */
    private static void bow(ArenaCanvas c, int n, double far, double off, Prop p) {
        for (int i = 0; i < n; i++) {
            double a = SIDES * (n == 1 ? 0 : 2.0 * i / (n - 1) - 1) + c.roll(-0.4, 0.4) / n, r = far + c.roll(-off, off);
            int x = (int) Math.round(Math.sin(a) * r), z = (int) Math.round(-Math.cos(a) * r);
            p.at(x, top(c, x, z), z, i);
        }
    }

    /** The first free height over the ground, whatever hangs over it. */
    private static int top(ArenaCanvas c, int x, int z) {
        for (int y = LOW + 1; y < HIGH; y++) if (ArenaCanvas.solid(c.get(x, y - 1, z)) && !ArenaCanvas.solid(c.get(x, y, z))) return y;
        return HIGH;
    }

    /** Level in the middle, and banks up to {@code high} at the edge, so that nobody sees past it. */
    private static ArenaCanvas.Lie banks(ArenaCanvas c, double high, double lumps) {
        return (x, z) -> {
            double d = (Math.hypot(x, z) - CLEAR - 2 * c.noise(x, z, 0.2, 8)) / (HALF - 1 - CLEAR);
            if (d <= 0) return 0;
            double h = Math.pow(Math.min(1, 1.15 * d), 1.6) * high + Math.min(1, 3 * d) * lumps * (c.noise(x, z, 0.14, 1) - 0.4);
            double edge = Math.clamp((Math.hypot(x, z) - CLEAR - 1) / (HALF - 4 - CLEAR - 1), 0, 1); // which is higher than the viewer's eyes
            return Math.max(h, h + (6.6 + c.noise(x, z, 0.3, 7) - h) * edge * edge);
        };
    }

    /** Small plants, thick at the edge and thin where people stand. */
    private static void plants(ArenaCanvas c, String soil, double thick, String... kinds) {
        for (int x = -HALF; x < HALF; x++) for (int z = -HALF; z < HALF; z++) {
            double d = Math.hypot(x, z);
            int y = top(c, x, z);
            if (d > 15.5 && z < 9 && c.free(x, y, z) && c.get(x, y - 1, z).startsWith(soil) && c.dice.nextDouble() < thick * (d > CLEAR ? 1 : 0.4)) c.set(x, y, z, kinds[c.dice.nextInt(kinds.length)]);
        }
    }

    private static void lay(ArenaCanvas c, ArenaLand land) {
        switch (land) {
            case GROVE -> grove(c);
            case LAKE -> lake(c);
            case CAVE -> cave(c);
            case SHIP -> ship(c);
            case MESA -> mesa(c);
            case TEMPLE -> temple(c);
            case WOOD -> wood(c);
            case FIELD -> field(c);
            case HOLLOW -> hollow(c);
            case SAVANNA -> savanna(c);
            case SLOPE -> slope(c);
            case CITY -> city(c);
        }
    }

    private static String leaf(String kind) { return kind + "_leaves[persistent=true]"; }

    /** A trunk with roots and a crown of leaves on boughs. */
    private static void tree(ArenaCanvas c, int x, int y, int z, String log, double thick, int tall, double wide, String... leaves) {
        c.trunk(log, x, y - 2, z, x, y + tall, z, thick, thick * 0.7);
        if (thick >= 1) for (int k = 0; k < 5; k++) {
            double a = k * 1.257 + x;
            c.trunk(log, x + Math.cos(a) * thick, y + 1, z + Math.sin(a) * thick, x + Math.cos(a) * (thick + 1.8), y - 2, z + Math.sin(a) * (thick + 1.8), 0.4, 0);
        }
        for (int k = 0; k < 4; k++) {
            double a = k * Math.PI / 2 + z * 0.7, ex = x + Math.cos(a) * wide * 0.6, ez = z + Math.sin(a) * wide * 0.6;
            String l = leaves[k % leaves.length];
            c.trunk(log, x, y + tall - 3, z, ex, y + tall, ez, 0.3, 0);
            c.ball(ex, y + tall + 0.5, ez, wide * 0.62, wide * 0.42, 0.45, false, (p, q, r) -> l);
        }
        c.ball(x, y + tall + wide * 0.35, z, wide * 0.7, wide * 0.45, 0.45, false, (p, q, r) -> leaves[0]);
    }

    /** A low bush. */
    private static void bush(ArenaCanvas c, int x, int y, int z, double wide, String leaf) { c.ball(x, y, z, wide, wide * 0.75, 0.5, false, (p, q, r) -> leaf); }

    private static void rock(ArenaCanvas c, double x, double y, double z, double wide, double tall, String... of) {
        c.ball(x, y, z, wide, tall, 0.25, true, (p, q, r) -> of[(int) (c.noise(p + q, r, 0.4, 9) * (of.length - 0.01))]);
    }

    private static void grove(ArenaCanvas c) {
        c.land(banks(c, 5.5, 2), (x, y, z) -> c.noise(x, z, 0.2, 3) > 0.62 ? "moss_block" : c.noise(x, z, 0.25, 4) > 0.62 ? "podzol" : "grass_block", "dirt", "stone");
        bow(c, 26, 24, 2.5, (x, y, z, i) -> bush(c, x, y, z, 2 + i % 3, leaf(i % 3 == 0 ? "azalea" : "jungle")));
        bow(c, 13, 24, 1.8, (x, y, z, i) -> {
            tree(c, x, y, z, "jungle_log", i % 3 == 0 ? 1.4 : 0.9, 12 + i % 4 * 2, 6, leaf("jungle"), leaf("jungle"), leaf("oak"));
            for (int k = 0; k < 4; k++) c.vine(x + (k % 2 == 0 ? 2 : -2), y + 8 + k, z + (k < 2 ? 1 : -1), y + 2 + k);
        });
        // The boughs of the road over the jungle floor.
        c.trunk("jungle_log", -26, 13, -12, 2, 15, -25, 1.3, 1);
        c.trunk("jungle_log", 26, 11, -8, 6, 14, -26, 1.2, 0.8);
        for (int x = -20; x <= 20; x += 3) for (int z = -26; z < -6; z++) if (!c.free(x, 14, z) || !c.free(x, 13, z)) {
            for (int y = 14; y > 8; y--) if (c.free(x, y, z) && !c.free(x, y + 1, z)) {
                c.vine(x, y, z, y - 2 - x * x % 4);
                break;
            }
        }
        plants(c, "grass_block", 0.5, "short_grass", "fern", "short_grass", "fern");
        plants(c, "podzol", 0.4, "fern", "brown_mushroom");
    }

    private static void lake(ArenaCanvas c) {
        c.land(banks(c, 5.5, 2), (x, y, z) -> Math.hypot(x, z) > CLEAR || c.noise(x, z, 0.16, 3) > 0.44 ? "snow_block" : c.noise(x, z, 0.3, 4) > 0.6 ? "blue_ice" : "packed_ice", "packed_ice", "stone");
        bow(c, 17, 25, 2, (x, y, z, i) -> {
            if (i % 3 == 1) spruce(c, x, y, z, 10 + i % 4 * 2, true);
            else c.beam(x, y - 2, z, x + c.roll(-2, 2), y + 7 + i % 5 * 2, z + c.roll(-2, 2), 2.2, 0, (p, q, r) -> c.noise(p, q + r, 0.4, 5) > 0.55 ? "blue_ice" : "packed_ice");
        });
        bow(c, 9, 20, 1, (x, y, z, i) -> rock(c, x, y, z, 1.6 + i % 2, 1.2, "snow_block", "packed_ice", "snow_block"));
    }

    private static void spruce(ArenaCanvas c, int x, int y, int z, int tall, boolean snowy) {
        c.trunk("spruce_log", x, y - 1, z, x, y + tall, z, 0.3, 0);
        for (int h = 2; h <= tall + 1; h++) {
            double wide = (tall + 2 - h) * 0.34 * (h % 3 == 0 ? 0.6 : h % 3 == 1 ? 0.85 : 1.1);
            int q = (int) Math.ceil(wide);
            for (int dx = -q; dx <= q; dx++) for (int dz = -q; dz <= q; dz++) if (Math.hypot(dx, dz) <= wide + 0.3) c.fill(x + dx, y + h, z + dz, leaf("spruce"));
        }
        if (snowy) for (int dx = -5; dx <= 5; dx++) for (int dz = -5; dz <= 5; dz++) for (int h = tall + 3; h > 2; h--)
            if (!c.free(x + dx, y + h - 1, z + dz)) {
                if (c.free(x + dx, y + h, z + dz)) c.set(x + dx, y + h, z + dz, "snow[layers=" + (1 + Math.floorMod(dx + dz, 2)) + "]");
                break;
            }
    }

    private static void cave(ArenaCanvas c) {
        for (int x = -HALF; x < HALF; x++) for (int z = -HALF; z < HALF; z++) {
            double d = Math.hypot(x, z), rough = c.noise(x, z, 0.16, 1) * 5;
            double floor = d > CLEAR ? (d - CLEAR) * 1.3 + rough - 2 : 0, roof = 19 - d * d / 48 - rough * 0.8;
            for (int y = LOW; y <= HIGH; y++) {
                if (y >= Math.max(0, floor) && y < roof) continue;
                double k = c.noise(x + y * 0.7, z - y * 0.4, 0.2, 2);
                c.set(x, y, z, y == -1 && d < CLEAR + 1 ? k > 0.6 ? "moss_block" : k > 0.36 ? "tuff" : "deepslate" : k > 0.68 ? "tuff" : k > 0.25 ? "deepslate" : "cobbled_deepslate");
            }
        }
        for (int i = 0; i < 34; i++) { // teeth from the roof and out of the floor
            double a = c.roll(-Math.PI, Math.PI), r = c.roll(5, 22);
            int x = (int) (Math.sin(a) * r), z = (int) (-Math.cos(a) * r), y = HIGH;
            while (y > 0 && !c.free(x, y, z)) y--;
            if (y > 9 && (z < 3 || y > 14)) c.beam(x, y + 2, z, x, y - 1 - i % 3 * (z < -4 ? 1 : 0), z, i % 3 == 0 ? 1.2 : 0.7, 0, (p, q, s) -> "dripstone_block");
        }
        bow(c, 12, 20.5, 1, (x, y, z, i) -> c.beam(x, y - 1, z, x, y + 2 + i % 4, z, 1, 0, (p, q, r) -> "dripstone_block"));
        bow(c, 6, 22, 1, (x, y, z, i) -> { // crystals that light the walls
            c.ball(x, y, z, 2.2, 1.6, 0.2, true, (p, q, r) -> "calcite");
            for (int k = 0; k < 3; k++) c.beam(x, y, z, x + c.roll(-2, 2) - Math.signum(x), y + 3 + k, z + c.roll(0, 2), 0.7, 0, (p, q, r) -> (p + q + r) % 5 == 0 ? "pearlescent_froglight[axis=y]" : "amethyst_block");
        });
        plants(c, "moss_block", 0.4, "moss_carpet", "brown_mushroom", "moss_carpet");
    }

    private static void ship(ArenaCanvas c) {
        c.land(banks(c, 5.5, 2.5), (x, y, z) -> c.noise(x, z, 0.3, 4) > 0.74 ? "gravel" : "sand", "sandstone", "stone");
        // The hull lies across the back, broken open in the middle where the apex comes out.
        for (int x = -29; x <= 29; x++) {
            double hole = 7 + 2.5 * c.noise(x, 3, 0.5, 5);
            if (Math.abs(x) < hole) continue;
            double end = Math.max(0, (Math.abs(x) - 17) / 9.0);
            int high = (int) (10 + (x < 0 ? 3 : 0) + 4 * end * end - (Math.abs(x) < hole + 4 ? 5 - (Math.abs(x) - hole) : 0));
            for (int y = -2; y <= high; y++) {
                int z = -20 - (int) Math.round(3 * Math.pow(Math.max(0, 1 - (y + 2) / 9.0), 2)) + (int) Math.round(6 * end * end);
                boolean rib = Math.floorMod(x, 5) == 0;
                if (!rib && y > high - 3 && c.noise(x, y, 0.4, 6) > 0.6) continue;
                c.set(x, y, z, rib ? "dark_oak_log[axis=y]" : y == high || y == high - 5 ? "spruce_planks" : c.noise(x, y * 2, 0.35, 7) > 0.6 ? "spruce_planks" : "dark_oak_planks");
                if (rib) c.set(x, y, z + 1, "stripped_dark_oak_log[axis=y]");
            }
        }
        c.trunk("stripped_spruce_log", -13, -1, -22, -16, 21, -23, 0.8, 0.5);
        c.trunk("stripped_spruce_log", -23, 15, -22, -8, 17, -23, 0.4, 0.2);
        for (int x = -21; x <= -10; x++) for (int y = 9 + Math.abs(x + 15) % 3; y < 16; y++) if (c.noise(x, y, 0.5, 8) > 0.25) c.fill(x, y, -21, "white_wool");
        for (int[] r : new int[][]{{23, -9, 4}, {-24, -5, 4}, {27, 0, 4}, {-27, 3, 4}, {24, 5, 3}}) rock(c, r[0], 3, r[1], r[2], r[2] + 1.5, "stone", "andesite", "mossy_cobblestone");
        for (int[] b : new int[][]{{13, -15}, {14, -14}, {-15, -13}, {17, -11}}) c.set(b[0], 0, b[1], "barrel[facing=up]");
        c.set(13, 1, -15, "barrel[facing=up]");
        plants(c, "sand", 0.05, "dead_bush");
    }

    private static final String[] BANDS = {"terracotta", "orange_terracotta", "orange_terracotta", "red_terracotta", "terracotta", "yellow_terracotta", "white_terracotta", "terracotta", "brown_terracotta"};

    private static void mesa(ArenaCanvas c) {
        c.bands((x, z) -> {
            double d = Math.hypot(x, z) - CLEAR - 2.5 * c.noise(x, z, 0.18, 1);
            return d <= 0 ? 0 : d < 4 ? 5 + Math.round(2 * c.noise(x, z, 0.2, 2)) : 12 + Math.round(5 * c.noise(x, z, 0.12, 3)); // two steps of cliff
        }, (x, y, z) -> y < 4 ? c.noise(x, z, 0.25, 4) > 0.7 ? "coarse_dirt" : "red_sand" : y > 9 ? "red_sand" : "orange_terracotta", BANDS);
        for (int[] s : new int[][]{{-17, -13, 9}, {16, -15, 12}, {20, -4, 7}, {-20, -1, 6}}) for (int y = 0; y < s[2]; y++) // stacks of balanced rock
            c.disc(s[0], y, s[1], y % 4 == 3 ? 1 : y > s[2] - 3 ? 2.6 : 2, BANDS[y % BANDS.length]);
        plants(c, "red_sand", 0.06, "dead_bush");
        plants(c, "coarse_dirt", 0.2, "dead_bush");
    }

    private static void temple(ArenaCanvas c) {
        c.land(banks(c, 6, 3), (x, y, z) -> {
            double d = Math.max(Math.abs(x), Math.abs(z + 4));
            return d < 12.5 && c.noise(x, z, 0.22, 3) > 0.32 ? d > 11.5 ? "chiseled_sandstone" : (x + z) % 5 == 0 ? "cut_sandstone" : "smooth_sandstone" : "sand";
        }, "sandstone", "sandstone");
        for (int side = -1; side <= 1; side += 2) for (int i = 0; i < 4; i++) { // the columns of a hall, some of them broken
            int x = side * (15 + i % 2), z = 1 - i * 6, tall = new int[]{4, 11, 11, 11}[i] - (side > 0 && i == 1 ? 5 : 0);
            for (int y = 0; y < tall; y++) c.disc(x, y, z, 1, y % 4 == 3 ? "chiseled_sandstone" : "cut_sandstone");
            c.disc(x, 0, z, 1.6, "smooth_sandstone");
            if (tall > 10) c.disc(x, tall, z, 1.6, "smooth_sandstone");
        }
        for (int x = -29; x <= 29; x++) { // its back wall, with the way down in it
            int high = 13 - Math.abs(x) / 5 + (int) (2 * c.noise(x, 0, 0.5, 5));
            for (int z = -23; z >= -25; z--) for (int y = 0; y < high; y++) {
                if (Math.abs(x) < 4 && y < 8 - Math.abs(x) / 2) continue;
                c.set(x, y, z, y == high - 2 || y == 4 ? "orange_terracotta" : y % 5 == 0 ? "cut_sandstone" : c.noise(x, y, 0.4, 6) > 0.6 ? "smooth_sandstone" : "sandstone");
            }
        }
        for (int x = -4; x <= 4; x++) for (int y = 0; y < 9; y++) if (c.free(x, y, -25)) c.set(x, y, -26, "black_terracotta");
        for (int side = -1; side <= 1; side += 2) for (int y = 0; y < 4; y++) c.disc(side * 7, y, -21, y == 3 ? 0 : 1, y == 3 ? "gold_block" : "smooth_sandstone");
        plants(c, "sand", 0.05, "dead_bush");
    }

    private static void wood(ArenaCanvas c) {
        c.land(banks(c, 5.5, 2), (x, y, z) -> c.noise(x, z, 0.2, 3) > 0.68 ? "moss_block" : c.noise(x, z, 0.25, 4) > 0.55 ? "podzol" : c.noise(x, z, 0.3, 5) > 0.7 ? "coarse_dirt" : "grass_block", "dirt", "stone");
        String[] leaves = {leaf("oak"), leaf("birch"), leaf("dark_oak"), leaf("azalea")};
        bow(c, 20, 26, 1.5, (x, y, z, i) -> bush(c, x, y, z, 2.2 + i % 2, leaves[i % 4]));
        bow(c, 14, 24, 2, (x, y, z, i) -> tree(c, x, y, z, i % 3 == 1 ? "oak_log" : "dark_oak_log", i % 2 == 0 ? 1.5 : 1, 11 + i % 3 * 2, 6.5, leaves[i % 4], leaves[(i + 1) % 4], leaves[i % 4]));
        WoodLand.mushroom(c, -16, 0, -13, 4, 3, true);
        WoodLand.mushroom(c, 17, 0, -10, 3, 3, false);
        for (int side = -1; side <= 1; side += 2) for (int k = 0; k < 9; k++) { // walls of root on both sides
            int x = side * (11 + k), z = -18 + k / 2, tall = 2 + (k * 5 + side) % 3;
            for (int y = -1; y < tall; y++) c.set(x, y, z, "dark_oak_wood[axis=y]");
            c.set(x, tall, z, "moss_block");
        }
        plants(c, "grass_block", 0.4, "short_grass", "fern", "short_grass", "brown_mushroom");
        plants(c, "podzol", 0.35, "fern", "fern", "red_mushroom");
        plants(c, "moss_block", 0.3, "moss_carpet", "fern");
    }

    private static void field(ArenaCanvas c) {
        c.land(banks(c, 5.5, 1.5), (x, y, z) -> {
            double d = Math.hypot(x, z);
            return y == -1 && d > 15.8 && Math.abs(x) > 3 && z < 8 ? "farmland[moisture=7]" : Math.abs(x) < 2.5 + c.noise(x, z, 0.4, 2) && z < -7 ? "dirt_path" : c.noise(x, z, 0.3, 4) > 0.76 ? "coarse_dirt" : "grass_block";
        }, "dirt", "stone");
        for (int x = -HALF; x < HALF; x++) for (int z = -HALF; z < 8; z++) {
            int y = top(c, x, z);
            if (c.get(x, y - 1, z).startsWith("farmland")) c.set(x, y, z, "wheat[age=7]");
            // The banks are the next fields, up to the hedge.
            if (y > 0 && y < 6 && c.get(x, y - 1, z).equals("grass_block") && Math.abs(x) > 3) {
                c.set(x, y - 1, z, "farmland[moisture=7]");
                c.set(x, y, z, "wheat[age=7]");
            }
        }
        for (int[] b : new int[][]{{-14, 0, -9}, {-14, 0, -8}, {-13, 0, -9}, {-14, 1, -9}, {14, 0, -12}, {15, 0, -12}, {14, 0, -11}}) c.set(b[0], b[1], b[2], "hay_block[axis=x]");
        // A windmill on the left and a scarecrow on the right.
        int mx = -15, mz = -24, my = top(c, mx, mz);
        for (int y = 0; y < 13; y++) c.disc(mx, my - 1 + y, mz, y < 5 ? 3 : 2, y < 4 ? "cobblestone" : y % 4 == 0 ? "stripped_oak_log[axis=y]" : "white_terracotta");
        for (int y = 0; y < 4; y++) c.disc(mx, my + 12 + y, mz, 3 - y, "spruce_planks");
        for (int k = 0; k < 4; k++) for (int r = 1; r < 8; r++) {
            double a = 0.5 + k * Math.PI / 2;
            int x = mx + (int) Math.round(Math.cos(a) * r), y = my + 10 + (int) Math.round(Math.sin(a) * r);
            c.set(x, y, mz + 4, "stripped_spruce_log[axis=z]");
            if (r > 2) c.set(mx + (int) Math.round(Math.cos(a) * r - Math.sin(a) * 1.4), my + 10 + (int) Math.round(Math.sin(a) * r + Math.cos(a) * 1.4), mz + 4, "white_wool");
        }
        c.set(mx, my + 10, mz + 3, "stripped_spruce_log[axis=z]");
        bow(c, 11, 27.5, 0.7, (x, y, z, i) -> {
            if (Math.hypot(x - mx, z - mz) > 9) tree(c, x, y, z, i % 3 == 0 ? "birch_log" : "oak_log", 0.5, 6 + i % 3, 4.5, leaf(i % 3 == 0 ? "birch" : "oak"));
        });
        bow(c, 24, 28, 0.6, (x, y, z, i) -> bush(c, x, y, z, 2, leaf("oak")));
        int sx = 14, sz = -14;
        for (int y = 0; y < 3; y++) c.set(sx, y, sz, "oak_fence");
        for (int d = -1; d <= 1; d++) c.set(sx + d, 2, sz, d == 0 ? "hay_block[axis=y]" : "oak_fence[east=true,west=true]");
        c.set(sx, 3, sz, "carved_pumpkin[facing=south]");
        plants(c, "grass_block", 0.35, "short_grass", "short_grass", "dandelion", "cornflower", "poppy");
    }

    private static void hollow(ArenaCanvas c) {
        c.land((x, z) -> {
            double d = Math.hypot(x, z), pool = Math.max(0, 1 - Math.abs(d - 20.5) / 3.2) * (z < 6 ? 1 : 0);
            return pool > 0 && Math.abs(x) > 2 ? -Math.round(pool * 3) : banks(c, 5.5, 2).at(x, z);
        }, (x, y, z) -> y < -1 || c.noise(x, z, 0.3, 4) > 0.6 ? "mud" : c.noise(x, z, 0.2, 5) > 0.55 ? "moss_block" : "grass_block", "mud", "stone");
        for (int x = -HALF; x < HALF; x++) for (int z = -HALF; z < HALF; z++) if (c.free(x, -1, z)) {
            for (int y = -1; y > LOW && c.free(x, y, z); y--) c.set(x, y, z, "water");
            if (c.dice.nextInt(7) == 0) c.set(x, 0, z, "lily_pad");
        }
        for (int x = -20; x <= 20; x++) for (int y = -2; y < 11 - Math.abs(x) / 7 - (Math.abs(x) < 3 ? 3 : 0); y++) { // the old dam
            int z = -26 + x * x / 90;
            c.set(x, y, z, Math.floorMod(x, 6) == 0 ? "stripped_dark_oak_log[axis=y]" : c.noise(x, y, 0.4, 6) > 0.6 ? "moss_block" : "mangrove_log[axis=x]");
            c.set(x, y, z - 1, "mud");
        }
        bow(c, 11, 24.5, 1.2, (x, y, z, i) -> {
            if (Math.abs(x) < 6) return;
            tree(c, x, y, z, "mangrove_log", 0.8, 11 + i % 3 * 2, 6, leaf("mangrove"));
            for (int k = 0; k < 6; k++) { // on its roots, with moss hanging down
                double a = k * 1.05 + i;
                c.beam(x, y + 5, z, x + Math.cos(a) * 3.6, y - 3, z + Math.sin(a) * 3.6, 0.3, 0, (p, q, r) -> "mangrove_roots");
                int vx = x + (int) (Math.cos(a) * 4.5), vz = z + (int) (Math.sin(a) * 4.5), vy = y + 15;
                while (vy > y + 6 && c.free(vx, vy, vz)) vy--;
                while (vy > y + 5 && !c.free(vx, vy, vz)) vy--;
                c.vine(vx, vy, vz, vy - 3 - k % 3);
            }
        });
        bow(c, 14, 28, 1, (x, y, z, i) -> bush(c, x, y, z, 3, leaf("mangrove")));
        plants(c, "grass_block", 0.45, "short_grass", "fern", "short_grass");
        plants(c, "moss_block", 0.3, "moss_carpet", "fern", "brown_mushroom");
    }

    private static void savanna(ArenaCanvas c) {
        c.land(banks(c, 5.5, 2), (x, y, z) -> c.noise(x, z, 0.2, 3) > 0.7 ? "coarse_dirt" : c.noise(x, z, 0.3, 4) > 0.8 ? "packed_mud" : "grass_block", "dirt", "stone");
        bow(c, 9, 24.5, 2, (x, y, z, i) -> { // flat crowns on leaning trunks
            double lean = Math.signum(x + 0.1) * -2.5;
            int tall = 8 + i % 3 * 2;
            c.trunk("acacia_log", x, y - 2, z, x + lean, y + tall * 0.6, z, 0.6, 0.4);
            c.trunk("acacia_log", x + lean, y + tall * 0.6, z, x + lean * 0.4, y + tall, z, 0.4, 0.3);
            c.trunk("acacia_log", x, y + tall * 0.4, z, x - lean * 1.7, y + tall - 2, z + 1, 0.3, 0);
            c.ball(x + lean * 0.4, y + tall + 0.5, z, 5.2, 1.5, 0.3, false, (p, q, r) -> leaf("acacia"));
            c.ball(x - lean * 1.7, y + tall - 1.5, z + 1, 3.4, 1.2, 0.3, false, (p, q, r) -> leaf("acacia"));
        });
        for (int[] m : new int[][]{{-15, -16, 6}, {-13, -17, 4}, {18, -11, 5}, {20, -2, 7}}) // termite hills
            c.beam(m[0], -1, m[1], m[0] + 0.5, m[2], m[1], 1.6, 0.4, (x, y, z) -> c.noise(x + y, z, 0.6, 6) > 0.55 ? "packed_mud" : "brown_terracotta");
        bow(c, 5, 28, 1, (x, y, z, i) -> rock(c, x, y, z, 4.5, 3.5 + i % 2, "granite", "terracotta", "granite")); // the rocks it rests on
        plants(c, "grass_block", 0.75, "short_grass", "short_grass", "tall_grass[half=lower]");
        plants(c, "coarse_dirt", 0.2, "dead_bush");
        for (int x = -HALF; x < HALF; x++) for (int z = -HALF; z < HALF; z++) for (int y = LOW; y < HIGH; y++)
            if (c.get(x, y, z).equals("tall_grass[half=lower]")) c.fill(x, y + 1, z, "tall_grass[half=upper]");
    }

    private static void slope(ArenaCanvas c) {
        c.land((x, z) -> {
            double d = Math.hypot(x, z) - CLEAR;
            if (d <= 0) return 0;
            double back = Math.max(0, -z / 24.0);
            return Math.min(HIGH - 8, d * (0.55 + 0.8 * back) + 3 * c.noise(x, z, 0.25, 1) * Math.min(1, d / 3));
        }, (x, y, z) -> y < 0 ? c.noise(x, z, 0.22, 3) > 0.62 ? "gravel" : c.noise(x, z, 0.3, 4) > 0.55 ? "stone" : c.noise(x, z, 0.2, 5) > 0.55 ? "andesite" : "grass_block"
                : c.noise(x, z, 0.3, 4) > 0.6 ? "gravel" : y > 9 ? "snow_block" : c.noise(x, z, 0.2, 5) > 0.6 ? "grass_block" : "stone", "stone", "stone");
        for (int[] f : new int[][]{{-17, -11, 9}, {-20, -16, 12}, {17, -14, 11}, {21, -7, 8}, {-22, 0, 7}, {23, 2, 7}, {-8, -23, 8}, {10, -24, 9}}) // fins of slate
            for (int k = -3; k <= 3; k++) for (int y = -2; y < f[2] - Math.abs(k) * 1.6; y++) {
                int x = f[0] + (k + (y > f[2] / 2 ? 1 : 0)) * (f[0] < 0 ? 1 : -1), z = f[1] + k / 2;
                c.set(x, y, z, y % 4 == 3 ? "calcite" : c.noise(x + y, z, 0.4, 6) > 0.6 ? "cobblestone" : c.noise(x, y, 0.4, 7) > 0.5 ? "andesite" : "stone");
            }
        bow(c, 10, 25, 2, (x, y, z, i) -> { if (i % 5 != 2) spruce(c, x, y, z, 7 + i % 3 * 2, y > 8); });
        for (int i = 0; i < 26; i++) { // what came down before
            double a = c.roll(-SIDES, SIDES), r = c.roll(16, 20);
            int x = (int) (Math.sin(a) * r), z = (int) (-Math.cos(a) * r);
            c.set(x, top(c, x, z), z, i % 3 == 0 ? "cobblestone" : i % 3 == 1 ? "andesite" : "stone");
        }
        plants(c, "grass_block", 0.35, "short_grass", "fern", "short_grass");
    }

    private static void city(ArenaCanvas c) {
        c.land(banks(c, 5, 2.5), (x, y, z) -> {
            double d = Math.hypot(x, z);
            if (d < 15 && c.noise(x, z, 0.25, 3) > 0.35) return Math.abs(d - 11) < 0.7 ? "dark_prismarine" : (x + z & 3) == 0 ? "prismarine" : "prismarine_bricks";
            return c.noise(x, z, 0.3, 4) > 0.7 ? "gravel" : "sand";
        }, "sandstone", "stone");
        for (int x = -HALF; x < HALF; x++) for (int z = -HALF; z < 8; z++) { // the walls of the houses all round
            double d = Math.hypot(x, z), a = Math.atan2(x, -z);
            if (d < 26 || d >= 28) continue;
            double house = c.noise(a * 9 + 40, 0, 0.6, 5), high = 11 + 9 * house;
            for (int y = 0; y < high; y++) {
                boolean window = y % 5 >= 2 && y % 5 <= 3 && Math.floorMod((int) Math.floor(a * 26), 4) == 0;
                c.set(x, y, z, window ? (int) (c.noise(a * 7, y / 5, 1.7, 6) * 3) == 1 ? "sea_lantern" : "dark_prismarine" : y % 5 == 0 ? "dark_prismarine" : c.noise(a * 26, y, 0.5, 7) > 0.66 ? "prismarine" : "prismarine_bricks");
            }
        }
        for (int[] p : new int[][]{{-15, -12, 13}, {15, -12, 13}, {-18, -3, 5}, {18, -3, 11}, {-10, -20, 13}, {10, -20, 8}}) { // columns
            for (int y = 0; y < p[2]; y++) c.disc(p[0], y, p[1], 1, y % 6 == 5 ? "sea_lantern" : "quartz_pillar[axis=y]");
            c.disc(p[0], 0, p[1], 1.6, "dark_prismarine");
            if (p[2] > 12) c.disc(p[0], p[2], p[1], 1.8, "dark_prismarine");
        }
        String[] coral = {"tube_coral_block", "brain_coral_block", "bubble_coral_block", "fire_coral_block", "horn_coral_block"};
        bow(c, 15, 21, 1.6, (x, y, z, i) -> {
            for (int k = 0; k < 4; k++) c.beam(x, y - 1, z, x + c.roll(-2.5, 2.5), y + 2 + (i + k) % 4, z + c.roll(-1.5, 1.5), 0.6, 0.2, (p, q, r) -> coral[i % 5]);
        });
    }
}
