package dev.primordia.core.voyage.adventure;

import dev.primordia.core.galaxy.Site;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;

/**
 * Builds a {@link SitePlan} block by block: the heart, dressed as the ruin the adventure names, and an arm for each way, of three pieces
 * each. An arm is a passage eleven long and seven wide inside. In every one a straight corridor three wide can be {@link #opened}, from
 * the far side, by strength or by a friend, and then anybody walks through. Pure; the world picks the blocks.
 */
public final class SitePieces {
    private SitePieces() {}

    /** What a block is. */
    public enum Mat {
        /** The builders' own stone, its carved kind, and what still burns there. */
        WALL, TRIM, LIGHT,
        /** A wall that goes on down until it meets the ground. */
        FOOTING,
        /** A stair of the wall's kind, climbing towards its face. */
        STEP,
        /** A ladder, hung on the block behind its face. */
        LADDER,
        HULL, BAND, GLASS, BONE, METAL,
        /** Loose earth, and the roots in it. */
        EARTH, ROOTS,
        WATER,
        /** What a foul way is made of. */
        MAGMA, ICE, SPORES,
        /** A heavy door, and a boulder. */
        GATE, BOULDER,
        /** A lamp that has gone out, and the same one burning. */
        LAMP, LAMP_LIT,
        AIR
    }

    /** One block. {@code face} is the quarter a stair climbs to or a ladder looks to: 0 is +x, 1 is +z; -1 for the rest. */
    public record Cell(Mat mat, int face) {
        public boolean solid() {
            return mat != Mat.AIR && mat != Mat.WATER && mat != Mat.LADDER;
        }
    }

    public record At(int x, int y, int z) {}

    /** Half of how wide an arm is inside, and its first and last row. */
    private static final int IN = SitePlan.WIDE - 1, NEAR = SitePlan.HEART + 1, FAR = SitePlan.MOUTH, ROOF = 5;

    /** Somewhere to put blocks by an arm's own measure: along the way out, up, and across. */
    private static final class Pen {
        final Map<At, Cell> out;
        final int quarter;

        Pen(Map<At, Cell> out, int quarter) {
            this.out = out;
            this.quarter = quarter;
        }

        void put(int u, int y, int v, Mat m) {
            put(u, y, v, m, -1);
        }

        void put(int u, int y, int v, Mat m, int face) {
            int[] at = SitePlan.turned(u, v, quarter);
            At key = new At(at[0], y, at[1]);
            out.remove(key); // the last put wins, and is built last
            out.put(key, new Cell(m, face < 0 ? -1 : (face + quarter) % 4));
        }

        void box(int u0, int u1, int y0, int y1, int v0, int v1, Mat m) {
            for (int u = u0; u <= u1; u++) for (int y = y0; y <= y1; y++) for (int v = v0; v <= v1; v++) put(u, y, v, m);
        }
    }

    /** Every block of a site, all its ways shut. */
    public static Map<At, Cell> build(Site.Kind kind, SitePlan plan, long seed) {
        Map<At, Cell> out = new LinkedHashMap<>();
        for (int arm = 0; arm < SitePlan.ARMS; arm++) approach(new Pen(out, plan.quarter(arm)));
        for (int arm = 0; arm < SitePlan.ARMS; arm++) arm(new Pen(out, plan.quarter(arm)), plan.ways().get(arm), seed + arm * 77L);
        heart(new Pen(out, plan.turn()), plan, out);
        dress(kind, new Pen(out, plan.turn()), seed);
        return out;
    }

    /** What changes when a way is opened: a corridor to walk through, and its lamps lit. */
    public static Map<At, Cell> opened(SitePlan plan, int arm) {
        Map<At, Cell> out = new LinkedHashMap<>();
        Pen p = new Pen(out, plan.quarter(arm));
        p.box(NEAR, FAR, -1, -1, -1, 1, Mat.TRIM);
        p.box(SitePlan.HEART, FAR, 0, 2, -1, 1, Mat.AIR);
        for (int u = NEAR + 1; u < FAR; u += 4) p.put(u, -1, 0, Mat.LAMP_LIT);
        return out;
    }

    /** Somewhere before a mouth to stand, whichever way the ground falls: steps down where it is lower, a cutting where it is higher. */
    private static void approach(Pen p) {
        for (int k = 1; k <= SitePlan.RADIUS - FAR; k++) for (int v = -2; v <= 2; v++) {
            p.put(FAR + k, -k, v, Mat.FOOTING);
            for (int y = k - 1; y <= ROOF + 1; y++) p.put(FAR + k, y, v, Mat.AIR);
        }
    }

    // ---- the heart ---------------------------------------------------------------------------------------------

