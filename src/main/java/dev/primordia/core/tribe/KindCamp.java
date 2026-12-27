package dev.primordia.core.tribe;

import dev.primordia.core.tribe.CampPlan.Biome;
import dev.primordia.core.tribe.CampPlan.Piece;

import java.util.List;

/**
 * The five camps of a tribe's rivals, one for each {@link RivalKind} (docs/tribe-camps.md, "Five rival camps"), told apart from
 * far off by their outline: huts on stilts over a pond, a fighting ring among trophy poles, great drums, a ring of thorns with
 * a lookout, and a skull for a gate under watchfires. The land still gives the materials ({@link Biome}) and the rival its colour.
 * All keep the fire, the Totem behind it and the gap to the south where every camp has them.
 *
 * <p>They are built as the player's own camp is (docs/camp-look.md): the same square huts with stepped roofs, painted posts and
 * hide walls ({@code neoforge/tribe/HutBlocks}), made of the land, and fences that run straight with square corners.
 */
final class KindCamp {
    private KindCamp() {}

    /** The gap in the fence: three blocks wide, this far south of the fire, a post on each side. */
    static final int GATE_Z = 12, POST_X = 2;

    private static final String SKULL = "skeleton_skull[rotation=0]", SPIKE = "pointed_dripstone[vertical_direction=up,thickness=tip]";

    /** A block of the tribes' own camps in this land's materials, with any other states it has. */
    private static String own(Biome b, String id, String... states) {
        return "primordia:" + id + "[" + String.join(",", states) + (states.length == 0 ? "" : ",") + "land=" + b.name() + "]";
    }

    private static String post(Biome b) { return own(b, "hut_post"); }

    private static String rail(Biome b) { return own(b, "hut_rail"); }

    /** The land's own ground, that ground worn, and trodden bare. */
    private static String[] ground(Biome b) {
        return switch (b.name()) {
            case "taiga" -> worn("podzol", "podzol");
            case "desert" -> worn("sand", "sand");
            case "snow" -> new String[]{"snow_block", "gravel", "coarse_dirt"};
            case "swamp" -> worn("grass_block", "mud");
            case "jungle" -> worn("grass_block", "podzol");
            case "nether_wastes" -> new String[]{"netherrack", "soul_soil", "gravel"};
            case "crimson_forest" -> new String[]{"crimson_nylium", "netherrack", "gravel"};
            case "warped_forest" -> new String[]{"warped_nylium", "netherrack", "gravel"};
            case "soul_sand_valley" -> new String[]{"soul_soil", "gravel", "gravel"};
            case "basalt_deltas" -> new String[]{"blackstone", "gravel", "gravel"};
            default -> worn("grass_block", "grass");
        };
    }

    private static String[] worn(String natural, String soil) {
        return new String[]{natural, "primordia:trodden_ground[wear=2,soil=" + soil + "]", "primordia:trodden_ground[wear=3,soil=" + soil + "]"};
    }

    /** Smooth noise, 0 to 1, that changes over about four blocks. */
    static double patch(int x, int z, int seed) {
        double fx = x / 4.0, fz = z / 4.0;
        int x0 = (int) Math.floor(fx), z0 = (int) Math.floor(fz);
        double u = fx - x0, v = fz - z0;
        u = u * u * (3 - 2 * u);
        v = v * v * (3 - 2 * v);
        double a = CampPlan.h(x0, 21, z0, seed), b = CampPlan.h(x0 + 1, 21, z0, seed), c = CampPlan.h(x0, 21, z0 + 1, seed), d = CampPlan.h(x0 + 1, 21, z0 + 1, seed);
        return (a * (1 - u) + b * u) * (1 - v) + (c * (1 - u) + d * u) * v;
    }

    /** Whether the kind's rival can have a pond here: water boils away in the Nether. */
    private static boolean wet(Biome b) { return CampPlan.netherKit(b) == null; }

