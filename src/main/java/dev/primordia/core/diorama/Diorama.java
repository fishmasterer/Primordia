package dev.primordia.core.diorama;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static dev.primordia.core.diorama.Backdrop.hash;
import static dev.primordia.core.diorama.Backdrop.noise;

/**
 * The round slice of country a creature stands on in the editor: ground blocks with their tops at y 0, a pool where the country
 * has one, plants, and a few tall things kept toward the edge. The middle is always clear. The same setting, size and seed
 * always give the same slice.
 */
public final class Diorama {
    /** Anything that stands on the ground: one or more blocks around a middle, which is hidden while it would cover the creature. */
    public record Prop(double x, double z, int tall, List<Block> blocks) {}

    public record Block(int x, int y, int z, String id) {}

    /**
     * One side of a ground or prop block that shows. {@code shade} is the light its four corners let in; corners go as
     * {@link #CORNERS} has them.
     */
    public record Face(Block block, int side, float[] shade) {}

    /** Outward steps of the six sides: down, up, north (-z), south, west (-x), east, as the game counts them. */
    public static final int[][] SIDES = {{0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}};
    /** The four corners of each side of a unit block, going round. */
    public static final int[][][] CORNERS = {
            {{0, 0, 0}, {1, 0, 0}, {1, 0, 1}, {0, 0, 1}}, {{0, 1, 0}, {0, 1, 1}, {1, 1, 1}, {1, 1, 0}},
            {{0, 0, 0}, {0, 1, 0}, {1, 1, 0}, {1, 0, 0}}, {{0, 0, 1}, {1, 0, 1}, {1, 1, 1}, {0, 1, 1}},
            {{0, 0, 0}, {0, 0, 1}, {0, 1, 1}, {0, 1, 0}}, {{1, 0, 0}, {1, 1, 0}, {1, 1, 1}, {1, 0, 1}}};

    /** What a setting is made of. {@code liquid} is empty where there is no pool. */
    record Makings(String top, String patch, String under, String deep, String liquid, String poolBed, double pool,
                           String[] plants, int thick, String[] tall) {}

    private static final String[] NONE = {};

    private static Makings makings(Setting s) {
        return switch (s) {
            case PLAINS -> m("grass_block", "coarse_dirt", "dirt", "stone", "water", "sand", 1.9,
                    a("short_grass", "short_grass", "short_grass", "short_grass", "dandelion", "poppy", "oxeye_daisy", "cornflower"), 60, a("tree:oak", "rock:cobblestone"));
            case FOREST -> m("grass_block", "podzol", "dirt", "stone", "water", "gravel", 1.7,
                    a("short_grass", "short_grass", "fern", "fern", "red_mushroom", "brown_mushroom", "lily_of_the_valley"), 56, a("tree:dark_oak", "tree:oak", "rock:mossy_cobblestone"));
            case JUNGLE -> m("grass_block", "podzol", "dirt", "stone", "water", "clay", 1.9,
                    a("short_grass", "fern", "fern", "fern", "bamboo"), 44, a("tree:jungle", "pile:jungle_leaves", "pile:melon"));
            case SAVANNA -> m("grass_block", "coarse_dirt", "dirt", "stone", "", "", 0,
                    a("short_grass", "short_grass", "short_grass", "dead_bush"), 46, a("tree:acacia", "rock:coarse_dirt"));
            case DESERT -> m("sand", "sandstone", "sand", "sandstone", "", "", 0, a("dead_bush"), 7, a("cactus", "cactus", "rock:sandstone"));
            case BADLANDS -> m("red_sand", "orange_terracotta", "terracotta", "red_terracotta", "", "", 0, a("dead_bush"), 7, a("mesa", "cactus", "mesa"));
            case SNOW -> m("snow_block", "grass_block", "dirt", "stone", "ice", "packed_ice", 1.9, a("fern"), 4, a("tree:spruce", "tree:spruce", "rock:stone"));
            case PEAKS -> m("stone", "snow_block", "stone", "andesite", "", "", 0, NONE, 0, a("rock:stone", "rock:andesite", "rock:snow_block"));
            case SWAMP -> m("grass_block", "mud", "dirt", "clay", "water", "mud", 3.0,
                    a("short_grass", "short_grass", "blue_orchid", "brown_mushroom", "fern"), 26, a("tree:mangrove", "pile:moss_block"));
            case SEA -> m("sand", "gravel", "sand", "sandstone", "water", "sand", 3.4, NONE, 0, a("rock:stone", "rock:mossy_cobblestone"));
            case SEABED -> m("sand", "sandstone", "sand", "stone", "", "", 0,
                    a("seagrass", "seagrass", "seagrass", "tube_coral", "brain_coral", "fire_coral", "horn_coral"), 30, a("kelp", "kelp", "pile:brain_coral_block", "kelp", "pile:tube_coral_block"));
            case CAVES -> m("stone", "gravel", "stone", "deepslate", "water", "clay", 1.8, a("brown_mushroom", "red_mushroom"), 5,
                    a("spike:dripstone_block", "rock:cobbled_deepslate", "pile:amethyst_block", "spike:dripstone_block"));
            case NETHER -> m("netherrack", "crimson_nylium", "netherrack", "blackstone", "lava", "netherrack", 1.8, a("crimson_roots", "crimson_roots", "crimson_fungus"), 14,
                    a("spike:basalt", "pile:nether_wart_block", "spike:basalt"));
            case END -> m("end_stone", "end_stone", "end_stone", "end_stone", "", "", 0, NONE, 0, a("spike:obsidian", "rock:end_stone"));
        };
    }

