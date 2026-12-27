package dev.primordia.core.tribe;

import dev.primordia.core.tribe.CampPlan.Biome;
import dev.primordia.core.tribe.CampPlan.Piece;

import java.util.List;

/**
 * The five camps of a tribe's rivals, one for each {@link RivalKind} (docs/tribe-camps.md, "Five rival camps"), told apart from
 * far off by their outline: huts on stilts over a pond, a fighting ring among trophy poles, great drums, a ring of thorns with
 * a lookout, and a skull for a gate under watchfires. The land still gives the materials ({@link Biome}) and the rival its colour.
 * All keep the fire, the Totem behind it and the gap to the south where every camp has them.
 */
final class KindCamp {
    private KindCamp() {}

    /** The gap in the fence: three blocks wide, this far south of the fire, a post on each side. */
    static final int GATE_Z = 12, POST_X = 2;

    private static final String SKULL = "skeleton_skull[rotation=0]", SPIKE = "pointed_dripstone[vertical_direction=up,thickness=tip]";

    /** The land's own ground, that ground worn, and trodden bare. */
    private static String[] ground(Biome b) {
        return switch (b.name()) {
            case "taiga" -> new String[]{"podzol", "coarse_dirt", "dirt_path"};
            case "desert" -> new String[]{"sand", "smooth_sandstone", "packed_mud"};
            case "snow" -> new String[]{"snow_block", "gravel", "coarse_dirt"};
            case "swamp" -> new String[]{"grass_block", "mud", "packed_mud"};
            case "jungle" -> new String[]{"moss_block", "podzol", "coarse_dirt"};
            case "nether_wastes" -> new String[]{"netherrack", "soul_soil", "gravel"};
            case "crimson_forest" -> new String[]{"crimson_nylium", "netherrack", "gravel"};
            case "warped_forest" -> new String[]{"warped_nylium", "netherrack", "gravel"};
            case "soul_sand_valley" -> new String[]{"soul_soil", "gravel", "gravel"};
            case "basalt_deltas" -> new String[]{"blackstone", "gravel", "gravel"};
            default -> new String[]{"grass_block", "coarse_dirt", "dirt_path"};
        };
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
        CampPlan.fire(p, b);
        Biome huts = huts(b, kind);
        int[][] spots = switch (kind) {
            case HUNGRY -> new int[][]{{0, -9, 3, 1}, {-9, -3, 2, 0}, {-8, 4, 2, 0}, {8, -3, 2, 0}};
            case PROUD -> new int[][]{{0, -9, 3, 1}, {-8, -5, 2, 0}, {8, -5, 2, 0}, {-9, 1, 2, 0}, {9, 1, 2, 0}};
            case MUSICAL -> new int[][]{{0, -9, 3, 1}, {-8, -4, 2, 0}, {8, -4, 2, 0}};
            case FRIGHTENED -> new int[][]{{0, -8, 3, 1}, {-7, -3, 2, 0}, {7, -3, 2, 0}, {-6, 4, 2, 0}, {7, 4, 2, 0}};
            case WARLIKE -> new int[][]{{0, -9, 3, 1}, {-7, -5, 2, 0}, {7, -5, 2, 0}, {-8, 2, 2, 0}, {8, 2, 2, 0}};
        };
        for (int i = 0; i < spots.length; i++) {
            boolean chief = spots[i][3] == 1;
            int r = b == CampPlan.WARPED ? Math.max(1, spots[i][2] - 1) : spots[i][2], x = spots[i][0], z = spots[i][1];
            int k = Math.abs(x) > Math.abs(z) ? (x > 0 ? 1 : 3) : (z < 0 ? 0 : 2);
            Piece hut = CampPlan.hut(huts, r, hi, chief, i + Math.floorMod(seed, 5));
            paint(hut, huts.roof(), hi, kind);
            p.put(hut, x - r, 0, z - r, k);
        }
        CampPlan.totem(p, hi);
        switch (kind) {
            case HUNGRY -> hungry(p, b, hi);
            case PROUD -> proud(p, b, hi);
            case MUSICAL -> musical(p, b, hi);
            case FRIGHTENED -> frightened(p, b, hi);
            case WARLIKE -> warlike(p, b, hi);
        }
        if (trait == CampPlan.Mood.CURIOUS) { // the trade stump, outside the gap
            p.set(4, 1, 13, "primordia:barter_stump");
            p.set(5, 1, 13, "barrel[facing=up]");
            p.set(5, 2, 13, hi + "_carpet");
        }
        return p;
    }