    static String planks(Biome b) {
        return CampPlan.netherKit(b) != null ? b.wood() : b.fence().replace("_fence", "_planks");
    }

    static Piece camp(Biome b, String hi, int seed, CampPlan.Mood trait, RivalKind kind) {
        Piece p = new Piece(0, 0);
        earth(p, b, seed);
        if (kind == RivalKind.HUNGRY && wet(b)) pond(p, b, seed);
        ring(p, b, hi, kind);
        gate(p, b, hi, kind);
        fire(p, b);
        int[][] spots = switch (kind) { // the chief's first
            case HUNGRY -> new int[][]{{0, -9}, {-9, -3}, {-8, 5}, {8, -3}};
            case PROUD -> new int[][]{{0, -9}, {-7, -7}, {7, -7}, {-9, 0}, {9, 0}};
            case MUSICAL -> new int[][]{{0, -9}, {-8, -4}, {8, -4}};
            case FRIGHTENED -> new int[][]{{0, -9}, {-7, -4}, {7, -4}, {-7, 4}, {7, 5}};
            case WARLIKE -> new int[][]{{0, -9}, {-7, -6}, {7, -6}, {-8, 2}, {8, 2}};
        };
        for (int i = 0; i < spots.length; i++) {
            int r = i == 0 ? 3 : 2, x = spots[i][0], z = spots[i][1];
            int k = Math.abs(x) > Math.abs(z) ? (x > 0 ? 1 : 3) : (z < 0 ? 0 : 2);
            Piece hut = hut(b, hi, kind, i == 0);
            for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) for (int y = 1; y <= 5; y++) if (p.get(x + dx, y, z + dz) != null) p.set(x + dx, y, z + dz, "air");
            p.put(hut, x - r, 0, z - r, k);
        }
        totem(p, b, kind);
        switch (kind) {
            case HUNGRY -> hungry(p, b, hi);
            case PROUD -> proud(p, b, hi);
            case MUSICAL -> musical(p, b, hi);
            case FRIGHTENED -> frightened(p, b, hi);
            case WARLIKE -> warlike(p, b, hi);
        }
        for (int s : new int[]{-3, 3}) thing(p, b, s, GATE_Z + 1, "camp_torch"); // light at the way in
        if (trait == CampPlan.Mood.CURIOUS) { // the trade stump, outside the gap
            p.set(4, 1, 13, "primordia:barter_stump");
            p.set(5, 1, 13, "barrel[facing=up]");
            p.set(5, 2, 13, hi + "_carpet");
        }
        return p;
    }

    // ---- huts ------------------------------------------------------------------------------------------------------

    private static final String[] WAY = {"north", "east", "south", "west"};

    /**
     * A hut of the tribes' own make, front to the south: a square of painted posts and hide walls under a roof in steps. The
     * kind gives the roof, the height, the walls and the carving over the door.
     */
    private static Piece hut(Biome b, String hi, RivalKind kind, boolean chief) {
        int r = chief ? 3 : 2, n = 2 * r, s = kind == RivalKind.HUNGRY ? 2 : 0;
        int h = (kind == RivalKind.PROUD || kind == RivalKind.MUSICAL || chief ? 3 : 2) + (b.name().equals(CampPlan.WARPED.name()) ? 1 : 0); // warped: taller
        String look = switch (kind) { case PROUD -> "hide"; case FRIGHTENED -> "moss"; case WARLIKE -> "bark"; default -> "thatch"; };
        String sign = switch (kind) { case HUNGRY -> "larder"; case PROUD -> "den"; case MUSICAL -> "drums"; case FRIGHTENED -> "watch"; case WARLIKE -> "armoury"; };
        Piece p = new Piece(n + 1, n + 1);
        if (s > 0) {
            for (int x = 0; x <= n; x++) for (int z = 0; z <= n; z++) p.set(x, s, z, own(b, "hut_floor"));
            for (int x : new int[]{0, n}) for (int z : new int[]{0, n}) pillar(p, x, z, 1, s, post(b));
            pillar(p, r, n, 1, s - 1, post(b)); // what the ladder leans on
            for (int y = 1; y <= s; y++) p.set(r, y, n + 1, "ladder[facing=south]");
        }
        for (int i = 0; i <= n; i++)
            for (int side = 0; side < 4; side++) {
                int x = side == 0 || side == 2 ? i : side == 1 ? n : 0, z = side == 1 || side == 3 ? i : side == 2 ? n : 0;
                if (i == 0 || i == n) {
                    pillar(p, x, z, s + 1, s + h, post(b));
                    continue;
                }
                for (int y = 1; y <= h; y++) {
                    if (side == 2 && i == r && y <= 2) continue; // the door
                    String w = wall(b, kind, side, i, y, h);
                    if (w != null) p.set(x, s + y, z, w);
                }
            }
        // The roof: a step in for each step up, and the end of the pole that holds it.
        for (int in = 0; in <= r; in++) {
            int y = s + h + 1 + in, a = in, e = n - in;
            if (a == e - 2 || a == e) p.set(r, y, r, own(b, "hut_peak", "look=" + look));
            if (a >= e) break;
            for (int i = a + 1; i < e; i++) {
                p.set(i, y, a, own(b, "hut_roof", "facing=north", "look=" + look));
                p.set(e, y, i, own(b, "hut_roof", "facing=east", "look=" + look));
                p.set(i, y, e, own(b, "hut_roof", "facing=south", "look=" + look));
                p.set(a, y, i, own(b, "hut_roof", "facing=west", "look=" + look));
            }
            int[][] corners = {{e, a}, {e, e}, {a, e}, {a, a}};
            for (int c = 0; c < 4; c++) p.set(corners[c][0], y, corners[c][1], own(b, "hut_roof_corner", "facing=" + WAY[c], "look=" + look));
            if (a == e - 2) break;
        }
        p.set(r, s + h + 1, n, own(b, "hut_emblem", "facing=south", "kind=" + sign));
        // Mats and stores within.
        p.set(r, s + 1, r, hi + "_carpet");
        p.set(r - 1, s + 1, r, b.mat() + "_carpet");
        p.set(r + 1, s + 1, r - 1, b.mat() + "_carpet");
        p.set(r, s + 1, 1, b.store());
        p.set(n - 1, s + 1, r, b.extra());
        if (chief) { // a raised seat in the colour, the stores, a trophy, and banners by the door
            p.set(r, s + 1, 1, "hay_block");
            p.set(r, s + 2, 1, hi + "_carpet");
            p.set(r - 1, s + 1, 1, "bone_block");
            p.set(r + 1, s + 1, 1, "barrel[facing=up]");
            p.set(1, s + 1, r, "barrel[facing=up]");
            for (int side : new int[]{-1, 1}) p.set(r + side, s + 2, n + 1, hi + "_wall_banner[facing=south]");
        }
        return p;
    }

    /** What one place of a hut's wall is made of: side 0 is its back and 2 its front, y 1 the lowest row. Null leaves it open. */
    private static String wall(Biome b, RivalKind kind, int side, int i, int y, int h) {
        String facing = "facing=" + WAY[side];
        return switch (kind) {
            case HUNGRY -> side == 2 ? y == h ? own(b, "hut_hanging", facing, "look=2") : rail(b) : own(b, "hut_wall", facing, "look=2"); // bare hides, and nothing on the hooks but bones
            case PROUD -> own(b, "hut_wall", facing, "look=" + (y == 1 || y == 3 ? 1 : 0)); // painted from top to bottom
            case MUSICAL -> side == 0 ? own(b, "hut_wall", facing, "look=1") : y == h ? own(b, "hut_hanging", facing, "look=2") : y == 1 && side != 2 ? rail(b) : null; // open to every ear
            case FRIGHTENED -> own(b, "hut_wall", facing, "look=2");
            case WARLIKE -> y == 1 || side != 0 && side != 2 ? post(b) : own(b, "weapon_wall", facing, "kind=" + new String[]{"club", "axe", "spear"}[i % 3], "made=true"); // logs, hung with weapons
        };
    }

    // ---- what they share --------------------------------------------------------------------------------------------

    /** Worn earth: bare round the fire and along the way in, wearing off to the land's own ground at the fence, in patches. */
    private static void earth(Piece p, Biome b, int seed) {
        String[] g = ground(b);
        for (int x = -CampPlan.REACH; x <= CampPlan.REACH; x++)
            for (int z = -CampPlan.REACH; z <= CampPlan.REACH; z++) {
                double d = Math.hypot(x, z), n = patch(x, z, seed) - 0.5;
                if (d + n * 2 > CampPlan.RADIUS + 0.2) continue;
                double way = z > 0 ? Math.abs(x - Math.sin(z * 0.45) * 1.2) / 2.2 : 9;
                double worn = Math.max(1 - d / 11, z > 0 ? 0.75 - way * 0.35 : 0) + n * 0.55 + (CampPlan.h(x, 22, z, 0) - 0.5) * 0.12;
                p.set(x, 0, z, worn > 0.52 ? g[2] : worn > 0.2 ? g[1] : g[0]);
            }
    }

    /** The fire in its kerb, and logs to sit on round it. */
    private static void fire(Piece p, Biome b) {
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) if (Math.abs(x) + Math.abs(z) < 4) p.set(x, 0, z, ground(b)[2]);
        p.set(0, 0, 0, b.ring());
        p.set(0, 1, 0, own(b, "firepit", "lit=true", "high=false"));
        for (int s : new int[]{-1, 1}) p.set(3 * s, 1, 0, own(b, "log_seat", "facing=" + (s > 0 ? "west" : "east"), "look=0"));
        p.set(0, 1, 3, own(b, "log_seat", "facing=north", "look=1"));
    }

    /** The Totem behind the fire, on a painted post: this kind's carved head is on it. */
    private static void totem(Piece p, Biome b, RivalKind kind) {
        p.set(0, 1, -4, post(b));
        p.set(0, 2, -4, CampPlan.totem(false, kind));
        p.set(0, 3, -4, CampPlan.totem(true, kind));
        for (int y = 4; y <= 5; y++) p.set(0, y, -4, "air"); // room for its crest
        for (int s : new int[]{-1, 1}) p.set(s, 1, -4, own(b, "camp_torch"));
    }

    private static void thing(Piece p, Biome b, int x, int z, String id, String... states) {
        if (p.get(x, 1, z) == null) p.set(x, 1, z, own(b, id, states));
    }

    private interface Post { void at(int x, int z, boolean corner); }

    /** Within the fence: a square with its corners cut in square steps, so that it lies on the round clearing. */
    static boolean within(int x, int z, int less) {
        x = Math.abs(x);
        z = Math.abs(z);
        return x <= 12 - less && z <= 6 - less || x <= 9 - less && z <= 9 - less || x <= 6 - less && z <= 12 - less;
    }

    /** Each place on the fence's line outside the gap, {@code less} blocks inside it: straight runs with square corners. */
    private static void round(int less, Post post) {
        for (int x = -12; x <= 12; x++)
            for (int z = -12; z <= 12; z++) {
                if (!line(x, z, less) || Math.abs(x) <= POST_X && z > 0) continue;
                post.at(x, z, !(line(x - 1, z, less) && line(x + 1, z, less)) && !(line(x, z - 1, less) && line(x, z + 1, less)));
            }
    }

    private static boolean line(int x, int z, int less) {
        if (!within(x, z, less)) return false;
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) if (!within(x + dx, z + dz, less)) return true;
        return false;
    }

    private static void pillar(Piece p, int x, int z, int from, int to, String block) {
        for (int y = from; y <= to; y++) p.set(x, y, z, block);
    }

    private static void ring(Piece p, Biome b, String hi, RivalKind kind) {
        String log = b.wood();
        switch (kind) {
            case HUNGRY -> round(0, (x, z, corner) -> { // a poor fence, with rails gone from it
                if ("water".equals(p.get(x, 0, z)) || !corner && CampPlan.h(x, 9, z, 0) < 0.22) return;
                p.set(x, 1, z, rail(b));
                if (corner) p.set(x, 2, z, rail(b));
            });
            case PROUD -> round(0, (x, z, corner) -> { // a straight palisade with a painted post and a trophy at every corner
                pillar(p, x, z, 1, corner ? 3 : 2, corner ? post(b) : log);
                if (corner) p.set(x, 4, z, SKULL);
            });
            case MUSICAL -> round(0, (x, z, corner) -> { // painted posts, long and short as the pipes of a flute
                pillar(p, x, z, 1, corner ? 4 : 1 + Math.abs(Math.floorMod(x + z, 4) - 2), post(b));
                if (corner) p.set(x, 5, z, hi + "_carpet");
            });
            case FRIGHTENED -> {
                round(0, (x, z, corner) -> thorns(p, b, x, z, 3));
                round(1, (x, z, corner) -> { if (p.get(x, 1, z) == null) thorns(p, b, x, z, 2); });
            }
            case WARLIKE -> round(0, (x, z, corner) -> { // sharpened trunks, uneven, with bone points
                int tall = corner ? 4 : 2 + Math.floorMod(x + z, 2);
                pillar(p, x, z, 1, tall, corner ? post(b) : log);
                p.set(x, tall + 1, z, corner ? SKULL : SPIKE);
            });
        }
    }

    /** A hedge of thorns, clipped to no height in particular. */
    private static void thorns(Piece p, Biome b, int x, int z, int tall) {
        String[] t = b.thorn();
        String leaf = t[1].contains("fence") ? "mangrove_roots" : t[1];
        for (int y = 1; y <= tall; y++) p.set(x, y, z, y == 1 && Math.floorMod(x + z, 3) == 0 ? CampPlan.netherKit(b) == null ? "mangrove_roots" : b.wood() : leaf);
        if (tall > 2 && Math.floorMod(x + z, 3) == 1) p.set(x, tall + 1, z, rail(b));
    }

    private static void gate(Piece p, Biome b, String hi, RivalKind kind) {
        if (kind == RivalKind.WARLIKE) {
            skull(p, hi);
            return;
        }
        for (int s = -POST_X; s <= POST_X; s += 2 * POST_X) {
            pillar(p, s, GATE_Z, 1, 4, post(b));
            p.set(s, 5, GATE_Z, kind == RivalKind.MUSICAL ? own(b, "hut_drum", "facing=north", "look=0") : "bone_block");
            p.set(s, 4, GATE_Z + 1, hi + "_wall_banner[facing=south]");
        }
        if (kind == RivalKind.PROUD) { // a lintel, with a crown of bone
            for (int x = -3; x <= 3; x++) p.set(x, 5, GATE_Z, b.wood());
            for (int x : new int[]{-3, 0, 3}) p.set(x, 6, GATE_Z, "bone_block");
            p.set(0, 7, GATE_Z, "bone_block");
            for (int x = -1; x <= 1; x++) p.set(x, 5, GATE_Z + 1, hi + "_wall_banner[facing=south]");
        }
    }

    /** A drum as big as a hut: laced hide round the sides, a skin over the top. */
    private static void drum(Piece p, Biome b, String hi, int x0, int z0, int r, int tall) {
        for (int x = -r; x <= r; x++)
            for (int z = -r; z <= r; z++) {
                boolean rim = Math.abs(x) == r || Math.abs(z) == r, corner = Math.abs(x) == r && Math.abs(z) == r;
                for (int y = 1; y <= tall; y++) p.set(x0 + x, y, z0 + z, r > 1 && corner ? post(b) : own(b, "hut_drum", "facing=north", "look=0"));
                p.set(x0 + x, tall + 1, z0 + z, (rim ? hi : "white") + "_wool");
            }
    }

    // ---- the five --------------------------------------------------------------------------------------------------

    private static void pond(Piece p, Biome b, int seed) {
        for (int x = -12; x <= -3; x++)
            for (int z = -9; z <= 10; z++) {
                double d = Math.hypot((x + 9) / 1.05, (z - 1) / 1.35) + (patch(x + 40, z, seed) - 0.5) * 1.6;
                if (d > 6.2 || Math.hypot(x, z) > 11.4 || Math.hypot(x, z) < 4.6) continue;
                p.set(x, 0, z, "water");
                p.set(x, -1, z, b == CampPlan.SNOW ? "gravel" : "clay");
            }
    }

    private static void hungry(Piece p, Biome b, String hi) {
        // A jetty out over the pond, and a walk between the huts that stand in it.
        for (int x = -11; x <= -5; x++) if (p.get(x, 1, 1) == null) p.set(x, 1, 1, own(b, "hut_floor"));
        for (int s : new int[]{0, 2}) for (int x = -11; x <= -5; x += 3) if (p.get(x, 1, s) == null) pillar(p, x, s, 1, 2, rail(b));
        if (wet(b)) {
            for (int[] at : new int[][]{{-6, 2}, {-5, -2}, {-6, 0}, {-11, 2}}) if ("water".equals(p.get(at[0], 0, at[1])) && p.get(at[0], 1, at[1]) == null) p.set(at[0], 1, at[1], "lily_pad");
        }
        // Racks for a catch that hasn't come: one hide on three racks, and baskets with nothing in them.
        for (int k = 0; k < 3; k++) {
            int x = 4 + k * 2;
            for (int z : new int[]{4, 8}) pillar(p, x, z, 1, 3, rail(b));
            for (int z = 5; z <= 7; z++) p.set(x, 3, z, rail(b));
        }
        p.set(4, 2, 6, hi + "_wool");
        for (int x : new int[]{5, 7}) p.set(x, 1, 9, own(b, "food_basket", "facing=north", "fill=0"));
        // An old boat, keel up.
        for (int z = -10; z <= -7; z++) p.set(6, 1, z, own(b, "hut_floor"));
        for (int z = -9; z <= -8; z++) for (int x : new int[]{5, 7}) p.set(x, 1, z, slab(b));
        p.set(3, 1, -2, "barrel[facing=up]");
    }

    private static String slab(Biome b) {
        return CampPlan.netherKit(b) != null ? "blackstone_slab[type=bottom]" : planks(b).replace("_planks", "_slab") + "[type=bottom]";
    }

    private static void proud(Piece p, Biome b, String hi) {
        // The ring everyone walks through to the fire: a square of pale sand in a coloured edge, ropes, seats.
        String floor = CampPlan.netherKit(b) != null ? "bone_block" : b == CampPlan.DESERT ? "red_sand" : "smooth_sandstone";
        for (int x = -4; x <= 4; x++)
            for (int z = 4; z <= 10; z++) p.set(x, 0, z, Math.abs(x) == 4 || (z == 4 || z == 10) && Math.abs(x) > 1 || x == 0 && z == 7 ? hi + "_wool" : floor);
        for (int[] at : new int[][]{{-4, 4}, {-4, 10}, {4, 4}, {4, 10}}) {
            pillar(p, at[0], at[1], 1, 2, post(b));
            p.set(at[0], 3, at[1], SKULL);
        }
        for (int s : new int[]{-4, 4}) for (int z = 5; z <= 9; z++) p.set(s, 1, z, rail(b));
        for (int s : new int[]{-1, 1}) for (int z = 5; z <= 8; z++) { // two rows to watch from
            p.set(6 * s, 1, z, own(b, "hut_floor"));
            pillar(p, 7 * s, z, 1, 2, own(b, "hut_floor"));
        }
        // The champion's stand, by the fire.
        for (int x = 4; x <= 6; x++) p.set(x, 1, -2, "bone_block");
        p.set(5, 2, -2, hi + "_wool");
        for (int s : new int[]{-4, 4}) { // tall poles of trophies by the chief's door
            pillar(p, s, -5, 1, 6, post(b));
            p.set(s, 7, -5, "bone_block");
            p.set(s, 8, -5, SKULL);
        }
        for (int s : new int[]{-2, 2}) thing(p, b, s, 8, "training_dummy", "facing=south");
    }

    private static void musical(Piece p, Biome b, String hi) {
        drum(p, b, hi, -8, 3, 2, 2);
        drum(p, b, hi, 8, 3, 2, 2);
        drum(p, b, hi, -5, 8, 1, 1);
        drum(p, b, hi, 5, 8, 1, 1);
        p.set(-5, 1, -1, "note_block");
        p.set(5, 1, -1, "note_block");
        for (int s : new int[]{-1, 1}) { // chimes hung in a row from a bar, and pipes and a horn on their stands
            pillar(p, 4 * s, -7, 1, 4, post(b));
            pillar(p, 4 * s, -3, 1, 4, post(b));
            for (int z = -6; z <= -4; z++) {
                p.set(4 * s, 4, z, rail(b));
                p.set(4 * s, 3, z, own(b, "hut_hanging", "facing=east", "look=2"));
            }
            thing(p, b, 3 * s, 3, "hut_drum", "facing=north", "look=" + (s < 0 ? 1 : 2));
            pillar(p, 3 * s, 10, 1, 6, post(b)); // tall staves with a streamer
            p.set(3 * s, 7, 10, hi + "_wool");
            p.set(3 * s, 6, 11, hi + "_wall_banner[facing=south]");
        }
    }

    private static void frightened(Piece p, Biome b, String hi) {
        // The way in bends: a screen of thorns stands across most of it.
        for (int x = -2; x <= 0; x++) thorns(p, b, x, 9, 2);
        // A lookout, as the tribes build them, with a fire to call by.
        int lx = 3, lz = 6;
        for (int x : new int[]{-1, 1}) for (int z : new int[]{-1, 1}) pillar(p, lx + x, lz + z, 1, 6, post(b));
        for (int y = 1; y <= 6; y++) p.set(lx, y, lz, rail(b));
        for (int x = -1; x <= 1; x++)
            for (int z = -1; z <= 1; z++) {
                p.set(lx + x, 7, lz + z, own(b, "hut_floor"));
                if (x != 0 || z != 0) p.set(lx + x, 8, lz + z, rail(b));
                if (x != 0 && z != 0) p.set(lx + x, 9, lz + z, rail(b));
            }
        for (int i = 0; i < 4; i++) {
            int[] mid = {0, 1, 0, -1}, cx = {1, 1, -1, -1}, cz = {-1, 1, 1, -1};
            p.set(lx + mid[i], 10, lz - mid[(i + 1) % 4], own(b, "hut_roof", "facing=" + WAY[i], "look=moss"));
            p.set(lx + cx[i], 10, lz + cz[i], own(b, "hut_roof_corner", "facing=" + WAY[i], "look=moss"));
        }
        p.set(lx, 10, lz, own(b, "hut_peak", "look=moss"));
        p.set(lx, 8, lz, own(b, "hut_brazier", "lit=true"));
        // Where the beast broke through: the thorns are down on the east side, and propped with logs.
        for (int z = -2; z <= 2; z++) for (int x = 10; x <= 13; x++) for (int y = 1; y <= 5; y++) if (p.get(x, y, z) != null) p.set(x, y, z, "air");
        for (int z = -1; z <= 1; z++) p.set(12, 1, z, axis(b.wood(), "z"));
        p.set(12, 1, 2, rail(b));
        p.set(12, 1, -2, rail(b));
        for (int[] at : new int[][]{{-4, 1}, {-3, 7}, {4, -5}, {-4, -6}}) p.set(at[0], 1, at[1], "barrel[facing=up]"); // all they own, by the fire
        for (int z : new int[]{-1, 1}) thing(p, b, 10, z, "camp_torch");
        thing(p, b, 9, 0, "spear_stand", "facing=east");
    }

    private static String axis(String log, String axis) { return log.contains("[") || !log.endsWith("_log") && !log.endsWith("_stem") ? log : log + "[axis=" + axis + "]"; }

    /** The jaw of something huge, its teeth over whoever comes in. Its eyes are lit. */
    private static void skull(Piece p, String hi) {
        String bone = "bone_block";
        String[] face = { // from the top; the gap is under the teeth
                "..bbbbb..",
                ".bbbbbbb.",
                "bbbbbbbbb",
                "be.bbb.eb",
                "bee.b.eeb",
                ".bbb.bbb.",
                ".bbbbbbb.",
                "..b.b.b..",
        };
        for (int row = 0; row < face.length; row++)
            for (int i = 0; i < 9; i++) {
                char c = face[row].charAt(i);
                int x = i - 4, y = 11 - row;
                if (c == 'b') {
                    p.set(x, y, GATE_Z, bone);
                    if (row > 0 && row < 6) p.set(x, y, GATE_Z - 1, bone);
                } else if (c == 'e') {
                    p.set(x, y, GATE_Z - 1, "magma_block");
                    p.set(x, y, GATE_Z - 2, bone);
                } else if (row > 2 && row < 6) p.set(x, y, GATE_Z - 1, "blackstone");
            }
        for (int s = -1; s <= 1; s += 2) {
            pillar(p, POST_X * s, GATE_Z, 1, 5, bone); // the jaw's sides
            pillar(p, 3 * s, GATE_Z, 1, 3, bone);
            p.set(4 * s, 1, GATE_Z + 1, bone); // tusks, curving out
            p.set(4 * s, 2, GATE_Z + 1, bone);
            p.set(5 * s, 3, GATE_Z + 1, bone);
            p.set(5 * s, 4, GATE_Z + 1, SPIKE);
            p.set(POST_X * s, 4, GATE_Z + 1, hi + "_wall_banner[facing=south]");
        }
    }

    private static void warlike(Piece p, Biome b, String hi) {
        // Watchfires on four towers of logs.
        for (int[] at : new int[][]{{-7, 8, 6}, {7, 8, 6}, {-10, -2, 7}, {10, -2, 7}}) {
            int x = at[0], z = at[1], top = at[2];
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) for (int y = 1; y < top; y++) if (dx != 0 && dz != 0) p.set(x + dx, y, z + dz, post(b));
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                p.set(x + dx, top, z + dz, own(b, "hut_floor"));
                if (dx != 0 && dz != 0) p.set(x + dx, top + 1, z + dz, rail(b));
            }
            p.set(x, top + 1, z, own(b, "hut_brazier", "lit=true"));
        }
        // Straw foes to strike at, spears to hand, and a heap of bones by the fire.
        for (int s : new int[]{-1, 1}) {
            thing(p, b, 4 * s, 6, "training_dummy", "facing=south");
            thing(p, b, 4 * s, 4, "spear_stand", "facing=" + (s > 0 ? "west" : "east"));
            // Horns over the chief's roof.
            pillar(p, 4 * s, -5, 1, 5, "bone_block");
            p.set(5 * s, 6, -5, "bone_block");
            p.set(5 * s, 7, -5, "bone_block");
            p.set(4 * s, 8, -5, "bone_block");
        }
        for (int[] at : new int[][]{{4, 1, -2}, {5, 1, -2}, {4, 1, -1}, {4, 2, -2}, {-4, 1, -2}}) p.set(at[0], at[1], at[2], "bone_block");
    }
}