    /** What a setting is made of, or a planet or modded land whose ground is all {@code cover} ("" for none). */
    static Makings makings(Setting s, String cover) {
        return cover.isEmpty() ? makings(s) : m(cover, cover, cover, "minecraft:stone", "", "", 0, NONE, 0, a("rock:" + cover, "rock:" + cover));
    }

    private static Makings m(String top, String patch, String under, String deep, String liquid, String bed, double pool, String[] plants, int thick, String[] tall) {
        return new Makings(top, patch, under, deep, liquid, bed, pool, plants, thick, tall);
    }

    private static String[] a(String... s) { return s; }

    /** Every block the slices can use, as the game names them (without the namespace), for tests. */
    public static java.util.Set<String> blockIds() {
        java.util.Set<String> out = new java.util.TreeSet<>();
        for (Setting s : Setting.values()) for (int seed = 0; seed < 6; seed++) {
            Diorama d = of(s, "", 10, seed, true);
            d.ground.values().forEach(b -> out.add(b.id));
            d.props.forEach(p -> p.blocks.forEach(b -> out.add(b.id)));
        }
        return out;
    }

    private final int radius;
    private final Map<Long, Block> ground = new HashMap<>();
    private final List<Prop> props = new ArrayList<>();
    private final List<int[]> pool = new ArrayList<>();
    private String liquid = "";
    private List<Face> faces;

    private Diorama(int radius) { this.radius = radius; }

    public int radius() { return radius; }

    public List<Prop> props() { return props; }

    /** The x and z of every block of open water, lava or ice. */
    public List<int[]> pool() { return pool; }

    /** What the pool holds, "" for none. */
    public String liquid() { return liquid; }

    /** Whether there is ground (not pool, not thin air) under a block column. */
    public boolean firm(int x, int z) { return ground.containsKey(key(x, -1, z)); }