    /** The land's huts as this kind builds them: high over the water, thatched with thorn, or under dark hides. */
    private static Biome huts(Biome b, RivalKind kind) {
        boolean nether = CampPlan.netherKit(b) != null;
        return switch (kind) {
            case HUNGRY -> b.built(2, b.roof(), b.style());
            case FRIGHTENED -> nether || !b.thorn()[1].contains("leaves") ? b : b.built(0, b.thorn()[1], "dome");
            case WARLIKE -> b.style().equals("ribs") ? b : b.built(0, nether ? "blackstone" : "brown_terracotta", "cone");
            default -> b;
        };
    }

    /** The colour on a hut's roof: a hem for the proud, bands for the musical. */
    private static void paint(Piece hut, String roof, String hi, RivalKind kind) {
        if (kind != RivalKind.PROUD && kind != RivalKind.MUSICAL) return;
        int eaves = hut.b.entrySet().stream().filter(e -> e.getValue().equals(roof) && e.getKey().y() > 2).mapToInt(e -> e.getKey().y()).min().orElse(0);
        for (var e : hut.b.entrySet()) {
            int up = e.getKey().y() - eaves;
            if (!e.getValue().equals(roof) || up < 0) continue;
            if (kind == RivalKind.PROUD ? up == 0 : up % 2 == 1) e.setValue(hi + "_wool");
        }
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

    private interface Post { void at(int x, int z, int i); }

    /** Each place on the fence's circle outside the gap, in order round it. */
    private static void round(int radius, Post post) {
        int i = 0;
        for (int a = 0; a < 360 * 4; a++) {
            int x = (int) Math.round(Math.sin(Math.toRadians(a / 4.0)) * radius), z = (int) Math.round(Math.cos(Math.toRadians(a / 4.0)) * radius);
            int was = a == 0 ? 99 : (int) Math.round(Math.sin(Math.toRadians((a - 1) / 4.0)) * radius), wasZ = a == 0 ? 99 : (int) Math.round(Math.cos(Math.toRadians((a - 1) / 4.0)) * radius);
            if (x == was && z == wasZ || Math.abs(x) <= POST_X && z > 0) continue;
            post.at(x, z, i++);
        }
    }

    private static void pillar(Piece p, int x, int z, int from, int to, String block) {
        for (int y = from; y <= to; y++) p.set(x, y, z, block);
    }

    private static void ring(Piece p, Biome b, String hi, RivalKind kind) {
        String log = b.wood(), fence = b.fence();
        switch (kind) {
            case HUNGRY -> round(12, (x, z, i) -> { // thin reeds, half of them gone
                if (i % 5 == 4 || "water".equals(p.get(x, 0, z))) return;
                p.set(x, 1, z, fence);
                if (i % 3 == 0) p.set(x, 2, z, fence);
            });
            case PROUD -> round(12, (x, z, i) -> { // a straight palisade, every sixth post a trophy
                pillar(p, x, z, 1, 2, log);
                if (i % 6 == 3) {
                    pillar(p, x, z, 3, 3, log);
                    p.set(x, 4, z, SKULL);
                }
            });
            case MUSICAL -> round(12, (x, z, i) -> { // short posts with painted tops, each its own note
                int tall = 1 + (i % 4 == 0 ? 2 : i % 2);
                pillar(p, x, z, 1, tall, fence);
                p.set(x, tall + 1, z, (i % 4 == 0 ? hi : i % 2 == 0 ? "white" : "brown") + "_carpet");
            });
            case FRIGHTENED -> {
                round(12, (x, z, i) -> thorns(p, b, x, z, 3));
                round(11, (x, z, i) -> { if (p.get(x, 1, z) == null) thorns(p, b, x, z, 2); });
                round(14, (x, z, i) -> { // stakes set outward
                    if (i % 3 == 0) p.set(x, 1, z, fence);
                });
            }
            case WARLIKE -> round(12, (x, z, i) -> { // sharpened trunks, uneven, with bone points
                int tall = 2 + (int) (CampPlan.h(x, 5, z, 0) * 2.2);
                pillar(p, x, z, 1, tall, log);
                p.set(x, tall + 1, z, i % 7 == 3 ? SKULL : i % 3 == 0 ? SPIKE : fence);
            });
        }
    }

    private static void thorns(Piece p, Biome b, int x, int z, int most) {
        String[] t = b.thorn();
        String leaf = CampPlan.netherKit(b) != null || !t[1].contains("leaves") ? t[1].contains("fence") ? "mangrove_roots" : t[1] : t[1];
        int tall = most - (CampPlan.h(x, 6, z, 0) < 0.35 ? 1 : 0);
        for (int y = 1; y <= tall; y++) p.set(x, y, z, CampPlan.h(x, y, z, 7) < 0.6 ? leaf : CampPlan.netherKit(b) == null ? "mangrove_roots" : b.wood());
        if (CampPlan.h(x, 8, z, 0) < 0.6) p.set(x, tall + 1, z, b.fence());
    }

    private static void gate(Piece p, Biome b, String hi, RivalKind kind) {
        if (kind == RivalKind.WARLIKE) {
            skull(p, hi);
            return;
        }
        String post = kind == RivalKind.PROUD || kind == RivalKind.MUSICAL ? b.wood() : b.fence();
        for (int s = -POST_X; s <= POST_X; s += 2 * POST_X) {
            pillar(p, s, GATE_Z, 1, 4, post);
            p.set(s, 5, GATE_Z, kind == RivalKind.MUSICAL ? hi + "_wool" : "bone_block");
            p.set(s, 4, GATE_Z + 1, hi + "_wall_banner[facing=south]");
        }
        if (kind == RivalKind.PROUD) { // a lintel, with a crown of bone
            for (int x = -3; x <= 3; x++) p.set(x, 5, GATE_Z, b.wood());
            for (int x : new int[]{-3, 0, 3}) p.set(x, 6, GATE_Z, "bone_block");
            p.set(0, 7, GATE_Z, "bone_block");
            for (int x = -1; x <= 1; x++) p.set(x, 5, GATE_Z + 1, hi + "_wall_banner[facing=south]");
        }
    }

    /** A drum: a barrel of wood banded in the colour, a pale skin over the top. */
    private static void drum(Piece p, Biome b, String hi, int x0, int z0, int r, int tall) {
        for (int x = -r; x <= r; x++)
            for (int z = -r; z <= r; z++) {
                if (r > 1 && !CampPlan.inDisc(x, z, r)) continue;
                boolean edge = r == 1 ? x != 0 || z != 0 : !CampPlan.inDisc(x + 1, z, r) || !CampPlan.inDisc(x - 1, z, r) || !CampPlan.inDisc(x, z + 1, r) || !CampPlan.inDisc(x, z - 1, r);
                for (int y = 1; y < tall; y++) p.set(x0 + x, y, z0 + z, y == tall - 1 && tall > 2 ? hi + "_terracotta" : b.wood());
                p.set(x0 + x, tall, z0 + z, edge ? hi + "_wool" : "white_wool");
            }
    }

    // ---- the five --------------------------------------------------------------------------------------------------

    private static void pond(Piece p, Biome b, int seed) {
        for (int x = -12; x <= -3; x++)
            for (int z = -9; z <= 10; z++) {
                double d = Math.hypot((x + 9) / 1.05, (z - 1) / 1.35) + (patch(x + 40, z, seed) - 0.5) * 1.6;
                if (d > 6.2 || Math.hypot(x, z) > 12.2 || Math.hypot(x, z) < 4.6) continue;
                p.set(x, 0, z, "water");
                p.set(x, -1, z, b == CampPlan.SNOW ? "gravel" : "clay");
            }
    }

    private static void hungry(Piece p, Biome b, String hi) {
        String plank = planks(b), fence = b.fence();
        boolean wet = wet(b);
        // A jetty out over the pond, and a walk between the huts that stand in it.
        for (int x = -11; x <= -5; x++) if (p.get(x, 1, 1) == null) p.set(x, 1, 1, plank);
        for (int s : new int[]{0, 2}) for (int x = -11; x <= -5; x += 3) if (p.get(x, 1, s) == null) pillar(p, x, s, 1, 2, fence);
        if (wet) {
            for (int[] at : new int[][]{{-6, 3}, {-5, -2}, {-6, 0}, {-11, 2}}) if ("water".equals(p.get(at[0], 0, at[1])) && p.get(at[0], 1, at[1]) == null) p.set(at[0], 1, at[1], "lily_pad");
        }
        // Racks for a catch that hasn't come: one hide on three racks.
        for (int k = 0; k < 3; k++) {
            int x = 4 + k * 2;
            for (int z : new int[]{4, 8}) pillar(p, x, z, 1, 3, fence);
            for (int z = 5; z <= 7; z++) p.set(x, 3, z, fence);
        }
        p.set(4, 2, 6, hi + "_wool");
        // An old boat, keel up.
        String slab = CampPlan.netherKit(b) != null ? "blackstone_slab[type=bottom]" : plank.replace("_planks", "_slab") + "[type=bottom]";
        for (int z = -10; z <= -7; z++) p.set(6, 1, z, slab);
        for (int z = -9; z <= -8; z++) for (int x : new int[]{5, 7}) p.set(x, 1, z, slab);
        p.set(3, 1, -1, "barrel[facing=up]");
        p.set(4, 1, 1, b.wood());
    }

    private static void proud(Piece p, Biome b, String hi) {
        // The ring everyone walks through to the fire: pale sand, ropes, seats.
        String floor = CampPlan.netherKit(b) != null ? "bone_block" : b == CampPlan.DESERT ? "red_sand" : "smooth_sandstone";
        for (int x = -5; x <= 5; x++)
            for (int z = 2; z <= 11; z++) {
                double d = Math.hypot(x, z - 7);
                if (d <= 3.5) p.set(x, 0, z, floor);
                else if (d <= 4.4 && Math.abs(x) > 1) p.set(x, 0, z, hi + "_terracotta");
            }
        p.set(0, 0, 7, hi + "_terracotta");
        for (int[] at : new int[][]{{-4, 5}, {-4, 9}, {4, 5}, {4, 9}}) {
            pillar(p, at[0], at[1], 1, 3, b.wood());
            p.set(at[0], 4, at[1], hi + "_wool");
            p.set(at[0], 5, at[1], "bone_block");
        }
        for (int s : new int[]{-4, 4}) for (int z = 6; z <= 8; z++) p.set(s, 1, z, b.fence());
        for (int s : new int[]{-6, 6}) for (int z = 5; z <= 9; z++) { // two rows to watch from
            p.set(s, 1, z, b.wood());
            if (Math.hypot(s + Integer.signum(s), z) < 11) {
                p.set(s + Integer.signum(s), 1, z, b.wood());
                p.set(s + Integer.signum(s), 2, z, b.wood());
            }
        }
        // The champion's stand, by the fire.
        for (int x = 4; x <= 6; x++) p.set(x, 1, -1, "bone_block");
        p.set(5, 2, -1, hi + "_terracotta");
        for (int[] at : new int[][]{{-4, -6}, {4, -6}}) { // tall poles of trophies by the chief's door
            pillar(p, at[0], at[1], 1, 6, b.fence());
            p.set(at[0], 4, at[1], "bone_block");
            p.set(at[0], 7, at[1], "bone_block");
        }
    }

    private static void musical(Piece p, Biome b, String hi) {
        for (int x = -6; x <= 6; x++) // a dancing floor worn round the fire, edged in the colour
            for (int z = -6; z <= 6; z++) {
                int d = (int) Math.rint(Math.hypot(x, z));
                if (d == 5 && z > -4 && Math.floorMod(x + z, 2) == 0) p.set(x, 0, z, (Math.floorMod(x - z, 4) == 0 ? "white" : hi) + "_terracotta");
            }
        drum(p, b, hi, -8, 4, 2, 4);
        drum(p, b, hi, 8, 4, 2, 4);
        drum(p, b, hi, -5, 8, 1, 3);
        drum(p, b, hi, 5, 8, 1, 3);
        p.set(-6, 1, 1, "note_block");
        p.set(6, 1, 1, "note_block");
        // Chimes: bones hung in a row from a bar, each lower than the last.
        for (int s : new int[]{-1, 1}) {
            pillar(p, 4 * s, -7, 1, 5, b.fence());
            pillar(p, 4 * s, -3, 1, 5, b.fence());
            for (int z = -6; z <= -4; z++) {
                p.set(4 * s, 5, z, b.fence());
                for (int y = 4; y > 4 - (z + 7); y--) p.set(4 * s, y, z, y == 5 - (z + 7) ? "bone_block" : "chain[axis=y]");
            }
        }
        for (int s : new int[]{-1, 1}) { // tall staves with a streamer
            pillar(p, 3 * s, 10, 1, 6, b.fence());
            p.set(3 * s, 7, 10, hi + "_wool");
            p.set(3 * s, 6, 11, hi + "_wall_banner[facing=south]");
        }
    }

    private static void frightened(Piece p, Biome b, String hi) {
        // The way in bends: a screen of thorns stands across most of it.
        for (int x = -2; x <= 0; x++) thorns(p, b, x, 9, 2);
        // A lookout in a basket on a trunk, with a horn's view of the land.
        int lx = 3, lz = 6;
        pillar(p, lx, lz, 1, 7, b.wood());
        for (int x = -1; x <= 1; x++)
            for (int z = -1; z <= 1; z++) {
                p.set(lx + x, 7, lz + z, planks(b));
                if (x != 0 || z != 0) p.set(lx + x, 8, lz + z, b.fence());
            }
        for (int y = 1; y <= 6; y++) p.set(lx, y, lz + 1, "ladder[facing=south]");
        p.set(lx, 7, lz + 1, "air");
        p.set(lx, 8, lz + 1, "air");
        for (int x : new int[]{-1, 1}) for (int z : new int[]{-1, 1}) p.set(lx + x, 9, lz + z, b.fence());
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) p.set(lx + x, 10, lz + z, b.roof());
        p.set(lx, 11, lz, hi + "_wool");
        // Where the beast broke through: the thorns are down on the east side, and propped with logs.
        for (int z = -1; z <= 2; z++) for (int x = 10; x <= 13; x++) for (int y = 1; y <= 4; y++) if (p.get(x, y, z) != null) p.set(x, y, z, null == p.get(x, y, z) ? null : "air");
        for (int z = -1; z <= 1; z++) p.set(11, 1, z, CampPlan.turn(axis(b.wood(), "z"), 0));
        p.set(12, 1, 2, b.fence());
        p.set(12, 1, -2, b.fence());
        for (int[] at : new int[][]{{-4, 1}, {-3, 7}, {4, -5}, {-4, -5}}) p.set(at[0], 1, at[1], "barrel[facing=up]"); // all they own, by the fire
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
        // Watchfires on four trunk towers.
        for (int[] at : new int[][]{{-7, 8, 6}, {7, 8, 6}, {-10, -2, 7}, {10, -2, 7}}) {
            int x = at[0], z = at[1], top = at[2];
            for (int dx = -1; dx <= 1; dx += 2) for (int dz = -1; dz <= 1; dz += 2) pillar(p, x + dx, z + dz, 1, top - 1, b.fence());
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) p.set(x + dx, top, z + dz, b.wood());
            p.set(x, top + 1, z, "campfire[lit=true]");
            p.set(x, top - 1, z, hi + "_wool");
            p.set(x, top - 2, z, hi + "_wool");
        }
        // Stakes with the heads of straw foes, and a heap of bones by the fire.
        for (int s : new int[]{-4, 4}) {
            pillar(p, s, 6, 1, 1, b.fence());
            p.set(s, 2, 6, "hay_block");
            p.set(s, 3, 6, "carved_pumpkin[facing=south]");
        }
        for (int[] at : new int[][]{{4, 1, -1}, {5, 1, -1}, {4, 1, -2}, {4, 2, -1}, {-4, 1, -1}}) p.set(at[0], at[1], at[2], "bone_block");
        // Horns on the chief's roof line.
        for (int s : new int[]{-1, 1}) {
            pillar(p, 4 * s, -6, 1, 5, "bone_block");
            p.set(5 * s, 6, -6, "bone_block");
            p.set(5 * s, 7, -6, "bone_block");
            p.set(4 * s, 8, -6, "bone_block");
        }
    }
}
