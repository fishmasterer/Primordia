package dev.primordia.core.tribe;

import dev.primordia.core.tribe.CampPlan.Piece;

/**
 * The camps of peoples who live on the sea floor and in the caves (docs/low-tribes.md). They keep a land camp's bones: a hearth in
 * the middle, the Totem behind it, the chief's home behind that and the way in to the south. Everything else is of their own
 * layer: coral, shell and kelp round a warm vent, or rooms in the rock and giant fungus round a crack of lava.
 *
 * <p>Built as every camp is, square to the grid and of whole blocks (docs/camp-look.md).
 */
final class LowCamp {
    private LowCamp() {}

    static final int GATE_Z = KindCamp.GATE_Z;
    private static final String SKULL = "skeleton_skull[rotation=0]", SPIKE = "pointed_dripstone[vertical_direction=up,thickness=tip]";

    private static void pillar(Piece p, int x, int z, int from, int to, String block) {
        for (int y = from; y <= to; y++) p.set(x, y, z, block);
    }

    private static void free(Piece p, int x, int y, int z, String block) {
        if (p.get(x, y, z) == null) p.set(x, y, z, block);
    }

    private static boolean line(int x, int z) {
        if (!KindCamp.within(x, z, 0)) return false;
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) if (!KindCamp.within(x + dx, z + dz, 0)) return true;
        return false;
    }

    private static void totem(Piece p, RivalKind kind, String post) {
        p.set(0, 1, -4, post);
        p.set(0, 2, -4, CampPlan.totem(false, kind));
        p.set(0, 3, -4, CampPlan.totem(true, kind));
    }

    /** One step of a square roof, {@code r} blocks from its middle to its edge, made of stairs. {@code of} names the stairs by how far along the edge they are. */
    private static void step(Piece p, int cx, int y, int cz, int r, java.util.function.IntFunction<String> of) {
        for (int i = -r + 1; i < r; i++) {
            p.set(cx + i, y, cz - r, of.apply(i) + "[facing=south,half=bottom,shape=straight]");
            p.set(cx + i, y, cz + r, of.apply(i) + "[facing=north,half=bottom,shape=straight]");
            p.set(cx - r, y, cz + i, of.apply(i) + "[facing=east,half=bottom,shape=straight]");
            p.set(cx + r, y, cz + i, of.apply(i) + "[facing=west,half=bottom,shape=straight]");
        }
        p.set(cx - r, y, cz - r, of.apply(r) + "[facing=south,half=bottom,shape=outer_left]");
        p.set(cx + r, y, cz - r, of.apply(r) + "[facing=south,half=bottom,shape=outer_right]");
        p.set(cx + r, y, cz + r, of.apply(r) + "[facing=north,half=bottom,shape=outer_left]");
        p.set(cx - r, y, cz + r, of.apply(r) + "[facing=north,half=bottom,shape=outer_right]");
    }

    // ---- the sea ----------------------------------------------------------------------------------------------------

    private static final String[] CORAL = {"tube", "brain", "bubble", "fire", "horn"};

    /** A camp on the sea floor. Water is everywhere that is left empty. {@code hi} is the rival's colour, as a dye. */
    static Piece sea(RivalKind kind, String hi, int seed) {
        Piece p = new Piece(0, 0);
        String coral = CORAL[kind.ordinal()], other = CORAL[(kind.ordinal() + 2) % 5];
        int far = CampPlan.REACH;
        for (int x = -far; x <= far; x++) for (int z = -far; z <= far; z++) {
            double d = Math.hypot(x, z), n = KindCamp.patch(x, z, seed) - 0.5;
            if (d + n * 2 > CampPlan.RADIUS + 0.2) continue;
            double way = z > 0 ? Math.abs(x) - 1.5 : 9;
            boolean worn = d + n * 4 < 5.5 || way + n * 2 < 0.4;
            p.set(x, 0, z, worn ? CampPlan.h(x, 31, z, seed) < 0.3 ? "gravel" : "smooth_sandstone" : n > 0.22 ? "gravel" : "sand");
        }
        vent(p);
        totem(p, kind, coral + "_coral_block");
        shellHut(p, 0, -9, 3, 0, coral, hi);
        fan(p, 0, -13, hi);
        shellHut(p, -8, -4, 2, 3, other, hi);
        shellHut(p, 8, -4, 2, 1, other, hi);
        shellHut(p, -8, 5, 2, 3, coral, hi);
        reefRing(p, coral, other, seed);
        ribs(p, GATE_Z);
        ribs(p, GATE_Z - 4);
        pen(p);
        // Shellfish beds by the way in, a rack of pearls, and lamps of living light.
        for (int x = -6; x <= -4; x++) for (int z = 9; z <= 10; z++) p.set(x, 1, z, "primordia:shell_bed");
        for (int s : new int[]{-1, 1}) {
            p.set(3 * s, 1, -4, "prismarine_wall");
            p.set(3 * s, 2, -4, "sea_lantern");
            p.set(4 * s, 1, 4, "prismarine_wall");
            p.set(4 * s, 2, 4, "sea_lantern");
        }
        for (int x = -far; x <= far; x++) for (int z = -far; z <= far; z++) {
            if (p.get(x, 0, z) == null || p.get(x, 1, z) != null || Math.hypot(x, z) < 5.5 || z > 0 && Math.abs(x) < 3) continue;
            double r = CampPlan.h(x, 33, z, seed);
            if (r < 0.10) p.set(x, 1, z, "seagrass");
            else if (r < 0.125) p.set(x, 1, z, "sea_pickle[pickles=3,waterlogged=true]");
            else if (r < 0.15) p.set(x, 1, z, other + "_coral_fan");
        }
        return p;
    }

    /** The hearth: a low chimney of black rock that breathes warm water. */
    private static void vent(Piece p) {
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) if (Math.abs(x) + Math.abs(z) < 4) p.set(x, 0, z, Math.abs(x) + Math.abs(z) > 1 ? "prismarine_bricks" : "blackstone");
        for (int[] at : new int[][]{{-1, 0}, {1, 0}, {0, -1}, {0, 1}}) p.set(at[0], 1, at[1], "blackstone_stairs[facing=" + (at[0] < 0 ? "east" : at[0] > 0 ? "west" : at[1] < 0 ? "south" : "north") + ",half=bottom,shape=straight]");
        p.set(0, 1, 0, "magma_block");
        for (int s : new int[]{-1, 1}) {
            p.set(3 * s, 1, 0, "prismarine_stairs[facing=" + (s > 0 ? "east" : "west") + ",half=bottom,shape=straight]");
            p.set(3 * s, 1, 1, "prismarine_stairs[facing=" + (s > 0 ? "east" : "west") + ",half=bottom,shape=straight]");
        }
        p.set(0, 1, 3, "prismarine_stairs[facing=south,half=bottom,shape=straight]");
    }

    /** A home under a scallop: posts of living coral, walls of kelp mats, a ribbed shell for a roof with a lamp at its hinge. {@code turn}: 0 looks south. */
    private static void shellHut(Piece p, int cx, int cz, int r, int turn, String coral, String hi) {
        Piece h = new Piece(2 * r + 3, 2 * r + 3);
        int m = r + 1, tall = 3;
        for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
            h.set(m + x, 0, m + z, "prismarine_bricks");
            boolean ex = Math.abs(x) == r, ez = Math.abs(z) == r;
            if (ex && ez) pillar(h, m + x, m + z, 1, tall, coral + "_coral_block");
            else if (ex || ez) {
                boolean door = z == r && Math.abs(x) <= r - 2;
                for (int y = 1; y <= tall; y++) {
                    if (door && y < tall) continue;
                    if (!door && y == 2 && (Math.abs(x) == 0 || Math.abs(z) == 0)) continue; // a round hole to swim out by
                    h.set(m + x, y, m + z, y == 1 ? "dried_kelp_block" : "cut_sandstone");
                }
            }
        }
        for (int in = 0; in <= r; in++) {
            int out = r + 1 - in;
            step(h, m, tall + 1 + in, m, out, i -> Math.floorMod(i, 3) == 0 ? "cherry_stairs" : "smooth_quartz_stairs");
        }
        h.set(m, tall + r + 1, m, "smooth_quartz");
        h.set(m, tall + r + 2, m, r > 2 ? "sea_lantern" : "smooth_quartz_slab[type=bottom]");
        h.set(m, 0, m, hi + "_wool"); // no carpet: water washes one away
        h.set(m - 1, 1, m - r + 1, "barrel[facing=up]");
        h.set(m, 3, m, "sea_lantern");
        p.put(h, cx - m, 0, cz - m, turn);
    }

    /** The chief's sign: one great shell on edge behind the home, seen over every roof. */
    private static void fan(Piece p, int cx, int z, String hi) {
        for (int x = -7; x <= 7; x++) for (int y = 1; y <= 12; y++) {
            double up = y - 1, d = Math.hypot(x, up), a = Math.atan2(x, up + 0.01);
            double edge = 10 + 0.7 * Math.cos(a * 14);
            if (d > edge || Math.abs(x) > 1.6 + up * 1.05) continue;
            int rib = (int) Math.round(a / 0.26);
            p.set(cx + x, y, z, d > edge - 1.2 ? hi + "_concrete" : Math.floorMod(rib, 2) == 0 ? "smooth_quartz" : "cherry_planks");
        }
        for (int x = -2; x <= 2; x++) for (int y = 1; y <= 2; y++) p.set(cx + x, y, z, "smooth_quartz");
    }

    /** Ribs of something huge, a pair of them over the way in. */
    private static void ribs(Piece p, int z) {
        for (int s : new int[]{-1, 1}) {
            int[][] at = {{5, 1}, {5, 2}, {6, 3}, {6, 4}, {6, 5}, {5, 6}, {5, 7}, {4, 8}, {3, 9}, {2, 9}};
            for (int[] b : at) p.set(b[0] * s, b[1], z, "bone_block[axis=" + (b[1] < 8 ? "y" : "x") + "]");
        }
    }

    /** What stands where a land camp has its fence: heads of coral and stands of kelp, with gaps a swimmer goes over anyway. */
    private static void reefRing(Piece p, String coral, String other, int seed) {
        for (int x = -12; x <= 12; x++) for (int z = -12; z <= 12; z++) {
            if (!line(x, z) || Math.abs(x) <= 3 && z > 0 || Math.abs(x) <= 7 && z < -10) continue;
            double r = CampPlan.h(x, 35, z, seed);
            boolean lump = KindCamp.patch(x + 50, z, seed) > 0.55;
            if (lump) {
                String c = KindCamp.patch(x, z + 80, seed) > 0.5 ? coral : other;
                int tall = 1 + (int) (r * 2.4);
                pillar(p, x, z, 1, tall, c + "_coral_block");
                p.set(x, tall + 1, z, r > 0.5 ? c + "_coral[waterlogged=true]" : c + "_coral_fan[waterlogged=true]");
            } else if (r < 0.75) {
                int tall = 3 + (int) (r * 7);
                pillar(p, x, z, 1, tall - 1, "kelp_plant");
                p.set(x, tall, z, "kelp");
            }
        }
    }

    /** A pen of kelp that schools are herded into. */
    private static void pen(Piece p) {
        for (int x = 5; x <= 10; x++) for (int z = 2; z <= 7; z++) {
            boolean edge = x == 5 || x == 10 || z == 2 || z == 7;
            for (int y = 1; y <= 8; y++) if (p.get(x, y, z) != null) p.set(x, y, z, "air");
            if (!edge) {
                p.set(x, 0, z, "moss_block");
                if (Math.floorMod(x + z, 2) == 0) p.set(x, 1, z, "seagrass");
                continue;
            }
            boolean corner = (x == 5 || x == 10) && (z == 2 || z == 7);
            p.set(x, 1, z, "bamboo_fence[waterlogged=true]");
            p.set(x, 2, z, "bamboo_fence[waterlogged=true]");
            if (corner) p.set(x, 3, z, "sea_lantern");
        }
    }

    // ---- the caves ----------------------------------------------------------------------------------------------------

    /** How far back the rock begins, and how high the hall is. */
    static final int ROCK_Z = -10, HALL = 10;

    /** A camp in a hall of rock. Its back wall and its east wall are carved: what is not set there stays the cave's own rock. */
    static Piece cave(RivalKind kind, String hi, int seed) {
        Piece p = new Piece(0, 0);
        int far = CampPlan.REACH;
        for (int x = -far; x <= far; x++) for (int z = -far; z <= far; z++) {
            double d = Math.hypot(x, z), n = KindCamp.patch(x, z, seed) - 0.5;
            if (d + n * 2 > CampPlan.RADIUS + 0.2) continue;
            double way = z > 0 ? Math.abs(x) - 1.5 : 9;
            boolean worn = d + n * 4 < 5.5 || way + n * 2 < 0.4;
            p.set(x, 0, z, worn ? CampPlan.h(x, 31, z, seed) < 0.35 ? "gravel" : "packed_mud" : n > 0.2 ? "moss_block" : n < -0.25 ? "mycelium" : CampPlan.h(x, 32, z, seed) < 0.4 ? "tuff" : "deepslate");
        }
        crack(p);
        totem(p, kind, "polished_basalt");
        face(p, hi);
        room(p, -6, hi);
        room(p, 3, hi);
        fungusHut(p, -8, -6, 2, "red_mushroom_block", 3, hi);
        fungusHut(p, -9, 3, 2, "brown_mushroom_block", 3, hi);
        // Fungus beds, a grub pit, and a pool of blind fish.
        for (int x = 6; x <= 10; x++) for (int z = 7; z <= 9; z++) {
            p.set(x, 0, z, "mycelium");
            if (z != 8) p.set(x, 1, z, Math.floorMod(x, 3) == 0 ? "red_mushroom" : "brown_mushroom");
        }
        for (int x = -9; x <= -5; x++) for (int z = 8; z <= 11; z++) if (Math.hypot((x + 7) / 1.3, z - 9.5) < 1.9) {
            p.set(x, 0, z, "water");
            p.set(x, -1, z, "clay");
        }
        for (int[] at : new int[][]{{-4, 6}, {-5, 5}, {-3, 5}}) p.set(at[0], 1, at[1], "primordia:grub_nest");
        // Fungus lamps, and the way in between two spires of rock.
        for (int s : new int[]{-1, 1}) {
            lamp(p, 4 * s, 4, 3);
            lamp(p, 6 * s, -8, 4);
            pillar(p, 10 * s, -1, 1, 2, "mushroom_stem");
            p.set(10 * s, 3, -1, "verdant_froglight");
            pillar(p, 3 * s, GATE_Z, 1, 5, "dripstone_block");
            p.set(3 * s, 6, GATE_Z, SPIKE);
            p.set(4 * s, 1, GATE_Z, "dripstone_block");
            p.set(4 * s, 2, GATE_Z, "dripstone_block");
            p.set(4 * s, 3, GATE_Z, SPIKE);
            p.set(3 * s, 4, GATE_Z + 1, hi + "_wall_banner[facing=south]");
            p.set(2 * s, 1, GATE_Z + 1, "bone_block");
            p.set(2 * s, 2, GATE_Z + 1, SKULL);
        }
        for (int x = -12; x <= 12; x++) for (int z = -8; z <= 12; z++) { // teeth of rock where a land camp has its fence
            if (!line(x, z) || Math.abs(x) <= 4 && z > 0 || p.get(x, 1, z) != null) continue;
            double r = CampPlan.h(x, 35, z, seed);
            if (r > 0.72 || "water".equals(p.get(x, 0, z))) continue;
            int tall = r < 0.2 ? 3 : r < 0.45 ? 2 : r < 0.6 ? 1 : 0;
            pillar(p, x, z, 1, tall, "dripstone_block");
            p.set(x, tall + 1, z, SPIKE);
        }
        return p;
    }

    /** The hearth: a crack in the floor with lava down in it, in a kerb of basalt. */
    private static void crack(Piece p) {
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) if (Math.abs(x) + Math.abs(z) < 4) p.set(x, 0, z, "polished_basalt[axis=y]");
        for (int[] at : new int[][]{{-1, 1}, {-1, 0}, {0, 0}, {1, 0}, {1, -1}}) {
            p.set(at[0], 0, at[1], "lava");
            p.set(at[0], -1, at[1], "magma_block");
        }
        for (int s : new int[]{-1, 1}) p.set(3 * s, 1, 1, "polished_deepslate_stairs[facing=" + (s > 0 ? "east" : "west") + ",half=bottom,shape=straight]");
        p.set(0, 1, 3, "polished_deepslate_stairs[facing=south,half=bottom,shape=straight]");
    }

    private static void lamp(Piece p, int x, int z, int tall) {
        pillar(p, x, z, 1, tall - 1, "mushroom_stem");
        p.set(x, tall, z, "shroomlight");
    }

    /** The chief's home: a face as high as the hall, cut in the back wall. Its mouth is the door and its eyes are lit. */
    private static void face(Piece p, String hi) {
        String[] face = {
                ".hhhh.hhhh.",
                "hhhhhhhhhhh",
                "h...hhh...h",
                "h.EE.h.EE.h",
                "hh..hhh..hh",
                "hhhhhhhhhhh",
                "hh.t.t.t.hh",
                "hh.ddddd.hh",
                "hh.ddddd.hh"};
        for (int row = 0; row < face.length; row++) for (int i = 0; i < 11; i++) {
            int x = i - 5, y = face.length - row;
            char c = face[row].charAt(i);
            p.set(x, y, ROCK_Z, switch (c) {
                case 'h' -> "polished_tuff";
                case 'E' -> "shroomlight";
                case 't' -> "bone_block";
                case 'd' -> "air";
                default -> "deepslate_tiles";
            });
            if (row == 1 && Math.abs(x) < 5 || row >= 3 && row <= 4 && x == 0) p.set(x, y, ROCK_Z + 1, "polished_tuff"); // brow and nose
        }
        for (int x = -3; x <= 3; x++) for (int z = ROCK_Z - 4; z < ROCK_Z; z++) for (int y = 1; y <= 4; y++) p.set(x, y, z, "air");
        p.set(0, 1, ROCK_Z - 3, hi + "_wool");
        for (int x = -1; x <= 1; x++) p.set(x, 0, ROCK_Z, hi + "_wool");
        for (int s : new int[]{-1, 1}) p.set(5 * s, 4, ROCK_Z + 1, hi + "_wall_banner[facing=south]");
    }

    /** A room cut in the east wall: a door under a lintel, a lit window over it, hides at its sides. */
    private static void room(Piece p, int z, String hi) {
        int w = 12;
        for (int dz = -2; dz <= 2; dz++) for (int y = 1; y <= 6; y++) p.set(w, y, z + dz, Math.abs(dz) == 2 || y == 4 ? "polished_tuff" : "deepslate_tiles");
        for (int dz = -1; dz <= 1; dz++) for (int x = w + 1; x <= w + 3; x++) for (int y = 1; y <= 3; y++) p.set(x, y, z + dz, "air");
        for (int y = 1; y <= 3; y++) p.set(w, y, z, "air");
        p.set(w, 5, z, "shroomlight");
        for (int s : new int[]{-1, 1}) p.set(w - 1, 3, z + 2 * s, hi + "_wall_banner[facing=west]");
        p.set(w - 1, 0, z, "polished_deepslate");
        p.set(w + 2, 1, z, hi + "_carpet");
    }

    /** A home in a giant mushroom: walls of its stem, and its cap for a roof. */
    private static void fungusHut(Piece p, int cx, int cz, int r, String cap, int turn, String hi) {
        Piece h = new Piece(2 * r + 3, 2 * r + 3);
        boolean flat = cap.startsWith("brown"); // as each grows: the red a dome, the brown a table
        int m = r + 1, tall = 3;
        for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
            boolean ex = Math.abs(x) == r, ez = Math.abs(z) == r;
            h.set(m + x, 0, m + z, "packed_mud");
            if (ex && ez || !ex && !ez) continue;
            for (int y = 1; y <= tall; y++) if (!(z == r && x == 0 && y < 3)) h.set(m + x, y, m + z, y == 2 && (x == 0 || z == 0) && z != r ? "shroomlight" : "mushroom_stem");
        }
        for (int x = -r - 1; x <= r + 1; x++) for (int z = -r - 1; z <= r + 1; z++) {
            int a = Math.max(Math.abs(x), Math.abs(z)), b = Math.min(Math.abs(x), Math.abs(z));
            if (a == r + 1 && b == r + 1) continue;
            if (a == r + 1 && !flat) h.set(m + x, tall, m + z, cap);
            h.set(m + x, tall + 1, m + z, cap);
            if (flat) continue;
            if (a <= r && !(a == r && b == r)) h.set(m + x, tall + 2, m + z, cap);
            if (a <= r - 1) h.set(m + x, tall + 3, m + z, cap);
        }
        h.set(m, 3, m + r + 1, hi + "_wool"); // the lintel in the tribe's colour
        h.set(m, 1, m, hi + "_carpet");
        h.set(m - 1, 1, m - 1, "barrel[facing=up]");
        p.put(h, cx - m, 0, cz - m, turn);
    }

    // ---- Meeting Stones -----------------------------------------------------------------------------------------------

    /**
     * The ring on dry land where one of these peoples comes to trade: four gates of stone round a pool one block deep, so
     * that land folk stand in it and sea folk stay wet, with the Meeting Stone in its middle.
     */
    static Piece stones(boolean sea, String hi) {
        Piece p = new Piece(0, 0);
        String post = sea ? "prismarine_bricks" : "polished_tuff", over = sea ? "dark_prismarine" : "deepslate_tiles";
        for (int x = -7; x <= 7; x++) for (int z = -7; z <= 7; z++) {
            double d = Math.hypot(x, z);
            if (d > 7.6) continue;
            p.set(x, 0, z, d < 3.6 ? "water" : d < 4.6 ? sea ? "smooth_sandstone" : "polished_deepslate" : CampPlan.h(x, 41, z, 3) < 0.4 ? "gravel" : sea ? "sandstone" : "tuff");
            if (d < 4.6) p.set(x, -1, z, sea ? "smooth_sandstone" : "clay");
        }
        p.set(0, 0, 0, post);
        p.set(0, 1, 0, "primordia:meeting_stone");
        for (int turn = 0; turn < 4; turn++) {
            Piece gate = new Piece(1, 1);
            for (int s : new int[]{-1, 1}) {
                pillar(gate, 2 * s, 6, 1, 3, post);
                gate.set(2 * s, 3, 7, hi + "_wall_banner[facing=south]");
            }
            for (int x = -3; x <= 3; x++) gate.set(x, 4, 6, over);
            pillar(gate, 5, 5, 1, 2, post);
            gate.set(5, 3, 5, sea ? "sea_lantern" : "shroomlight");
            for (var e : gate.b.entrySet()) {
                CampPlan.Pos at = CampPlan.turned(e.getKey(), turn);
                p.set(at.x(), at.y(), at.z(), CampPlan.turn(e.getValue(), turn));
            }
        }
        return p;
    }
}
