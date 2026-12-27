package dev.primordia.core.tribe;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A rival tribe's camp, block by block, after the design spec (city-design/DESIGN.md section 4, drawn by
 * {@code src/camp.py}): a round trampled clearing about 25 across, a fire in a stone-slab ring, the Totem four blocks
 * behind it, five round huts turned to the fire (the chief's bigger, at the back), a thorn fence with one gap between
 * two bone-topped posts, and the work of living. The biome gives the materials, the rival its one highlight colour,
 * and its fixed trait a few props. Nothing has glass, doors, stairs, lanterns or paving: that is the city's look.
 *
 * <p>Coordinates are relative to the fire, y 0 the ground layer, +z toward the gap. Blocks are ids with optional
 * states ({@code minecraft:oak_log[axis=x]}); {@code minecraft:air} clears. The Totem is {@link #TOTEM_LOWER} and
 * {@link #TOTEM_UPPER}, at {@link #TOTEM}.
 */
public final class CampPlan {
    private CampPlan() {}

    public static final String TOTEM_LOWER = "primordia:rival_totem[half=lower]", TOTEM_UPPER = "primordia:rival_totem[half=upper]";
    /** One half of a rival's Totem with its kind's carved head. */
    public static String totem(boolean upper, RivalKind kind) { return "primordia:rival_totem[half=" + (upper ? "upper" : "lower") + ",carving=" + (kind.ordinal() + 1) + ",axis=z]"; }
    /** Where the Totem's lower half stands, relative to the fire. */
    public static final int[] TOTEM = {0, 2, -4};
    /** The clearing's radius, and how far the plan reaches at most (the fence ring and the gate's banners). */
    public static final int RADIUS = 13, REACH = 14;

    /** The rivals' highlight colours, a fixed list of eight that stay apart on screen (spec section 3). */
    public static final List<String> COLOURS = List.of("yellow", "cyan", "red", "purple", "orange", "lime", "magenta", "light_blue");

    /** The colour of a tribe's {@code index}th rival. */
    public static String colour(int index) {
        return COLOURS.get(Math.floorMod(index, COLOURS.size()));
    }

    /** The colours of {@link #COLOURS} as paint, 0xRRGGBB, and the second colour that goes with each: bone or char, whichever stands out on it. */
    private static final int[] PAINT = {0xF2C230, 0x1BA5A5, 0xB5342B, 0x8A38BA, 0xF08022, 0x80C71F, 0xC74EBD, 0x3AB3DA};
    private static final int[] ACCENT = {0x4A2A1A, 0xF0E4C4, 0xF0E4C4, 0xF2C95C, 0x3A2440, 0x23401C, 0xF0E4C4, 0x1F2F5A};

    /** The paint of a tribe's {@code index}th rival, on its huts, its Totem and its head on the winner's pole. */
    public static int paint(int index) { return PAINT[Math.floorMod(index, PAINT.length)]; }

    public static int accent(int index) { return ACCENT[Math.floorMod(index, ACCENT.length)]; }

    /** A camp's props, from its fixed trait (spec, "Personality shows in the props"). */
    public enum Mood { PROUD, CAUTIOUS, CURIOUS, PLAIN }

    public static Mood mood(RivalPersonality.Trait fixed) {
        return switch (fixed) {
            case PROUD, WARLIKE -> Mood.PROUD;
            case CAUTIOUS, FORGIVING -> Mood.CAUTIOUS;
            case CURIOUS, GREEDY -> Mood.CURIOUS;
            default -> Mood.PLAIN;
        };
    }

    // ---- biomes -----------------------------------------------------------------------------------------------

    /** A block chosen by position from weighted choices, so walls and ground look hand-made but stay fixed. */
    interface Mix {
        String at(int x, int y, int z);
    }

    static Mix mix(Object... pairs) {
        int tot = 0;
        for (int i = 1; i < pairs.length; i += 2) tot += (Integer) pairs[i];
        final int total = tot;
        return (x, y, z) -> {
            double r = h(x, y, z, 0) * total;
            for (int i = 0; i < pairs.length; i += 2) {
                r -= (Integer) pairs[i + 1];
                if (r < 0) return (String) pairs[i];
            }
            return (String) pairs[pairs.length - 2];
        };
    }

    /**
     * One biome's kit: the mat colour and store and one object inside huts, the wall mix, roof block and style
     * (cone, dome or flat), stilt height, fence, ground mix, the four thorn-fence pieces, the wood of seats, and the
     * open ground outside the clearing.
     */
    public record Biome(String name, String mat, String store, String extra, Mix wall, String roof, String style, int stilts,
                        String fence, Mix ground, String[] thorn, String wood, String path, String ring) {}

    public static final Biome PLAINS = new Biome("plains", "brown", "hay_block", "composter", mix("oak_log", 3, "stripped_oak_log", 2),
            "hay_block", "cone", 0, "oak_fence", mix("grass_block", 5, "coarse_dirt", 3, "dirt_path", 1),
            new String[]{"oak_fence", "oak_leaves[persistent=true]", "dead_bush", "oak_fence"}, "oak_log", "dirt_path", "coarse_dirt");
    public static final Biome TAIGA = new Biome("taiga", "brown", "hay_block", "composter", mix("spruce_log", 3, "stripped_spruce_log", 2),
            "hay_block", "cone", 0, "spruce_fence", mix("podzol", 4, "coarse_dirt", 3, "dirt_path", 1),
            new String[]{"spruce_fence", "spruce_leaves[persistent=true]", "sweet_berry_bush[age=1]", "spruce_fence"}, "spruce_log", "dirt_path", "coarse_dirt");
    public static final Biome DESERT = new Biome("desert", "red", "barrel[facing=up]", "cauldron", mix("packed_mud", 3, "mud_bricks", 2),
            "mud_brick_slab[type=bottom]", "flat", 0, "acacia_fence", mix("sand", 7, "red_sand", 1, "smooth_sandstone", 1),
            new String[]{"dead_bush", "acacia_fence", "sandstone_wall", "dead_bush"}, "acacia_log", "smooth_sandstone", "coarse_dirt");
    public static final Biome SAVANNA = new Biome("savanna", "brown", "barrel[facing=up]", "cauldron", mix("packed_mud", 3, "stripped_acacia_log", 2),
            "hay_block", "cone", 0, "acacia_fence", mix("coarse_dirt", 4, "grass_block", 3, "red_sand", 1),
            new String[]{"acacia_fence", "acacia_leaves[persistent=true]", "dead_bush", "acacia_fence"}, "acacia_log", "dirt_path", "coarse_dirt");
    public static final Biome SNOW = new Biome("snow", "white", "barrel[facing=up]", "campfire", mix("snow_block", 4, "packed_ice", 1),
            "snow_block", "dome", 0, "spruce_fence", mix("snow_block", 7, "packed_ice", 1),
            new String[]{"spruce_fence", "snow_block", "spruce_leaves[persistent=true]", "spruce_fence"}, "spruce_log", "packed_ice", "gravel");
    public static final Biome SWAMP = new Biome("swamp", "green", "barrel[facing=up]", "mangrove_roots", mix("mangrove_planks", 3, "mangrove_log", 2),
            "moss_block", "cone", 2, "mangrove_fence", mix("mud", 4, "grass_block", 2, "water", 2, "moss_block", 1),
            new String[]{"mangrove_roots", "mangrove_fence", "mangrove_leaves[persistent=true]", "mangrove_roots"}, "mangrove_log", "dirt_path", "coarse_dirt");
    public static final Biome JUNGLE = new Biome("jungle", "lime", "melon", "bamboo_mosaic_slab[type=bottom]", mix("bamboo_block", 4, "bamboo_planks", 1),
            "jungle_leaves[persistent=true]", "cone", 0, "bamboo_fence", mix("podzol", 3, "moss_block", 2, "grass_block", 3),
            new String[]{"bamboo_fence", "jungle_leaves[persistent=true]", "bamboo_fence", "bamboo_fence"}, "jungle_log", "dirt_path", "coarse_dirt");

    public static final List<Biome> ALL = List.of(PLAINS, TAIGA, DESERT, SAVANNA, SNOW, SWAMP, JUNGLE);

    /**
     * A kit made of some other world's blocks (a planet's people build of their own ground and plants): walls of two
     * blocks, a roof, a fence for posts and racks, ground of two blocks, a plant for the thorn ring, seats, the path and
     * the fire ring. Ids may leave out {@code minecraft:}.
     */
    public static Biome kit(String name, String wall, String wallAlt, String roof, String fence, String ground, String groundAlt,
                            String plant, String wood, String path, String ring) {
        return new Biome(name, "brown", "barrel[facing=up]", "composter", mix(wall, 3, wallAlt, 2), roof, "cone", 0, fence,
                mix(ground, 5, groundAlt, 2), new String[]{fence, roof, plant, fence}, wood, path, ring);
    }

    // The five Nether kits (Nether integration design, "The five hut kits"): the same layout, only the materials
    // change, and nothing in them burns. Mats and the colour go on terracotta, never wool or carpet.
    public static final Biome NETHER_WASTES = new Biome("nether_wastes", "brown", "barrel[facing=up]", "cauldron",
            mix("netherrack", 4, "bone_block", 1), "brown_mushroom_block", "cone", 0, "nether_brick_fence",
            mix("netherrack", 5, "gravel", 2, "soul_soil", 1),
            new String[]{"nether_brick_fence", "bone_block", "brown_mushroom_block", "nether_brick_fence"}, "bone_block", "gravel", "blackstone");
    public static final Biome CRIMSON = new Biome("crimson_forest", "red", "barrel[facing=up]", "cauldron",
            mix("crimson_stem", 3, "stripped_crimson_stem", 2), "nether_wart_block", "cone", 0, "crimson_fence",
            mix("crimson_nylium", 5, "netherrack", 2),
            new String[]{"crimson_fence", "nether_wart_block", "crimson_roots", "crimson_fence"}, "crimson_stem", "netherrack", "blackstone");
    public static final Biome WARPED = new Biome("warped_forest", "cyan", "barrel[facing=up]", "cauldron",
            mix("warped_stem", 3, "stripped_warped_stem", 2), "warped_wart_block", "cone", 0, "warped_fence",
            mix("warped_nylium", 7, "netherrack", 1),
            new String[]{"warped_fence", "warped_wart_block", "warped_roots", "warped_fence"}, "warped_stem", "netherrack", "blackstone");
    public static final Biome SOUL = new Biome("soul_sand_valley", "white", "barrel[facing=up]", "cauldron",
            mix("bone_block", 2, "soul_soil", 3), "bone_block", "ribs", 0, "bone_block",
            mix("soul_soil", 1),
            new String[]{"bone_block", "soul_soil", "bone_block", "soul_soil"}, "bone_block", "soul_soil", "blackstone");
    public static final Biome BASALT = new Biome("basalt_deltas", "black", "barrel[facing=up]", "cauldron",
            mix("basalt[axis=y]", 2, "blackstone", 3), "blackstone_slab[type=bottom]", "flat", 0, "blackstone_wall",
            mix("blackstone", 4, "gravel", 2),
            new String[]{"basalt[axis=y]", "blackstone_wall", "blackstone_wall", "basalt[axis=y]"}, "polished_basalt[axis=y]", "gravel", "blackstone");

    /**
     * What a Nether kit puts where an Overworld camp has something that burns or needs grass: hay bales, flowers and
     * their soil, the camp's lights, and its fire.
     */
    public record NetherKit(Biome kit, String bale, String plant, String soil, String light, String fire) {}

    public static final List<NetherKit> NETHER = List.of(
            new NetherKit(NETHER_WASTES, "bone_block", "crimson_roots", "soul_soil", null, "campfire[lit=true]"),
            new NetherKit(CRIMSON, "nether_wart_block", "crimson_roots", "crimson_nylium", "shroomlight", "campfire[lit=true]"),
            new NetherKit(WARPED, "warped_wart_block", "warped_roots", "warped_nylium", "shroomlight", "campfire[lit=true]"),
            new NetherKit(SOUL, "bone_block", "warped_roots", "soul_soil", "soul_torch", "soul_campfire[lit=true]"),
            new NetherKit(BASALT, "polished_blackstone", "polished_basalt[axis=y]", null, null, "campfire[lit=true]"));

    /** The Nether kit for {@code b}, or null for an Overworld kit. */
    public static NetherKit netherKit(Biome b) {
        for (NetherKit k : NETHER) if (k.kit().name().equals(b.name())) return k; // by name: a kind's huts are a changed copy
        return null;
    }

    /** The kit for a biome id ("minecraft:snowy_taiga"); anything unknown builds like the plains. */
    public static Biome biome(String biomeId) {
        String b = biomeId == null ? "" : biomeId.toLowerCase(Locale.ROOT);
        int colon = b.indexOf(':');
        if (colon >= 0) b = b.substring(colon + 1);
        for (NetherKit k : NETHER) if (b.equals(k.kit().name())) return k.kit();
        if (b.contains("snow") || b.contains("frozen") || b.contains("ice") || b.contains("jagged") || b.contains("peaks")
                || b.contains("grove") && !b.contains("mangrove")) return SNOW;
        if (b.contains("swamp") || b.contains("mangrove")) return SWAMP;
        if (b.contains("jungle") || b.contains("bamboo")) return JUNGLE;
        if (b.contains("desert") || b.contains("badlands") || b.contains("beach")) return DESERT;
        if (b.contains("savanna")) return SAVANNA;
        if (b.contains("taiga")) return TAIGA;
        return PLAINS;
    }

    // ---- the plan ---------------------------------------------------------------------------------------------

    /** The spec's position hash (parts.py {@code H}): 0 to 1, fixed for a position. */
    public static double h(int x, int y, int z, int s) {
        long n = ((long) x * 374761393L + (long) y * 668265263L + (long) z * 2147483647L + (long) s * 144665L) & 0xffffffffL;
        n = ((n ^ (n >>> 13)) * 1274126177L) & 0xffffffffL;
        return ((n ^ (n >>> 16)) & 0xffff) / 65536.0;
    }

    public record Pos(int x, int y, int z) {}

    /** A piece of a build, front toward +z (south), as the spec's renders stamp them. */
    static final class Piece {
        final int w, d;
        final Map<Pos, String> b = new LinkedHashMap<>();

        Piece(int w, int d) { this.w = w; this.d = d; }

        void set(int x, int y, int z, String s) {
            if (s == null) return;
            b.remove(new Pos(x, y, z));
            b.put(new Pos(x, y, z), s);
        }

        String get(int x, int y, int z) { return b.get(new Pos(x, y, z)); }

        /** Stamps {@code o} at an offset, turned {@code k} quarter turns (1 = front to the west). */
        void put(Piece o, int x0, int y0, int z0, int k) {
            for (var e : o.b.entrySet()) {
                int x = e.getKey().x(), z = e.getKey().z(), ww = o.w, dd = o.d;
                for (int i = 0; i < Math.floorMod(k, 4); i++) {
                    int nx = (dd - 1) - z;
                    z = x;
                    x = nx;
                    int t = ww; ww = dd; dd = t;
                }
                set(x0 + x, y0 + e.getKey().y(), z0 + z, turn(e.getValue(), k));
            }
        }
    }

    /** Turns a block's facing and axis {@code k} quarter turns, the way the pieces turn (south becomes west). */
    public static String turn(String state, int k) {
        k = Math.floorMod(k, 4);
        if (k == 0 || !state.contains("[")) return state;
        for (int i = 0; i < k; i++) {
            state = state.replace("facing=east", "facing=#S").replace("facing=south", "facing=#W")
                    .replace("facing=west", "facing=#N").replace("facing=north", "facing=#E")
                    .replace("#S", "south").replace("#W", "west").replace("#N", "north").replace("#E", "east");
            state = state.replace("axis=x", "axis=#Z").replace("axis=z", "axis=x").replace("#Z", "z");
        }
        return state;
    }

    static boolean inDisc(int x, int z, int r) {
        return x * x + z * z <= r * r + 1;
    }

    static Piece hut(Biome b, int r, String hi, boolean chief, int seed) {
        Piece p = new Piece(2 * r + 1, 2 * r + 1);
        int s = b.stilts(), h = (chief ? 3 : 2) * (b.name().equals(WARPED.name()) ? 2 : 1); // warped: twice the height
        for (int x = -r - 1; x <= r + 1; x++)
            for (int z = -r - 1; z <= r + 1; z++) {
                if (!inDisc(x, z, r)) continue;
                boolean edge = !inDisc(x + 1, z, r) || !inDisc(x - 1, z, r) || !inDisc(x, z + 1, r) || !inDisc(x, z - 1, r);
                int X = x + r, Z = z + r;
                if (s > 0) {
                    p.set(X, s, Z, KindCamp.planks(b));
                    if (edge && (Math.abs(x) == r || Math.abs(z) == r) && (x == 0 || z == 0 || Math.abs(x) == Math.abs(z)))
                        for (int y = 1; y < s; y++) p.set(X, y, Z, b.wood());
                }
                if (edge)
                    for (int y = 1; y <= h; y++) p.set(X, s + y, Z, chief && y == h ? hi + "_terracotta" : b.wall().at(X + seed, y, Z));
            }
        p.set(r, s + 1, 2 * r, "air");
        p.set(r, s + 2, 2 * r, chief ? "air" : hi + "_wool");
        if (chief) {
            p.set(r, s + 3, 2 * r, hi + "_wool");
            p.set(r - 1, s + 2, 2 * r + 1, hi + "_wall_banner[facing=south]");
            p.set(r + 1, s + 2, 2 * r + 1, hi + "_wall_banner[facing=south]");
        }
        for (int y = 1; y <= s; y++) p.set(r, y, 2 * r + 1, "ladder[facing=south]");
        p.set(r, s + 1, r, hi + "_carpet");
        p.set(r - 1, s + 1, r, b.mat() + "_carpet");
        p.set(r + 1, s + 1, r - 1, b.mat() + "_carpet");
        p.set(r, s + 1, 1, b.store());
        p.set(2 * r - 1, s + 1, r, b.extra());
        p.set(r - 1, s + 1, 1, chief ? "bone_block" : "air");
        if (chief) { // a raised seat in the colour, the stores, a trophy
            p.set(r, s + 1, 1, "hay_block");
            p.set(r, s + 2, 1, hi + "_carpet");
            p.set(r + 1, s + 1, 1, "barrel[facing=up]");
            p.set(1, s + 1, r, "barrel[facing=up]");
            p.set(1, s + 1, r + 1, b.mat() + "_carpet");
            p.set(r, s + 1, r + 1, b.mat() + "_carpet");
        }
        int top = s + h + 1;
        switch (b.style()) {
            case "cone" -> {
                int i = 0;
                while (r + 1 - i >= 0) {
                    int rr = r + 1 - i;
                    if (rr > 0) {
                        for (int x = -rr - 1; x <= rr + 1; x++)
                            for (int z = -rr - 1; z <= rr + 1; z++) if (inDisc(x, z, rr)) p.set(x + r, top + i, z + r, b.roof());
                    } else p.set(r, top + i, r, b.roof());
                    i++;
                }
                p.set(r, top + i, r, chief ? hi + "_wool" : b.fence());
            }
            case "dome" -> {
                for (int x = -r - 1; x <= r + 1; x++)
                    for (int z = -r - 1; z <= r + 1; z++) {
                        if (inDisc(x, z, r)) p.set(x + r, top, z + r, b.roof());
                        if (inDisc(x, z, r - 1)) p.set(x + r, top + 1, z + r, b.roof());
                    }
                if (chief) p.set(r, top + 2, r, hi + "_wool");
            }
            case "ribs" -> { // open bone arches over the hut, like a ribcage
                for (int z = -r; z <= r; z += 2)
                    for (int x = -r; x <= r; x++) {
                        if (!inDisc(x, z, r)) continue;
                        p.set(x + r, top + r - Math.abs(x), z + r, b.roof());
                        for (int y = top; y < top + r - Math.abs(x); y++) if (Math.abs(x) == r || !inDisc(x + 1, z, r) || !inDisc(x - 1, z, r)) p.set(x + r, y, z + r, b.roof());
                    }
                for (int z = -r; z <= r; z++) p.set(r, top + r, z + r, b.roof()); // the spine
                if (chief) p.set(r, top + r + 1, r, hi + "_wool");
            }
            default -> {
                for (int x = -r - 1; x <= r + 1; x++)
                    for (int z = -r - 1; z <= r + 1; z++) {
                        if (!inDisc(x, z, r)) continue;
                        boolean edge = !inDisc(x + 1, z, r) || !inDisc(x - 1, z, r) || !inDisc(x, z + 1, r) || !inDisc(x, z - 1, r);
                        p.set(x + r, top, z + r, edge && Math.floorMod(x + z, 2) == 0 ? b.wall().at(x, 9, z) : b.roof());
                    }
                p.set(r, top, r, hi + "_carpet");
                if (chief) p.set(r + 1, top, r, "hay_block");
            }
        }
        return p;
    }

    /**
     * The camp's blocks relative to its fire, unturned: ground (y 0) only inside the clearing, everything outside the
     * fence ring left to the world. Ids carry their namespace.
     */
    public static Map<Pos, String> camp(Biome b, String hi, int seed, Mood mood) {
        Piece p = new Piece(0, 0);
        boolean wet = b == SWAMP;
        for (int x = -REACH; x <= REACH; x++)
            for (int z = -REACH; z <= REACH; z++) {
                double d = Math.hypot(x, z) + (h(x, 1, z, 0) - .5) * 1.5;
                if (d <= RADIUS + 0.2) {
                    String g = b.ground().at(x, 0, z);
                    if (g.equals("water") && (d < 6 || Math.abs(x) < 2)) g = "mud";
                    p.set(x, 0, z, g);
                }
                long rr = (long) Math.rint(Math.hypot(x, z));
                if (rr == 12 && !(Math.abs(x) <= 1 && z > 0)) {
                    String t = b.thorn()[(int) (h(x, 3, z, 0) * 4)];
                    p.set(x, 1, z, t);
                    if (t.endsWith("_fence") && h(x, 4, z, 0) < .5) p.set(x, 2, z, t);
                }
            }
        // a worn path from the gap to the fire
        for (int z = 3; z < 17 && z <= REACH; z++) {
            int x = (int) Math.rint(Math.sin(z * .6) * 1.2);
            p.set(x, 0, z, b.path());
        }
        // the gap: two posts with bone on top and the colour
        for (int sx = -2; sx <= 2; sx += 4) {
            for (int y = 1; y <= 4; y++) p.set(sx, y, 12, b.fence());
            p.set(sx, 5, 12, "bone_block");
            p.set(sx, 4, 13, hi + "_wall_banner[facing=south]");
        }
        fire(p, b);
        for (int[] s : new int[][]{{-4, 1}, {4, -1}, {3, 3}}) p.set(s[0], 1, s[1], b.wood());
        // huts in a ring, each turned to the fire
        int[][] spots = {{0, -8, 3, 1}, {-8, -3, 2, 0}, {8, -4, 2, 0}, {-7, 5, 2, 0}, {7, 5, 2, 0}};
        for (int i = 0; i < spots.length; i++) {
            boolean chief = spots[i][3] == 1;
            int r = b == WARPED ? Math.max(1, spots[i][2] - 1) : spots[i][2]; // warped huts: tall and narrow
            int x = spots[i][0] + (int) (h(i, seed, 1, 0) * 2), z = spots[i][1] + (int) (h(i, seed, 2, 0) * 2) - (chief ? 1 : 0);
            int k = Math.abs(x) > Math.abs(z) ? (x > 0 ? 1 : 3) : (z < 0 ? 0 : 2);
            p.put(hut(b, r, hi, chief, i), x - r, 0, z - r, k);
        }
        totem(p, hi); // after the huts, so the chief's door banners never stand on it
        // the work of living: a drying rack, stores, a food pile
        for (int x = 3; x <= 5; x++) {
            p.set(x, 1, 9, b.fence());
            p.set(x, 2, 9, (x == 4 ? hi : "brown") + "_carpet");
        }
        p.set(-4, 1, 9, "barrel[facing=up]");
        p.set(-3, 1, 9, b == SNOW ? "barrel[facing=up]" : "hay_block");
        p.set(-4, 2, 9, "bone_block");
        p.set(-5, 1, 8, "composter");
        p.set(-3, 1, -1, "barrel[facing=up]");
        p.set(-3, 2, -1, hi + "_carpet");
        switch (mood) {
            case PROUD -> {
                for (int[] s : new int[][]{{-11, 5}, {-8, 9}, {8, 9}, {11, 5}, {-12, -2}, {12, -2}, {-9, -8}, {9, -8}}) {
                    p.set(s[0], 1, s[1], b.fence());
                    p.set(s[0], 2, s[1], b.fence());
                    p.set(s[0], 3, s[1], "bone_block");
                }
                for (int[] s : new int[][]{{-2, 6}, {2, 6}, {0, 7}}) { // training dummies
                    p.set(s[0], 1, s[1], b.fence());
                    p.set(s[0], 2, s[1], "hay_block");
                    p.set(s[0], 3, s[1], "carved_pumpkin[facing=south]");
                }
                p.set(5, 1, -1, "bone_block");
                p.set(5, 2, -1, "bone_block");
                p.set(6, 1, -1, "bone_block");
            }
            case CAUTIOUS -> {
                int[][] stones = {{-3, 3}, {3, -3}, {-4, -2}, {5, 1}, {2, 5}, {-1, 5}};
                for (int i = 0; i < stones.length; i++) p.set(stones[i][0], 1, stones[i][1], (i % 2 == 1 ? hi : "white") + "_terracotta");
                for (int[] s : new int[][]{{-2, 3}, {2, -3}, {3, 2}}) { // the drum circle
                    p.set(s[0], 1, s[1], "barrel[facing=up]");
                    p.set(s[0], 2, s[1], hi + "_carpet");
                }
                String[] flowers = {"poppy", "dandelion", "cornflower", "oxeye_daisy"};
                for (int x = -6; x < -2; x++)
                    for (int z = 9; z <= 10; z++) if (p.get(x, 1, z) == null) p.set(x, 1, z, flowers[Math.floorMod(x + z, 4)]);
            }
            case CURIOUS -> {
                p.set(3, 1, 13, "primordia:barter_stump");
                p.set(4, 1, 13, "barrel[facing=up]");
                p.set(4, 2, 13, hi + "_carpet");
                p.set(5, 1, 14, "hay_block");
                p.set(-3, 1, 13, "barrel[facing=up]");
                p.set(-4, 1, 13, "barrel[facing=up]");
                p.set(-4, 2, 13, "barrel[facing=up]");
                for (int x = -6; x <= -4; x++) {
                    p.set(x, 1, 6, b.fence());
                    p.set(x, 2, 6, (x == -5 ? "white" : hi) + "_carpet");
                }
                for (int[] s : new int[][]{{5, 6}, {6, 6}, {5, 7}, {-2, -2}}) p.set(s[0], 1, s[1], Math.floorMod(s[0] + s[1], 2) == 1 ? "barrel[facing=up]" : "hay_block");
                p.set(5, 2, 6, "melon");
            }
            default -> { }
        }
        return finished(p, b, hi);
    }

    /** A camp of a people of the sea floor or of the caves (docs/low-tribes.md), in the colour {@code hi}. */
    public static Map<Pos, String> low(dev.primordia.core.dwell.Dwelling home, String hi, int seed, RivalKind kind) {
        return named(home == dev.primordia.core.dwell.Dwelling.WATER ? LowCamp.sea(kind, hi, seed) : LowCamp.cave(kind, hi, seed));
    }

    /** The Meeting Stones of such a people, round their middle on the ground. */
    public static Map<Pos, String> stones(dev.primordia.core.dwell.Dwelling home, String hi) {
        return named(LowCamp.stones(home == dev.primordia.core.dwell.Dwelling.WATER, hi));
    }

    private static Map<Pos, String> named(Piece p) {
        Map<Pos, String> out = new LinkedHashMap<>();
        for (var e : p.b.entrySet()) out.put(e.getKey(), e.getValue().contains(":") ? e.getValue() : "minecraft:" + e.getValue());
        return out;
    }

    /** One of a tribe's five rivals' camps: {@link KindCamp}. */
    public static Map<Pos, String> camp(Biome b, String hi, int seed, Mood mood, RivalKind kind) {
        return finished(KindCamp.camp(b, hi, seed, mood, kind), b, hi);
    }

    /** The fire in its ring of slabs. */
    static void fire(Piece p, Biome b) {
        for (int x = -3; x <= 3; x++)
            for (int z = -3; z <= 3; z++) {
                if (!inDisc(x, z, 2)) continue;
                if (x * x + z * z >= 4) p.set(x, 1, z, Math.floorMod(x + z, 2) == 1 ? "cobblestone_slab[type=bottom]" : "mossy_cobblestone_slab[type=bottom]");
                p.set(x, 0, z, b.ring());
            }
        p.set(0, 1, 0, "campfire[lit=true]");
    }

    /** The Totem behind the fire: banded in the colour, a bone cap. */
    static void totem(Piece p, String hi) {
        p.set(0, 1, -4, hi + "_terracotta");
        p.set(0, 2, -4, TOTEM_LOWER);
        p.set(0, 3, -4, TOTEM_UPPER);
        p.set(0, 4, -4, hi + "_terracotta");
        p.set(0, 5, -4, "bone_block");
        p.set(-1, 3, -4, hi + "_wool");
        p.set(1, 3, -4, hi + "_wool");
    }

    private static Map<Pos, String> finished(Piece p, Biome b, String hi) {
        NetherKit nk = netherKit(b);
        if (nk != null) netherSafe(p, nk, hi);
        Map<Pos, String> out = new HashMap<>();
        for (var e : p.b.entrySet()) out.put(e.getKey(), e.getValue().contains(":") ? e.getValue() : "minecraft:" + e.getValue());
        return out;
    }

    /** Blocks no Nether camp has: anything that burns, needs grass, or slows (soul sand). */
    public static boolean burnsOrOverworld(String block) {
        String b = block.substring(block.indexOf(':') + 1);
        return b.contains("wool") || b.contains("carpet") || b.contains("hay_block") || b.contains("planks") || b.contains("leaves")
                || b.contains("composter") || b.endsWith("_bed") || b.startsWith("oak_") || b.startsWith("spruce_")
                || b.startsWith("acacia_") || b.startsWith("mangrove_") || b.startsWith("bamboo") || b.startsWith("jungle_")
                || b.equals("dead_bush") || b.equals("poppy") || b.equals("dandelion") || b.equals("cornflower")
                || b.equals("oxeye_daisy") || b.startsWith("sweet_berry") || b.startsWith("soul_sand") || b.startsWith("grass_block")
                || b.equals("dirt") || b.startsWith("cobblestone") || b.startsWith("mossy_cobblestone");
    }

    /**
     * Makes a camp Nether-safe (design, "Three rules apply to every Nether kit"): wool becomes the colour's
     * terracotta, carpets become terracotta mats set into the floor, hay becomes the kit's bale, flowers its roots on
     * their soil, the fire ring blackstone, and the kit's own fire and lights go in.
     */
    static void netherSafe(Piece p, NetherKit k, String hi) {
        Map<Pos, String> changes = new LinkedHashMap<>();
        for (var e : p.b.entrySet()) {
            Pos at = e.getKey();
            String s = e.getValue();
            if (s.endsWith("_wool")) changes.put(at, s.substring(0, s.length() - "_wool".length()) + "_terracotta");
            else if (s.endsWith("_carpet")) {
                String mat = s.substring(0, s.length() - "_carpet".length()) + "_terracotta";
                if (at.y() == 1) { // a sleeping mat: set into the floor, so nobody trips on it
                    changes.put(at, "air");
                    changes.put(new Pos(at.x(), 0, at.z()), mat);
                } else changes.put(at, mat);
            } else if (s.equals("hay_block")) changes.put(at, k.bale());
            else if (s.equals("composter")) changes.put(at, "cauldron");
            else if (s.equals("poppy") || s.equals("dandelion") || s.equals("cornflower") || s.equals("oxeye_daisy")
                    || s.equals("dead_bush") || s.startsWith("sweet_berry")) {
                changes.put(at, k.plant());
                if (k.soil() != null) changes.put(new Pos(at.x(), at.y() - 1, at.z()), k.soil());
            } else if (s.startsWith("cobblestone_slab")) changes.put(at, "blackstone_slab[type=bottom]");
            else if (s.startsWith("mossy_cobblestone_slab")) changes.put(at, "polished_blackstone_brick_slab[type=bottom]");
            else if (s.startsWith("campfire") || s.startsWith("primordia:firepit") && k.fire().startsWith("soul")) changes.put(at, k.fire());
        }
        // Roots need their soil under them: any root the kit's thorn fence planted gets it too.
        for (var e : p.b.entrySet())
            if (e.getValue().endsWith("_roots") && k.soil() != null && e.getKey().y() == 1)
                changes.putIfAbsent(new Pos(e.getKey().x(), 0, e.getKey().z()), e.getValue().startsWith("crimson") ? "crimson_nylium"
                        : e.getValue().startsWith("warped") ? "warped_nylium" : k.soil());
        for (var e : changes.entrySet()) p.set(e.getKey().x(), e.getKey().y(), e.getKey().z(), e.getValue());
        if (k.light() != null) for (int[] l : new int[][]{{5, 2}, {-5, -2}, {-2, 7}, {2, -6}})
            if (p.get(l[0], 1, l[1]) == null) p.set(l[0], 1, l[1], k.light());
    }

    /** The gap in every camp's fence, where an angry camp hangs its gate. */
    public static final List<Pos> GAP = List.of(new Pos(-1, 1, 12), new Pos(0, 1, 12), new Pos(1, 1, 12));
    /** The flag on the gap's east post, which a friendly camp changes for its guest's. */
    public static final Pos GUEST_FLAG = new Pos(2, 4, 13);

    /** The gate this land's camps shut, turned as the gap is. */
    public static String gate(Biome b) {
        return "minecraft:" + (b.fence().endsWith("_fence") && !b.fence().startsWith("nether_brick") ? b.fence() + "_gate" : "crimson_fence_gate") + "[facing=south,open=false]";
    }

    /** One place of a plan turned {@code k} quarter turns round its fire. */
    public static Pos turned(Pos p, int k) {
        int x = p.x(), z = p.z();
        for (int i = 0; i < Math.floorMod(k, 4); i++) {
            int nx = -z;
            z = x;
            x = nx;
        }
        return new Pos(x, p.y(), z);
    }

    /** Turns a camp plan {@code k} quarter turns round its fire (south to west, like the pieces). */
    public static Map<Pos, String> turned(Map<Pos, String> plan, int k) {
        Map<Pos, String> out = new HashMap<>();
        for (var e : plan.entrySet()) {
            int x = e.getKey().x(), z = e.getKey().z();
            for (int i = 0; i < Math.floorMod(k, 4); i++) {
                int nx = -z;
                z = x;
                x = nx;
            }
            out.put(new Pos(x, e.getKey().y(), z), turn(e.getValue(), k));
        }
        return out;
    }

    /** The Totem's spot after turning the plan {@code k} quarter turns. */
    public static Pos totem(int k) {
        int x = TOTEM[0], z = TOTEM[2];
        for (int i = 0; i < Math.floorMod(k, 4); i++) {
            int nx = -z;
            z = x;
            x = nx;
        }
        return new Pos(x, TOTEM[1], z);
    }

}