    /** How high a body stands at a place: 0 on the ground, -1 on the bed of the pool, or the top of what rises from the ground there. */
    public double floor(double x, double z) {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z), top = firm(bx, bz) ? 0 : -1;
        for (Prop p : props) {
            if (Math.abs(p.x - x) > 5 || Math.abs(p.z - z) > 5) continue;
            for (int y = Math.max(0, top); ; y++) {
                int at = y;
                if (p.blocks.stream().noneMatch(b -> b.x == bx && b.z == bz && b.y == at && (full(b.id) || b.id.equals("cactus")))) break;
                top = y + 1;
            }
        }
        return top;
    }

    /**
     * @param cover  the block underfoot to lay instead of the setting's own, for planets and modded lands ("" for none);
     *               nothing grows on it and its rocks are made of it
     * @param radius how many blocks it reaches from the middle
     */
    public static Diorama of(Setting s, String cover, int radius, long seed) { return of(s, cover, radius, seed, false); }

    /** @param pen whether it is the editor's test pen, which also has a ledge to jump up and a dummy to bite */
    public static Diorama of(Setting s, String cover, int radius, long seed, boolean pen) {
        Makings m = makings(s, cover);
        Diorama d = new Diorama(radius);
        int sd = (int) (seed ^ (seed >>> 32)) & 0xFFFF;
        double turn = hash(sd, 1, 3) * Math.PI * 2, far = Math.max(radius * 0.66, m.pool + 1.9);
        double px = Math.cos(turn) * far, pz = Math.sin(turn) * far;
        for (int x = -radius - 1; x <= radius; x++) for (int z = -radius - 1; z <= radius; z++) {
            double r = Math.hypot(x + 0.5, z + 0.5), edge = radius - 0.2 + (noise(x * 0.35, z * 0.35, sd + 3, 0) - 0.5) * 1.8;
            if (r >= edge) continue;
            int deep = (int) Math.max(1, Math.min(5, (edge - r) * 0.9 + 1));
            boolean wet = m.pool > 0 && Math.hypot(x + 0.5 - px, z + 0.5 - pz) + (noise(x * 0.5, z * 0.5, sd + 9, 0) - 0.5) * 1.2 < m.pool && edge - r > 0.9;
            if (wet) {
                d.pool.add(new int[]{x, z});
                d.ground(x, -2, z, m.poolBed);
                d.ground(x, -3, z, m.under);
                continue;
            }
            d.ground(x, -1, z, noise(x * 0.4, z * 0.4, sd + 7, 0) > 0.66 ? m.patch : m.top);
            for (int k = 1; k < deep; k++) d.ground(x, -1 - k, z, k < 3 ? m.under : m.deep);
        }
        d.liquid = d.pool.isEmpty() ? "" : m.liquid;
        if (pen) d.furnish(m, turn);
        d.stand(m, sd, turn);
        d.grow(m, sd);
        return d;
    }

    private void ground(int x, int y, int z, String id) { ground.put(key(x, y, z), new Block(x, y, z, id)); }

    /** Where the dummy stands: straight ahead of a body that has just come in. */
    public static final int DUMMY_X = 0, DUMMY_Z = 3;

    /** The test pen's own things: the dummy, and steps one and two blocks high on the side away from the pool. */
    private void furnish(Makings m, double poolAt) {
        ground(DUMMY_X, -1, DUMMY_Z, m.top);
        pool.removeIf(p -> p[0] == DUMMY_X && p[1] == DUMMY_Z);
        dummy = new Prop(DUMMY_X + 0.5, DUMMY_Z + 0.5, 2, List.of(new Block(DUMMY_X, 0, DUMMY_Z, "hay_block"), new Block(DUMMY_X, 1, DUMMY_Z, "carved_pumpkin")));
        props.add(dummy);
        double a = poolAt + Math.PI * 0.75, b = poolAt + Math.PI * 1.25, t = Math.sin(a) < Math.sin(b) ? a : b; // the one farther from the dummy
        int x = (int) Math.floor(Math.cos(t) * 4), z = (int) Math.floor(Math.sin(t) * 4);
        List<Block> steps = new ArrayList<>();
        for (int i = -1; i <= 1; i++) for (int k = 0; k < 2; k++) for (int y = 0; y <= (i < 0 ? 0 : 1); y++) if (firm(x + i, z + k)) steps.add(new Block(x + i, y, z + k, m.deep));
        props.add(new Prop(x + 0.5, z + 1, 2, List.copyOf(steps)));
    }

    private Prop dummy;

    /** The test pen's dummy, or null. */
    public Prop dummy() { return dummy; }

    /** Tall things: spread round the edge, off the pool. */
    private void stand(Makings m, int sd, double poolAt) {
        int n = m.tall.length;
        for (int i = 0; i < n; i++) {
            double t = poolAt + Math.PI * 2 * (i + 1) / (n + 1) + (hash(sd, i, 21) - 0.5) * 0.5, r = radius * 0.72;
            int x = (int) Math.floor(Math.cos(t) * r), z = (int) Math.floor(Math.sin(t) * r);
            if (!firm(x, z)) continue;
            List<Block> b = build(m.tall[i], x, z, sd + i * 17, radius >= 7, 0, this::firm); // on a small slice a big rock would fill the view
            b.removeIf(q -> q.y == 0 && !firm(q.x, q.z));
            int tall = 0;
            for (Block q : b) tall = Math.max(tall, q.y + 1);
            if (!b.isEmpty()) props.add(new Prop(x + 0.5, z + 0.5, tall, List.copyOf(b)));
        }
    }

    /** Whether there is ground under a block column. */
    public interface Firm { boolean at(int x, int z); }

    /** @param roomy whether there is room for big rocks, @param more how much taller trees and spikes are than on the slice */
    static List<Block> build(String what, int x, int z, int sd, boolean roomy, int more, Firm firm) {
        List<Block> b = new ArrayList<>();
        int colon = what.indexOf(':');
        String kind = colon < 0 ? what : what.substring(0, colon), of = colon < 0 ? "" : what.substring(colon + 1);
        double h = hash(sd, 5, 31);
        switch (kind) {
            case "tree" -> {
                int tall = 3 + more + (int) (h * 2.9);
                for (int y = 0; y < tall; y++) b.add(new Block(x, y, z, of + "_log"));
                boolean cone = of.equals("spruce"), flat = of.equals("acacia");
                int from = cone ? 1 : tall - (flat ? 1 : 2), to = tall + (cone ? 2 : 1);
                for (int y = from; y <= to; y++) {
                    double r = cone ? Math.max(0.6, 2.4 - (y - from) * 0.55 - ((y - from) & 1) * 0.7) : flat ? (y == to ? 1.5 : y == tall ? 2.7 : 0) : y == to ? 1.3 : 2.4;
                    for (int i = -3; i <= 3; i++) for (int k = -3; k <= 3; k++) {
                        if (Math.hypot(i, k) > r - 0.35 * hash(i + 9 * y, k, sd) || (i == 0 && k == 0 && y < tall)) continue;
                        b.add(new Block(x + i, y, z + k, of + "_leaves"));
                    }
                }
            }
            case "rock", "pile" -> {
                boolean big = kind.equals("rock") && roomy;
                for (int i = -1; i <= 1; i++) for (int k = -1; k <= 1; k++) for (int y = 0; y < 2; y++) {
                    if (Math.hypot(i, k) * 0.8 + y * 0.9 + hash(i * 5 + y, k, sd) * 0.8 < (big ? 1.5 : 1.15)) b.add(new Block(x + i, y, z + k, of));
                }
            }
            case "spike" -> {
                int tall = 2 + more + (int) (h * 3);
                for (int y = 0; y < tall; y++) b.add(new Block(x, y, z, of));
                for (int i = 0; i < 4; i++) for (int y = 0; y < (int) (hash(sd, i, 33) * tall); y++) b.add(new Block(x + SIDES[2 + i][0], y, z + SIDES[2 + i][2], of));
            }
            case "mesa" -> {
                String[] bands = {"red_terracotta", "orange_terracotta", "terracotta", "yellow_terracotta", "white_terracotta"};
                int tall = 3 + (int) (h * 2);
                for (int i = -1; i <= 1; i++) for (int k = -1; k <= 1; k++) for (int y = 0; y < tall - (hash(i, k, sd) > 0.6 ? 1 : 0) - (i * k != 0 ? 1 : 0); y++)
                    b.add(new Block(x + i, y, z + k, bands[y % bands.length]));
            }
            case "cactus" -> { for (int y = 0; y < 2 + (int) (h * 2); y++) b.add(new Block(x, y, z, "cactus")); }
            case "kelp" -> {
                for (int i = 0; i < 3; i++) {
                    int kx = x + i - 1, kz = z + (int) (hash(sd, i, 35) * 3) - 1, tall = 2 + (int) (hash(sd, i, 36) * 4);
                    if (firm.at(kx, kz)) for (int y = 0; y < tall; y++) b.add(new Block(kx, y, kz, y == tall - 1 ? "kelp" : "kelp_plant"));
                }
            }
            default -> throw new IllegalArgumentException(what);
        }
        return b;
    }

    private void grow(Makings m, int sd) {
        if (m.thick == 0) return;
        java.util.Set<Long> taken = new java.util.HashSet<>();
        for (Prop p : props) for (Block b : p.blocks) if (b.y == 0) taken.add(key(b.x, 0, b.z));
        // As thick as named on a slice six blocks out, and as thick for its size on a bigger one.
        int want = m.thick * radius * radius / 36;
        double clear = Math.max(1.8, radius * 0.3);
        for (int i = 0; i < want * 3 && want > 0; i++) {
            int x = (int) (hash(sd, i, 51) * radius * 2) - radius, z = (int) (hash(sd, i, 52) * radius * 2) - radius;
            if (Math.hypot(x + 0.5, z + 0.5) < clear || !firm(x, z) || !taken.add(key(x, 0, z))) continue;
            String on = ground.get(key(x, -1, z)).id;
            if (on.equals("sandstone") || on.equals("coarse_dirt") || on.endsWith("terracotta") && hash(sd, i, 53) > 0.3) continue;
            String id = m.plants[(int) (hash(sd, i, 54) * 0.9999 * m.plants.length)];
            props.add(new Prop(x + 0.5, z + 0.5, 1, List.of(new Block(x, 0, z, id))));
            want--;
        }
    }

    /** Whether a block fills its whole space, so that it hides what is behind it and is drawn by its sides. */
    public static boolean full(String id) {
        return !(id.endsWith("_coral") || id.endsWith("grass") || id.endsWith("mushroom") || id.endsWith("roots") || id.endsWith("fungus") || id.startsWith("kelp")
                || List.of("fern", "dead_bush", "dandelion", "poppy", "oxeye_daisy", "cornflower", "lily_of_the_valley", "blue_orchid", "bamboo", "cactus").contains(id));
    }

    private static boolean leafy(String id) { return id.endsWith("_leaves"); }

    /** The sides of the ground that show, each corner darker the more blocks crowd it. */
    public List<Face> ground() {
        if (faces == null) faces = List.copyOf(sides(ground.values(), ground));
        return faces;
    }

    /** The sides of a prop's full blocks that show. */
    public static List<Face> sides(Prop p) {
        Map<Long, Block> own = new HashMap<>();
        for (Block b : p.blocks) if (full(b.id)) own.put(key(b.x, b.y, b.z), b);
        return sides(own.values(), own);
    }

    private static List<Face> sides(java.util.Collection<Block> blocks, Map<Long, Block> all) {
        List<Face> out = new ArrayList<>();
        for (Block b : blocks) for (int s = 0; s < 6; s++) {
            int[] n = SIDES[s];
            Block next = all.get(key(b.x + n[0], b.y + n[1], b.z + n[2]));
            if (next != null && (!leafy(next.id) || leafy(b.id))) continue;
            out.add(face((x, y, z) -> all.containsKey(key(x, y, z)), b, s));
        }
        return out;
    }

    /** Whether a block fills a place. */
    interface Solid { boolean at(int x, int y, int z); }

    static Face face(Solid all, Block b, int side) {
        int[] n = SIDES[side];
        float[] shade = new float[4];
        for (int c = 0; c < 4; c++) shade[c] = (float) (StageLight.side(n[0], n[1]) * corner(all, b, n, CORNERS[side][c]));
        return new Face(b, side, shade);
    }

    /** How open a corner of a side is: each of the three blocks touching it from in front takes a fifth of its light. */
    private static double corner(Solid all, Block b, int[] n, int[] c) {
        int ax = n[0] != 0 ? 1 : 0, bx = n[2] != 0 ? 1 : 2; // the two axes along the side
        int[] p = new int[3], q = new int[3];
        p[ax] = c[ax] * 2 - 1;
        q[bx] = c[bx] * 2 - 1;
        int x = b.x + n[0], y = b.y + n[1], z = b.z + n[2];
        boolean one = all.at(x + p[0], y + p[1], z + p[2]), two = all.at(x + q[0], y + q[1], z + q[2]);
        boolean far = all.at(x + p[0] + q[0], y + p[1] + q[1], z + p[2] + q[2]);
        int crowd = one && two ? 3 : (one ? 1 : 0) + (two ? 1 : 0) + (far ? 1 : 0);
        return 1 - 0.2 * crowd;
    }

    /**
     * How much of a prop to show, from 0 to 1, for a viewer looking down by {@code pitch} degrees: it shrinks into the ground
     * before it would stand between the viewer and the middle of the stage.
     *
     * @param toward how far it stands toward the viewer from the creature's middle, in blocks (negative: behind)
     * @param aside  how far to the side
     * @param clear  how far the creature reaches from its middle
     */
    public static double shown(double toward, double aside, int tall, double pitch, double clear) {
        double wide = tall > 1 ? 2.6 : 0.6;
        // Well to the side it covers nothing; between the two it is part way up, so turning the view moves it smoothly.
        double past = Math.max(0, Math.min(1, (Math.abs(aside) - clear - wide - 1) / 2));
        double p = Math.toRadians(Math.max(1, Math.min(89, pitch)));
        // Its top reaches the picture as high as a spot on the ground this much farther back.
        double free = toward - tall / Math.tan(p) - clear;
        if (tall > 1) return Math.max(past, Math.min(1, Math.max(-toward - wide * 0.5, free) + 0.5));
        return Math.max(past, Math.min(1, Math.max(-toward - 0.2, free) * 2 + 0.5));
    }

    private static long key(int x, int y, int z) { return (x + 512L) << 40 | (y + 512L) << 20 | (z + 512L); }
}