    private static void heart(Pen p, SitePlan plan, Map<At, Cell> out) {
        int h = SitePlan.HEART, top = SitePlan.HIGH;
        for (int x = -h; x <= h; x++) for (int z = -h; z <= h; z++) {
            boolean wall = Math.abs(x) == h || Math.abs(z) == h;
            double far = Math.hypot(x, z);
            p.put(x, -1, z, Mat.FOOTING);
            if (!wall) p.put(x, -1, z, Math.abs(far - 4) < 0.5 || (x == 0 || z == 0) && far > 4 ? Mat.TRIM : Mat.WALL);
            for (int y = 0; y < top; y++) p.put(x, y, z, wall ? y == 4 ? Mat.TRIM : Mat.WALL : Mat.AIR);
            p.put(x, top, z, Mat.WALL);
        }
        // Ribs up the walls to a ring in the roof, and lamps where they stand.
        for (int s = -1; s <= 1; s += 2) for (int t = -1; t <= 1; t += 2) {
            p.box(s * 5, s * 5, 0, top - 1, t * 5, t * 5, Mat.TRIM);
            p.put(s * 4, top - 1, t * 5, Mat.TRIM);
            p.put(s * 5, top - 1, t * 4, Mat.TRIM);
            p.put(s * 5, 3, t * 5, Mat.LIGHT);
        }
        for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) if (Math.abs(Math.hypot(x, z) - 3) < 0.5) p.put(x, top, z, Mat.TRIM);
        // The stand in the middle.
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) p.put(x, -1, z, x == 0 && z == 0 ? Mat.LIGHT : Mat.TRIM);
        // Two hollows in the back wall, each behind a lintel, where a thing can be put out of sight.
        for (int s = -1; s <= 1; s += 2) {
            p.box(-h, -h, 0, 1, s * 4, s * 4, Mat.AIR);
            p.box(-h - 1, -h - 1, -1, 2, s * 4 - 1, s * 4 + 1, Mat.WALL);
            p.put(-h, -1, s * 4, Mat.FOOTING);
            p.box(-h - 1, -h - 1, -1, -1, s * 4 - 1, s * 4 + 1, Mat.FOOTING);
            p.box(-h, -h, 2, 2, s * 4 - 1, s * 4 + 1, Mat.TRIM);
        }
        for (int arm = 0; arm < SitePlan.ARMS; arm++) {
            Pen a = new Pen(out, plan.quarter(arm));
            SitePlan.Piece w = plan.ways().get(arm);
            boolean front = w.way() == Way.GUARDED;
            int half = front ? 2 : 1, tall = front ? 3 : 2;
            a.box(h, h, 0, tall, -half, half, Mat.AIR);
            a.box(h, h, -1, -1, -half, half, Mat.TRIM);
            for (int s = -1; s <= 1; s += 2) a.box(h, h, 0, tall, s * (half + 1), s * (half + 1), Mat.TRIM);
            a.box(h, h, tall + 1, tall + 1, -half - 1, half + 1, Mat.TRIM);
            if (w.way() == Way.GAP && w.piece() == 2) a.box(h, h, 4, 6, -1, 1, Mat.AIR); // in through the top of the wall
        }
    }

    // ---- the arms ----------------------------------------------------------------------------------------------

    private static void arm(Pen p, SitePlan.Piece w, long seed) {
        SplittableRandom r = new SplittableRandom(seed);
        boolean front = w.way() == Way.GUARDED;
        // The passage: floor, walls with a carved course, a roof, and a face with its door.
        for (int u = NEAR; u <= FAR; u++) for (int v = -SitePlan.WIDE; v <= SitePlan.WIDE; v++) {
            boolean wall = Math.abs(v) == SitePlan.WIDE;
            p.put(u, -1, v, Mat.FOOTING);
            for (int y = 0; y < ROOF; y++) p.put(u, y, v, wall || u == FAR ? y == ROOF - 1 ? Mat.TRIM : Mat.WALL : Mat.AIR);
            p.put(u, ROOF, v, Mat.WALL);
            if (wall && r.nextInt(3) > 0) p.put(u, ROOF + 1, v, Mat.WALL); // what is left of its parapet
            else if (w.way() != Way.CRAWL && Math.abs(v) <= 2 && r.nextInt(12) > 0) p.put(u, ROOF + 1, v, Mat.WALL); // a second course, and a ridge on it
            if (v == 0 && w.way() != Way.CRAWL && r.nextInt(4) > 0) p.put(u, ROOF + 2, v, Mat.TRIM);
        }
        for (int u = NEAR + 2; u < FAR; u += 4) for (int s = -1; s <= 1; s += 2) { // buttresses
            p.put(u, -1, s * (SitePlan.WIDE + 1), Mat.FOOTING);
            p.box(u, u, 0, 2, s * (SitePlan.WIDE + 1), s * (SitePlan.WIDE + 1), Mat.WALL);
            p.put(u, 3, s * (SitePlan.WIDE + 1), Mat.STEP, s > 0 ? 3 : 1);
        }
        int half = front ? 2 : 1, tall = front ? 3 : 2;
        p.box(FAR, FAR, 0, tall, -half, half, Mat.AIR);
        for (int s = -1; s <= 1; s += 2) p.box(FAR, FAR, 0, tall, s * (half + 1), s * (half + 1), Mat.TRIM);
        p.box(FAR, FAR, tall + 1, tall + 1, -half - 1, half + 1, Mat.TRIM);
        outside(p, w, r);
        switch (w.way()) {
            case FLOODED -> flooded(p, w.piece());
            case GAP -> gap(p, w.piece());
            case CRAWL -> crawl(p, w.piece(), r);
            case DARK -> dark(p, w.piece(), r);
            case FOUL -> foul(p, w.piece(), r);
            case DOOR -> door(p, w.piece());
            case GUARDED -> guarded(p, w.piece());
        }
    }

    /** What can be told of a way from far off, by its roof and its sides. */
    private static void outside(Pen p, SitePlan.Piece w, SplittableRandom r) {
        switch (w.way()) {
            case CRAWL -> { // the hill has come down on it
                for (int u = NEAR; u <= FAR; u++) for (int v = -SitePlan.WIDE - 2; v <= SitePlan.WIDE + 2; v++) {
                    int out = Math.abs(v) - SitePlan.WIDE, high = out > 0 ? 4 - 2 * out + r.nextInt(2) : ROOF + 1 + (Math.abs(v) < 3 ? 1 : 0) - r.nextInt(2);
                    if (out > 0) p.put(u, -1, v, Mat.FOOTING);
                    for (int y = out > 0 ? 0 : ROOF; y <= high; y++) p.put(u, y, v, r.nextInt(6) == 0 ? Mat.ROOTS : Mat.EARTH);
                }
            }
            case FOUL -> { // vents along the ridge, and what comes out of them
                Mat of = w.piece() == 0 ? Mat.MAGMA : w.piece() == 1 ? Mat.ICE : Mat.SPORES;
                for (int u = 9; u <= 15; u += 3) {
                    for (int du = -1; du <= 1; du++) for (int dv = -1; dv <= 1; dv++) p.box(u + du, u + du, ROOF + 1, ROOF + (du == 0 || dv == 0 ? 3 : 2), dv, dv, du == 0 && dv == 0 ? of : Mat.WALL);
                    p.put(u, ROOF + 3, 0, Mat.AIR);
                    for (int s = -1; s <= 1; s += 2) p.put(u, r.nextInt(4), s * SitePlan.WIDE, of);
                }
            }
            case DOOR -> { // two pylons, for a door that was meant to hold
                for (int s = -1; s <= 1; s += 2) {
                    p.box(FAR - 1, FAR, 0, 8, s * 4 - 1, s * 4 + 1, Mat.WALL);
                    p.box(FAR - 1, FAR, -1, -1, s * 4 - 1, s * 4 + 1, Mat.FOOTING);
                    p.box(FAR - 1, FAR, 6, 6, s * 4 - 1, s * 4 + 1, Mat.TRIM);
                    p.box(FAR - 1, FAR, 9, 9, s * 4, s * 4, Mat.GATE);
                }
                p.box(FAR - 1, FAR, ROOF + 1, ROOF + 1, -2, 2, Mat.GATE);
            }
            case GUARDED -> { // a front with a step up to its middle
                p.box(FAR, FAR, ROOF + 1, ROOF + 2, -3, 3, Mat.WALL);
                p.box(FAR, FAR, ROOF + 3, ROOF + 3, -1, 1, Mat.TRIM);
                p.put(FAR, ROOF + 1, 0, Mat.LIGHT);
            }
            case FLOODED -> { // channels that fed it, green with age
                for (int u = NEAR + 1; u < FAR; u++) for (int s = -1; s <= 1; s += 2) p.put(u, ROOF + 1, s * 3, Mat.METAL);
                for (int s = -1; s <= 1; s += 2) p.put(FAR, ROOF + 1, s * 3, Mat.METAL);
            }
            case DARK -> { // a row of lamps that have gone out
                for (int u = NEAR + 2; u < FAR; u += 4) for (int s = -1; s <= 1; s += 2) p.put(u, 4, s * (SitePlan.WIDE + 1), Mat.LAMP);
            }
            case GAP -> {}
        }
    }

    /** A pit in an arm's floor, walled all round: {@code deep} is the lowest row of it that is free. */
    private static void pit(Pen p, int u0, int u1, int deep, Mat with) {
        p.box(u0 - 1, u1 + 1, deep - 1, -2, -SitePlan.WIDE, SitePlan.WIDE, Mat.WALL);
        p.box(u0, u1, deep, -1, -IN, IN, with);
    }

    private static void flooded(Pen p, int piece) {
        // Before the door, a trough where what runs out of the wall gathers.
        for (int s = -1; s <= 1; s += 2) {
            p.box(FAR + 1, FAR + 1, -1, 0, s * 3 - 1, s * 3 + 1, Mat.FOOTING);
            p.box(FAR + 1, FAR + 2, -1, -1, s * 3 - 1, s * 3 + 1, Mat.FOOTING);
            p.box(FAR + 2, FAR + 2, 0, 0, s * 3 - 1, s * 3 + 1, Mat.TRIM);
            p.put(FAR + 1, 0, s * 3, Mat.WATER);
            p.put(FAR, 3, s * 3, Mat.METAL);
        }
        switch (piece) {
            case 0 -> { // a sump: under a wall five thick, round two piers
                pit(p, 8, 16, -5, Mat.WATER);
                p.box(10, 14, -3, ROOF, -IN, IN, Mat.WALL);
                p.box(11, 11, -5, -4, -IN, 0, Mat.TRIM);
                p.box(13, 13, -5, -4, 0, IN, Mat.TRIM);
                p.put(12, -6, 0, Mat.LIGHT);
            }
            case 1 -> { // down, over a sill and down again, under a lid
                pit(p, 8, 16, -7, Mat.WATER);
                p.box(10, 10, -5, ROOF, -IN, IN, Mat.WALL);
                p.box(14, 14, -5, ROOF, -IN, IN, Mat.WALL);
                p.box(12, 12, -7, -4, -IN, IN, Mat.TRIM);
                p.box(11, 13, -1, -1, -IN, IN, Mat.WALL);
                p.put(13, -8, 2, Mat.LIGHT);
                p.put(11, -8, -2, Mat.LIGHT);
            }
            default -> { // a culvert two high that turns and turns
                pit(p, 8, 16, -3, Mat.WALL);
                p.box(15, 16, -3, -1, -IN, IN, Mat.WATER);
                p.box(8, 8, -3, -1, -IN, IN, Mat.WATER);
                p.box(14, 14, -3, -2, 0, 3, Mat.WATER);
                p.box(12, 14, -3, -2, 3, 3, Mat.WATER);
                p.box(12, 12, -3, -2, -3, 3, Mat.WATER);
                p.box(10, 12, -3, -2, -3, -3, Mat.WATER);
                p.box(10, 10, -3, -2, -3, 0, Mat.WATER);
                p.box(9, 10, -3, -2, 0, 0, Mat.WATER);
                p.box(12, 12, 0, ROOF, -IN, IN, Mat.WALL);
                for (int v = -2; v <= 2; v += 2) p.box(13, 13, 0, 2, v, v, Mat.TRIM); // three who stood watch over it
                for (int v = -2; v <= 2; v += 2) p.put(13, 3, v, Mat.METAL);
            }
        }
    }

    private static void gap(Pen p, int piece) {
        for (int u = 9; u <= 15; u++) for (int v = -2; v <= 2; v++) // the roof has come down
            if (Math.abs(v) + Math.abs(u - 12) < 5) p.box(u, u, ROOF, ROOF + 2, v, v, Mat.AIR);
        if (piece == 2) { // a sheer wall as high as the arm, and the way on is over it
            p.box(NEAR, 12, 0, 3, -IN, IN, Mat.WALL);
            p.box(12, 12, 3, 3, -IN, IN, Mat.TRIM);
            p.box(NEAR, 12, ROOF, ROOF + 2, -2, 2, Mat.AIR);
            p.put(15, 0, -3, Mat.TRIM); // what is left of a stair: far apart, and one block each
            p.put(13, 1, -1, Mat.TRIM);
            p.put(15, 2, 1, Mat.TRIM);
            p.put(13, 3, 3, Mat.TRIM);
            return;
        }
        pit(p, 9, 15, -8, Mat.AIR);
        p.box(9, 15, -8, -7, -IN, IN, Mat.WATER); // nobody dies of a fall here
        for (int y = -6; y <= -1; y++) p.put(15, y, -3, Mat.LADDER, 2);
        p.put(12, -9, 0, Mat.LIGHT);
        if (piece == 0) { // a chasm, and a ledge along it with a piece gone
            for (int u : new int[]{9, 10, 13, 14, 15}) p.put(u, -1, 3, Mat.TRIM);
        } else { // a bridge that fell: its two ends and two piers
            p.box(15, 15, -1, -1, -1, 1, Mat.TRIM);
            p.box(9, 9, -1, -1, -1, 1, Mat.TRIM);
            p.box(13, 13, -8, -2, 1, 1, Mat.WALL);
            p.put(13, -1, 1, Mat.TRIM);
            p.box(11, 11, -8, -2, -1, -1, Mat.WALL);
            p.put(11, -1, -1, Mat.TRIM);
        }
    }

    /** A hole a block high, with loose earth on top of it for whoever is too big. */
    private static void hole(Pen p, int u, int v) {
        p.put(u, 1, v, Mat.EARTH);
        p.put(u, 0, v, Mat.AIR);
    }

    private static void crawl(Pen p, int piece, SplittableRandom r) {
        for (int i = 0; i < 9; i++) { // what has run out of it
            int u = FAR + 1 + r.nextInt(3), v = r.nextInt(9) - 4;
            if (Math.abs(v) > 1) p.put(u, FAR - u, v, Mat.EARTH);
        }
        switch (piece) {
            case 0 -> { // a run through fallen stone
                for (int u = NEAR; u < FAR; u++) for (int v = -IN; v <= IN; v++) for (int y = 0; y < ROOF; y++) p.put(u, y, v, r.nextInt(4) == 0 ? Mat.TRIM : Mat.WALL);
                for (int u = 14; u <= 16; u++) hole(p, u, 0);
                for (int v = 1; v <= 2; v++) hole(p, 14, v);
                for (int u = 11; u <= 13; u++) hole(p, u, 2);
                for (int v = 1; v >= -2; v--) hole(p, 11, v);
                for (int u = 10; u >= 8; u--) hole(p, u, -2);
                for (int v = -1; v <= 0; v++) hole(p, 8, v);
                hole(p, NEAR, 0);
            }
            case 1 -> { // a burrow, fallen in halfway
                for (int u = NEAR; u < FAR; u++) for (int v = -IN; v <= IN; v++) for (int y = 0; y < ROOF; y++) p.put(u, y, v, r.nextInt(5) == 0 ? Mat.ROOTS : Mat.EARTH);
                for (int u = NEAR; u < FAR; u++) if (u < 10 || u > 12) hole(p, u, 0);
            }
            default -> { // three walls with a slot in each
                int side = -2;
                for (int u : new int[]{15, 12, 9}) {
                    p.box(u, u, 0, ROOF - 1, -IN, IN, Mat.WALL);
                    p.box(u, u, 2, 2, side - 1, side + 1, Mat.TRIM);
                    hole(p, u, side);
                    side = -side;
                }
                p.put(13, 0, -2, Mat.LAMP);
                p.put(10, 0, 2, Mat.LAMP);
            }
        }
    }

    private static void dark(Pen p, int piece, SplittableRandom r) {
        p.box(NEAR, FAR - 1, 3, ROOF - 1, -IN, IN, Mat.WALL); // a low roof
        switch (piece) {
            case 0 -> { // from side to side
                int side = 3;
                for (int u = 15; u >= 9; u -= 2) {
                    p.box(u, u, 0, 2, -IN, IN, Mat.WALL);
                    p.box(u, u, 0, 2, side, side, Mat.AIR);
                    side = -side;
                }
                p.put(16, 3, 0, Mat.LAMP);
                p.put(8, 3, 0, Mat.LAMP);
            }
            case 1 -> { // a wood of pillars, and holes to step in
                for (int u = 8; u <= 16; u++) for (int v = -IN; v <= IN; v++) {
                    if ((u + v & 1) == 0 && Math.abs(v) < 3 && u != 16 && u != 8) p.box(u, u, 0, 2, v, v, u % 4 == 0 ? Mat.TRIM : Mat.WALL);
                    else if (r.nextInt(5) == 0 && u > 8 && u < 16) {
                        p.put(u, -2, v, Mat.FOOTING);
                        p.put(u, -1, v, Mat.AIR);
                    }
                }
                p.box(12, 12, 0, 2, -1, 1, Mat.WALL);
                p.put(12, 3, 2, Mat.LAMP);
            }
            default -> maze(p, r);
        }
    }

    /** Five rooms by three, joined into a maze. */
    private static void maze(Pen p, SplittableRandom r) {
        p.box(8, 16, 0, 2, -IN, IN, Mat.WALL);
        p.box(NEAR, NEAR, 0, 2, -IN, IN, Mat.WALL);
        boolean[][] seen = new boolean[5][3];
        List<int[]> path = new java.util.ArrayList<>(List.of(new int[]{4, 1}));
        seen[4][1] = true;
        p.box(16, 16, 0, 2, 0, 0, Mat.AIR);
        while (!path.isEmpty()) {
            int[] at = path.getLast();
            List<int[]> on = new java.util.ArrayList<>();
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int a = at[0] + d[0], b = at[1] + d[1];
                if (a >= 0 && a < 5 && b >= 0 && b < 3 && !seen[a][b]) on.add(new int[]{a, b});
            }
            if (on.isEmpty()) {
                path.removeLast();
                continue;
            }
            int[] to = on.get(r.nextInt(on.size()));
            seen[to[0]][to[1]] = true;
            int u = 8 + 2 * to[0], v = 2 * to[1] - 2, mu = 8 + at[0] + to[0], mv = at[1] + to[1] - 2;
            p.box(u, u, 0, 2, v, v, Mat.AIR);
            p.box(mu, mu, 0, 2, mv, mv, Mat.AIR);
            path.add(to);
        }
        p.box(NEAR, NEAR, 0, 2, 0, 0, Mat.AIR);
        p.put(12, 3, 0, Mat.LAMP);
    }

    private static void foul(Pen p, int piece, SplittableRandom r) {
        Mat of = piece == 0 ? Mat.MAGMA : piece == 1 ? Mat.ICE : Mat.SPORES;
        for (int s = -1; s <= 1; s += 2) { // what comes of it has reached the door
            p.put(FAR + 1, -1, s * 2, of);
            p.put(FAR, 0, s * 3, of);
            p.put(FAR, 1, s * 3, of);
        }
        for (int u = NEAR; u < FAR; u++) for (int v = -IN; v <= IN; v++) {
            if (piece == 0 ? (u + v) % 3 != 0 : r.nextInt(4) > 0) p.put(u, -1, v, of);
            if (piece == 1 && Math.abs(v) >= 2 && r.nextInt(3) == 0) for (int y = ROOF - 1, n = 1 + r.nextInt(3); n > 0; n--) p.put(u, y--, v, Mat.ICE); // icicles
            if (Math.abs(v) == SitePlan.WIDE - 1 && r.nextInt(3) == 0) p.put(u, 0, v, of);
        }
        // Two screens, so that nobody runs straight through.
        for (int s = -1; s <= 1; s += 2) {
            int u = 12 + 2 * s;
            p.box(u, u, 0, 3, s > 0 ? -IN : 0, s > 0 ? 0 : IN, piece == 1 ? Mat.ICE : Mat.WALL);
            p.put(u, 1, s > 0 ? -2 : 2, of);
        }
        if (piece == 2) for (int v = -2; v <= 2; v += 4) { // stalks with caps
            p.box(12, 12, 0, 2, v, v, Mat.ROOTS);
            p.box(11, 13, 3, 3, v, v, Mat.SPORES);
            p.box(12, 12, 3, 3, v - 1, v + 1, Mat.SPORES);
        }
    }

    private static void door(Pen p, int piece) {
        switch (piece) {
            case 0 -> { // a slab across the whole passage, in a frame
                p.box(11, 12, 0, ROOF - 1, -IN, IN, Mat.GATE);
                for (int u = 10; u <= 13; u += 3) {
                    for (int s = -1; s <= 1; s += 2) p.box(u, u, 0, ROOF - 1, s * 3, s * 3, Mat.TRIM);
                    p.box(u, u, ROOF - 1, ROOF - 1, -IN, IN, Mat.TRIM);
                }
                for (int s = -1; s <= 1; s += 2) p.put(12, 1, s, Mat.METAL); // its rings
            }
            case 1 -> { // a boulder that was rolled in
                p.box(12, 12, 0, ROOF - 1, -IN, IN, Mat.WALL);
                for (int u = 9; u <= 15; u++) for (int y = 0; y < ROOF; y++) for (int v = -IN; v <= IN; v++)
                    if (Math.hypot(Math.hypot(u - 12, y - 2), v) <= 3.1) p.put(u, y, v, Mat.BOULDER);
            }
            default -> { // the lintels of a great door, fallen against each other
                p.box(11, 11, 0, ROOF - 1, -IN, IN, Mat.WALL);
                for (int v = -IN; v <= IN; v++) for (int y = 0; y < ROOF; y++) {
                    if (Math.abs(v - y + 1) <= 1) p.put(13, y, v, Mat.GATE);
                    if (Math.abs(v + y - 1) <= 1) p.put(12, y, v, Mat.TRIM);
                }
                p.box(14, 14, 0, 0, -3, -2, Mat.GATE);
            }
        }
    }

    private static void guarded(Pen p, int piece) {
        for (int s = -1; s <= 1; s += 2) { // two lamps before the gate, still lit: this is the front
            p.put(FAR + 1, -1, s * 4, Mat.FOOTING);
            p.box(FAR + 1, FAR + 1, 0, 2, s * 4, s * 4, Mat.TRIM);
            p.put(FAR + 1, 3, s * 4, Mat.LIGHT);
        }
        switch (piece) {
            case 0 -> { // columns to slip behind
                for (int u = 8; u <= 16; u += 4) for (int s = -1; s <= 1; s += 2) {
                    p.box(u, u, 0, ROOF - 1, s * 3, s * 3, Mat.WALL);
                    p.put(u, 0, s * 3, Mat.TRIM);
                    p.put(u, 3, s * 3, Mat.LIGHT);
                }
                for (int u = NEAR; u < FAR; u++) p.put(u, -1, 0, Mat.TRIM);
            }
            case 1 -> { // a den, with what it has eaten
                int[][] bones = {{8, 3}, {9, 3}, {9, -3}, {12, 3}, {13, -3}, {14, -3}, {15, 3}, {16, -3}};
                for (int i = 0; i < bones.length; i++) p.box(bones[i][0], bones[i][0], 0, i % 3, bones[i][1], bones[i][1], Mat.BONE);
                for (int u = 10; u <= 12; u++) for (int v = -1; v <= 1; v++) p.put(u, -1, v, Mat.ROOTS);
                p.put(12, ROOF, 0, Mat.LIGHT);
            }
            default -> { // a gatehouse: low walls to crouch behind, and an alcove each side
                p.box(14, 14, 0, 0, -3, -2, Mat.TRIM);
                p.box(12, 12, 0, 0, 2, 3, Mat.TRIM);
                p.box(9, 9, 0, 0, -3, -2, Mat.TRIM);
                for (int s = -1; s <= 1; s += 2) p.put(11, 2, s * SitePlan.WIDE, Mat.LIGHT);
                p.box(13, 13, ROOF - 1, ROOF - 1, -IN, IN, Mat.TRIM);
                p.box(10, 10, ROOF - 1, ROOF - 1, -IN, IN, Mat.TRIM);
            }
        }
    }

    // ---- what ruin it is ---------------------------------------------------------------------------------------

    /** What stands over the heart, so that each ruin is known from far off. The heart's front looks to +x, and its back has no arm. */
    private static void dress(Site.Kind kind, Pen p, long seed) {
        int top = SitePlan.HIGH;
        switch (kind) {
            case STONES -> { // four gates of standing stones on a stepped mound, one of them fallen
                for (int x = -5; x <= 5; x++) for (int z = -5; z <= 5; z++) if (Math.hypot(x, z) < 6) p.put(x, top + 1, z, Math.abs(Math.hypot(x, z) - 3) < 0.5 ? Mat.TRIM : Mat.WALL);
                for (int side = 0; side < 4; side++) {
                    Pen q = new Pen(p.out, (p.quarter + side) % 4);
                    boolean fell = side == 1;
                    for (int s = -1; s <= 1; s += 2) {
                        q.box(5, 5, top + 1, top + (fell && s > 0 ? 3 : 6), s * 2, s * 2, Mat.WALL);
                        q.put(5, top + 4, s * 2, fell && s > 0 ? Mat.AIR : Mat.TRIM);
                    }
                    if (fell) q.box(4, 4, top + 2, top + 2, 1, 4, Mat.WALL);
                    else {
                        q.box(5, 5, top + 7, top + 7, -3, 3, Mat.WALL);
                        q.put(5, top + 8, 0, Mat.TRIM);
                    }
                }
                p.box(0, 0, top + 2, top + 3, 0, 0, Mat.TRIM);
                p.put(0, top + 4, 0, Mat.LIGHT);
            }
            case HALL -> { // a long gable, its ridge broken, with columns before the gate
                for (int x = -SitePlan.HEART; x <= SitePlan.HEART; x++) for (int k = 0; k <= 6; k++) {
                    boolean gone = x > -2 && x < 3 && k > 3 - Math.abs(x) % 2;
                    if (gone) continue;
                    for (int s = -1; s <= 1; s += 2) {
                        int z = s * (SitePlan.HEART + 1 - k);
                        p.put(x, top + k, z, Mat.STEP, s > 0 ? 3 : 1);
                        if (Math.abs(x) == SitePlan.HEART) for (int y = top + 1; y < top + k; y++) p.put(x, y, z, Mat.WALL);
                    }
                }
                for (int x = -SitePlan.HEART; x <= SitePlan.HEART; x += 2 * SitePlan.HEART) {
                    p.box(x, x, top + 1, top + 6, 0, 0, Mat.WALL);
                    p.put(x, top + 3, 0, Mat.LIGHT);
                    p.put(x, top + 7, 0, Mat.TRIM);
                }
            }
            case WRECK -> { // the hull somebody built their shelter under
                for (int x = -9; x <= 8; x++) {
                    double along = (x + 9) / 17.0, r = 5.2 * Math.sqrt(Math.min(1, along * 2.4 + 0.08));
                    for (int y = 0; y <= 6; y++) for (int z = -6; z <= 6; z++) {
                        double far = Math.hypot(y * 1.05, z);
                        if (far > r || far <= r - 1.2 && y > 0) continue;
                        if (along > 0.55 && along < 0.68 && y > 2) continue; // where its back broke
                        boolean port = y == 2 && Math.floorMod(x, 3) == 0;
                        p.put(x, top + 1 + y, z, port ? Mat.GLASS : Math.floorMod(x, 6) == 0 || y == 0 ? Mat.BAND : Mat.HULL);
                    }
                }
                for (int k = 0; k < 5; k++) p.box(3 + k, 7 + k / 2, top + 6 + k, top + 6 + k, 0, 0, k == 4 ? Mat.BAND : Mat.HULL); // the fin
                for (int s = -1; s <= 1; s += 2) { // an engine each side, one still warm
                    p.box(5, 10, top + 1, top + 3, s * 6 - 1, s * 6 + 1, Mat.BAND);
                    p.box(10, 10, top + 2, top + 2, s * 6, s * 6, s > 0 ? Mat.LIGHT : Mat.GLASS);
                }
            }
            case BONES -> { // what it was dug out under: the ribs of something, and its skull over the gate
                for (int x = -6; x <= 3; x += 3) for (int s = -1; s <= 1; s += 2) {
                    double wide = 8.4 - Math.abs(x + 1) * 0.3, tall = 12 - Math.abs(x + 1) * 0.4;
                    double end = (x == -3 && s > 0) ? 1.2 : 2.1;
                    for (int i = 0; i <= 44; i++) {
                        double a = i / 44.0 * end;
                        int y = (int) Math.round(tall * StrictMath.cos(a * 0.75)), z = (int) Math.round(wide * StrictMath.sin(Math.min(1.57, a)));
                        if (y >= top + 1 || Math.abs(z) > SitePlan.HEART + 1) p.put(x, Math.max(y, 0), s * z, Mat.BONE);
                    }
                }
                for (int x = -11; x <= 6; x++) p.put(x, x < -6 ? 12 + x + 6 : 12, 0, Mat.BONE); // the spine, going down behind
                for (int x = -11; x <= 6; x += 2) p.put(x, x < -6 ? 13 + x + 6 : 13, 0, Mat.BONE);
                for (int x = 6; x <= 11; x++) { // the skull
                    int half = x < 9 ? 3 : 2, high = x < 9 ? 12 : 10;
                    for (int y = ROOF + 2; y <= high; y++) for (int z = -half; z <= half; z++) {
                        boolean shell = y == high || y == ROOF + 2 || Math.abs(z) == half || x == 11;
                        boolean socket = x >= 7 && x <= 8 && y >= 9 && y <= 10 && Math.abs(z) == half;
                        if (socket) p.put(x, y, z == half ? half - 1 : -half + 1, Mat.LIGHT);
                        else if (shell) p.put(x, y, z, Mat.BONE);
                    }
                }
                for (int z = -2; z <= 2; z += 2) p.put(11, ROOF + 1, z, Mat.BONE);
            }
            case TOWER -> { // a broken tower with its lamp still burning
                for (int y = top + 1; y <= top + 15; y++) for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) {
                    double far = Math.hypot(x, z);
                    if (far > 4.3 || far <= 3.2) continue;
                    if (y > top + 9 && x + z > (top + 15 - y) / 2) continue;
                    boolean slit = (x == 0 || z == 0) && (y - top) % 5 == 3;
                    if (!slit) p.put(x, y, z, (y - top) % 5 == 0 ? Mat.TRIM : Mat.WALL);
                }
                p.box(-1, 1, top + 10, top + 10, -1, 1, Mat.WALL);
                p.box(-3, -2, top + 10, top + 10, -1, 1, Mat.WALL);
                p.put(0, top + 11, 0, Mat.TRIM);
                p.put(0, top + 12, 0, Mat.LIGHT);
            }
            default -> { // IDOL: a great face over the gate
                for (int y = top + 1; y <= top + 11; y++) for (int x = -4; x <= 5; x++) for (int z = -5; z <= 5; z++) {
                    double round = Math.max(0, Math.abs(z) - 3.5) + Math.max(0, y - top - 9) + Math.max(0, -x - 2.5);
                    boolean in = x > -3 && x < 4 && Math.abs(z) < 4 && y < top + 10;
                    if (round > 1.6 || in) continue;
                    p.put(x, y, z, y == top + 11 ? Mat.TRIM : Mat.WALL);
                }
                for (int z = -4; z <= 4; z++) p.put(6, top + 8, z, Mat.TRIM); // brow
                for (int y = top + 4; y <= top + 7; y++) p.put(6, y, 0, Mat.WALL); // nose
                p.box(6, 6, top + 4, top + 4, -1, 1, Mat.WALL);
                p.box(6, 6, top + 2, top + 2, -3, 3, Mat.TRIM); // lip
                p.box(5, 5, top + 1, top + 1, -2, 2, Mat.AIR);
                for (int s = -1; s <= 1; s += 2) { // eyes, lit from behind, and ears
                    p.box(5, 5, top + 6, top + 7, s > 0 ? 2 : -3, s > 0 ? 3 : -2, Mat.AIR);
                    p.box(4, 4, top + 6, top + 7, s > 0 ? 2 : -3, s > 0 ? 3 : -2, Mat.LIGHT);
                    p.box(0, 1, top + 4, top + 8, s * 6, s * 6, Mat.TRIM);
                }
                for (int z = -4; z <= 4; z += 2) p.box(0, 0, top + 12, top + 12 + (z == 0 ? 1 : 0), z, z, Mat.TRIM); // crown
            }
        }
    }

    /** By place, for whoever asks what stands where. */
    static Map<At, Cell> with(Map<At, Cell> site, Map<At, Cell> change) {
        Map<At, Cell> out = new HashMap<>(site);
        out.putAll(change);
        return out;
    }
}
