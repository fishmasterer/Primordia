package dev.primordia.core.galaxy;

import java.util.List;

/** Builds a {@link Site} block by block. The same site always comes out the same, whichever part of it is asked for. */
public final class SiteShapes {
    private SiteShapes() {}

    /** What a block of a site is; the world picks the block. */
    public enum Role {
        WALL, TRIM, LIGHT, BONE,
        /** A stair of the wall's kind that climbs east, before the site is turned. */
        STEP,
        /** A ship's hull, its darker bands and its windows. */
        HULL, BAND, GLASS,
        /** Where the find lies. */
        CHEST,
        /** Dug out or cleared. */
        AIR,
        /** A wall that goes on down until it meets the ground. */
        FOOTING,
        /** Clear ice, or amber on a hot world. */
        ICE,
        /** Soil a garden grows in, and the one plant it grows that the planet has nowhere else. */
        SOIL, PLANT,
        /** Water at the foot of a well, or magma on a hot world. */
        FLUID,
        /** The planet's own sea, where a sunk hull lies. */
        SEA,
        /** One of the planet's own ores. */
        ORE,
        /** Planks, posts and worn copper: a mine's props, a hull, an observatory's ring. */
        WOOD, POST, METAL,
        /** A thin bright rod, a lander's antenna. */
        ROD,
        /** The planet's rock, where there is none: a tunnel's lining through a cave. What is there already stays. */
        FILL,
        /** The block a player right-clicks to work a find that does something ({@code FindRules}). */
        USE,
        /** Sand that sends up bubbles, and the bubbles, wherever there is water to hold them: a diver can breathe there. */
        VENT, BUBBLES
    }

    @FunctionalInterface
    public interface Sink {
        /** y 0 is the first block above the ground at the site's middle. Later blocks replace earlier ones. */
        void put(int x, int y, int z, Role role);
    }

    public static void build(Site site, Sink out) {
        Sink turned = (x, y, z, role) -> {
            switch (site.turn()) {
                case 0 -> out.put(x, y, z, role);
                case 1 -> out.put(-z, y, x, role);
                case 2 -> out.put(-x, y, -z, role);
                default -> out.put(z, y, -x, role);
            }
        };
        switch (site.kind()) {
            case STONES -> stones(site.seed(), turned);
            case HALL -> hall(site.seed(), turned);
            case WRECK -> wreck(site.seed(), turned);
            case VAULT -> vault(turned);
            case BONES -> bones(site.seed(), turned);
            case TOWER -> tower(site.seed(), turned);
            case OBSERVATORY -> observatory(site.seed(), turned);
            case WELL -> well(turned);
            case GARDEN -> garden(site.seed(), turned);
            case IDOL -> idol(site.seed(), turned);
            case CAUSEWAY -> causeway(site.seed(), turned);
            case BEACON -> beacon(turned);
            case MINE -> mine(site.seed(), turned);
            case RING -> ring(site.seed(), turned);
            case ICE_TOMB -> iceTomb(site.seed(), turned);
            case ARCHIVE -> archive(site.seed(), turned);
            case DOCK -> dock(site.seed(), turned);
            case PROBE -> probe(turned);
            case DOME -> dome(site.seed(), turned);
            case SHELL -> shell(site.seed(), turned);
            case VENTS -> vents(site.seed(), turned);
        }
    }

    /**
     * Where the block of a role stands on a site, turned, from its middle with y 0 the first block above the ground; the
     * first of them if there are several, or null if there is none. A find's chest and its working block are one each.
     */
    public static int[] where(Site site, Role role) {
        int[][] found = {null};
        build(site, (x, y, z, r) -> {
            if (r == role && found[0] == null) found[0] = new int[]{x, y, z};
            else if (r != role && found[0] != null && found[0][0] == x && found[0][1] == y && found[0][2] == z) found[0] = null; // built over
        });
        return found[0];
    }

    /** 0 to 1, the same for the same place on the same site. */
    private static double worn(long seed, int x, int y, int z) {
        long h = seed + x * 0x9E3779B97F4A7C15L + y * 0xC2B2AE3D27D4EB4FL + z * 0x165667B19E3779F9L;
        h = (h ^ h >>> 30) * 0xBF58476D1CE4E5B9L;
        h = (h ^ h >>> 27) * 0x94D049BB133111EBL;
        return ((h ^ h >>> 31) >>> 11) * 0x1.0p-53;
    }

    private static void stones(long seed, Sink out) {
        int n = 12, first = (int) (worn(seed, 5, 5, 5) * n);
        for (int x = -9; x <= 9; x++) for (int z = -9; z <= 9; z++) { // a paved floor, cut into the slope or built out from it
            double far = Math.hypot(x, z);
            if (far > 8.6) continue;
            out.put(x, -1, z, Role.FOOTING);
            for (int y = 0; y <= 7; y++) out.put(x, y, z, Role.AIR);
        }
        int[][] at = new int[n][];
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * (i + 0.5) / n;
            at[i] = new int[]{(int) Math.round(StrictMath.cos(a) * 10.5 - 0.5), (int) Math.round(StrictMath.sin(a) * 10.5 - 0.5)};
        }
        for (int i = 0; i < n; i++) {
            int x = at[i][0], z = at[i][1], k = Math.floorMod(i - first, n);
            boolean capped = k < 6; // half the ring still has its lintels, in pairs
            if (!capped && worn(seed, i, 1, 0) < 0.35) { // fallen outward
                boolean alongX = Math.abs(x) > Math.abs(z);
                int way = (alongX ? x : z) < 0 ? -1 : 1;
                for (int l = 0; l < 5; l++) for (int w = 0; w < 2; w++) out.put(x + (alongX ? way * (l - 3) : w), 0, z + (alongX ? w : way * (l - 3)), l == 3 ? Role.TRIM : Role.WALL);
                continue;
            }
            int h = capped ? 8 : 5 + (int) (worn(seed, i, 0, 0) * 5);
            for (int w = 0; w < 4; w++) {
                int px = x + w % 2, pz = z + w / 2, top = capped ? h : h - (int) (worn(seed, i, 2, w) * 2.6);
                out.put(px, 0, pz, Role.FOOTING);
                for (int y = 1; y < top; y++) out.put(px, y, pz, y == 5 ? Role.TRIM : Role.WALL);
            }
            if (capped && k % 2 == 1) { // the lintel from the stone before it to this one
                int[] b = at[Math.floorMod(i - 1, n)];
                int steps = Math.max(Math.abs(b[0] - x), Math.abs(b[1] - z));
                for (int t = 0; t <= steps; t++) for (int w = 0; w < 4; w++)
                    out.put(x + Math.round((b[0] - x) * t / (float) steps) + w % 2, 8, z + Math.round((b[1] - z) * t / (float) steps) + w / 2, Role.WALL);
            }
        }
        for (int x = -6; x <= 6; x++) for (int z = -6; z <= 6; z++) { // a ring in the floor, and the altar's two steps
            double far = Math.hypot(x, z);
            if (Math.abs(far - 5.8) < 0.5) out.put(x, -1, z, x == 0 || z == 0 ? Role.LIGHT : Role.TRIM);
            if (far < 3.3) out.put(x, 0, z, Role.FOOTING);
            if (far < 1.5) out.put(x, 1, z, x == 0 && z == 0 ? Role.TRIM : Role.WALL);
        }
        for (int s = -1; s <= 1; s += 2) for (int y = 1; y <= 3; y++) out.put(s * 2, y, 0, y == 3 ? Role.LIGHT : Role.TRIM);
        out.put(0, 2, 0, Role.CHEST);
    }

    private static void hall(long seed, Sink out) {
        int w = 10, d = 6;
        for (int x = -w; x <= w; x++) for (int z = -d; z <= d; z++) {
            out.put(x, 0, z, Role.FOOTING);
            boolean wall = Math.abs(x) == w || Math.abs(z) == d, door = x == w && Math.abs(z) <= 1;
            // Broken along its length in slow waves, and tallest at the corners.
            double left = 0.45 + 0.35 * StrictMath.sin((x * 0.55 + z * 0.8) + worn(seed, 0, 0, 0) * 6) + (Math.abs(x) == w && Math.abs(z) == d ? 0.6 : 0);
            int h = !wall || door ? 0 : Math.max(1, (int) Math.round(6 * Math.min(1, left + 0.25 * (worn(seed, x, 0, z) - 0.5))));
            for (int y = 1; y <= 7; y++) out.put(x, y, z, y <= h ? (y == 4 ? Role.TRIM : Role.WALL) : Role.AIR);
            if (!wall && (x + z & 1) == 0 && Math.abs(z) <= 1) out.put(x, 0, z, Role.TRIM);
        }
        for (int x = -6; x <= 6; x += 4) for (int s = -1; s <= 1; s += 2) {
            int h = worn(seed, x, 9, s) < 0.3 ? 2 : 6;
            for (int y = 1; y <= h; y++) out.put(x, y, s * 3, y == 1 || y == 6 ? Role.TRIM : Role.WALL);
            if (h == 6) out.put(x, 7, s * 3, Role.LIGHT);
        }
        for (int z = -1; z <= 1; z++) out.put(-8, 1, z, Role.TRIM);
        out.put(-8, 2, 0, Role.CHEST);
    }

    /** Nose down in the ground, its tail in the air, its back broken open. */
    private static void wreck(long seed, Sink out) {
        for (int x = -18; x <= 16; x++) {
            double along = (x + 18) / 34.0, r = 5.4 * Math.sqrt(Math.min(1, along * 2.6 + 0.05)) * (along > 0.75 ? 1 - 0.9 * (along - 0.75) : 1);
            int mid = middle(x), span = (int) Math.ceil(r);
            for (int y = -span; y <= span; y++) for (int z = -span; z <= span; z++) {
                double far = Math.sqrt(y * y * 1.35 + z * z);
                if (far > r) continue;
                boolean shell = far > r - 1.2;
                boolean split = y > 0 && along > 0.42 && along < 0.62 - 0.03 * Math.abs(z) + 0.05 * worn(seed, 0, y, z); // where its back broke
                boolean holed = shell && worn(seed, x / 2, y / 2, z / 2) < 0.06 + 0.3 * Math.max(0, along - 0.7);
                if (split || holed || !shell) out.put(x, mid + y, z, y == -2 && !shell ? Role.BAND : Role.AIR);
                else if (x >= -15 && x <= -12 && y >= 1) out.put(x, mid + y, z, x % 2 == 0 || z == 0 ? Role.HULL : Role.GLASS);
                else out.put(x, mid + y, z, Math.floorMod(x, 7) == 0 || Math.abs(y) < 1 && far > r - 0.8 ? Role.BAND : Role.HULL);
            }
        }
        for (int s = -1; s <= 1; s += 2) {
            int span = s > 0 ? 11 : 6; // one wing has snapped off, and lies beside it
            for (int k = 0; k < span; k++) for (int x = 2 + k * 3 / 4; x <= 10 + k / 3; x++)
                if (k < span - 2 || worn(seed, x, 3, s * k) > 0.4) out.put(x, middle(x) - (s > 0 ? k / 3 : -k / 4), s * (5 + k), x == 2 + k * 3 / 4 ? Role.BAND : Role.HULL);
            for (int x = 12; x <= 19; x++) for (int y = -1; y <= 1; y++) for (int z = 3; z <= 5; z++) { // an engine each side of the tail
                boolean core = y == 0 && z == 4;
                if (!(core && x >= 18)) out.put(x, middle(x) + y, s * z, core ? x == 17 ? Role.LIGHT : Role.BAND : x >= 18 ? Role.BAND : Role.HULL);
            }
        }
        for (int k = 0; k < 7; k++) for (int x = 9 + k; x <= 15 + k / 2; x++) out.put(x, middle(x) + 4 + k, 0, x == 9 + k ? Role.BAND : Role.HULL); // the fin
        for (int k = 0; k < 5; k++) for (int x = 0; x <= 5 - k; x++) out.put(x - 1, 0, -13 - k, k == 0 ? Role.BAND : Role.HULL);
        for (int i = 0; i < 12; i++) { // what fell off on the way in
            int x = (int) (worn(seed, i, 7, 1) * 26) - 10, z = (int) (worn(seed, i, 7, 2) * 9) + 7;
            out.put(x, 0, i % 2 == 0 ? z : -z, i % 3 == 0 ? Role.BAND : Role.HULL);
        }
        int floor = middle(-6) - 2; // the hold, with the find at its low end
        for (int x = -8; x <= 1; x++) for (int z = -2; z <= 2; z++) {
            int at = Math.max(floor, middle(x) - 2);
            out.put(x, at, z, Role.BAND);
            for (int y = 1; y <= 3; y++) if (y < 3 || x > -5) out.put(x, at + y, z, Role.AIR);
        }
        out.put(-8, middle(-8) - 1, 0, Role.CHEST);
        out.put(-8, middle(-8) - 2, 0, Role.BAND);
        out.put(-8, middle(-8) - 1, -2, Role.LIGHT);
    }

    /** How high the middle of the wreck lies, along its length. */
    private static int middle(int x) {
        return Math.round(1.6f + x * 0.19f);
    }

    /** A stair from its mouth in the east down to a room under the middle. */
    private static void vault(Sink out) {
        int deep = -11, w = 5;
        for (int x = -w - 1; x <= w + 1; x++) for (int z = -w - 1; z <= w + 1; z++) for (int y = deep - 1; y <= deep + 6; y++) {
            boolean shell = Math.abs(x) > w || Math.abs(z) > w || y < deep || y > deep + 5;
            out.put(x, y, z, shell ? y == deep + 2 ? Role.TRIM : Role.WALL : Role.AIR);
        }
        for (int s = -1; s <= 1; s += 2) for (int t = -1; t <= 1; t += 2) for (int y = deep; y <= deep + 5; y++)
            out.put(s * 3, y, t * 3, y == deep + 3 ? Role.LIGHT : Role.TRIM);
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) out.put(x - 1, deep, z, x == 0 && z == 0 ? Role.TRIM : Role.WALL);
        out.put(-1, deep + 1, 0, Role.CHEST);
        // The stair: one down for each step in, walled all round. The room's own wall is opened where it comes in.
        for (int x = w + 1; x <= 16; x++) {
            int floor = Math.min(0, deep + (x - w - 1));
            for (int z = -2; z <= 2; z++) for (int y = floor - 1; y <= Math.min(floor + 4, 0); y++) {
                boolean open = Math.abs(z) <= 1 && y >= floor && y < floor + 4;
                out.put(x, y, z, open ? Role.AIR : Role.WALL);
            }
            for (int z = -1; z <= 1; z++) {
                out.put(x, floor - (floor == 0 ? 1 : 0), z, floor == 0 ? Role.WALL : Role.STEP);
                for (int y = 1; y <= 4; y++) if (floor + 3 >= y || floor >= -4) out.put(x, y, z, Role.AIR);
            }
        }
        for (int z = -2; z <= 2; z++) for (int x = 14; x <= 20; x++) { // out before the gate, on a floor of its own, and up again where the ground is higher
            if (x <= 17) out.put(x, -1, z, Role.FOOTING);
            for (int y = Math.max(0, x - 17); y <= 5; y++) out.put(x, y, z, Role.AIR);
        }
        for (int s = -1; s <= 1; s += 2) for (int x = 12; x <= 16; x += 4) { // the gate
            out.put(x, 0, s * 2, Role.FOOTING);
            for (int y = 1; y <= 4; y++) out.put(x, y, s * 2, y == 4 ? Role.LIGHT : Role.WALL);
        }
        for (int z = -2; z <= 2; z++) out.put(16, 5, z, Role.TRIM);
    }

    /** Lying where it fell, half sunk: you can walk in under the ribs, to the skull. */
    private static void bones(long seed, Sink out) {
        for (int x = -9; x <= 21; x++) { // the spine, sinking to the tail and swinging aside
            int y = spine(x), z = x < 8 ? 0 : (x - 7) * (x - 7) / 26;
            for (int w = 0; w < (x < 12 ? 2 : 1); w++) out.put(x, y - w, z, Role.BONE);
            if (x % 2 == 0 && x < 16) for (int k = 1; k <= (x < 6 ? 3 : 2) - Math.abs(x) / 8; k++) out.put(x + k / 2, y + k, z, Role.BONE);
        }
        for (int x = -7; x <= 9; x += 2) for (int s = -1; s <= 1; s += 2) { // ribs, down into the ground
            if (worn(seed, x, 0, s) < 0.1) continue;
            double wide = 8.5 - Math.abs(x) * 0.42, tall = spine(x) + 2;
            double end = worn(seed, x, 1, s) < 0.25 ? 1.6 : 2.9;
            for (int i = 0; i <= 40; i++) {
                double a = i / 40.0 * end;
                int y = (int) Math.round(spine(x) - tall / 2 * (1 - StrictMath.cos(a)) * 1.1), z = (int) Math.round(wide * StrictMath.sin(a));
                out.put(x - (int) (a * 0.8), y, s * z, Role.BONE);
            }
        }
        for (int s = -1; s <= 1; s += 2) { // the forelegs, flung out
            for (int i = 0; i <= 7; i++) out.put(-8 + i / 3, Math.max(0, 6 - i), s * (3 + i), Role.BONE);
            for (int i = 0; i <= 5; i++) out.put(-6 - i, 0, s * (10 + i / 3), Role.BONE);
            for (int t = -1; t <= 1; t++) for (int i = 0; i < 2; i++) out.put(-12 - i, 0, s * (12 + t * (1 + i)), Role.BONE);
        }
        // The skull, chin on the ground: brow, cheeks and a long snout, all hollow.
        for (int x = -22; x <= -10; x++) {
            boolean snout = x < -16;
            int half = snout ? 2 + (x + 22) / 4 : x > -12 ? 3 : 4, top = snout ? 3 + (x + 22) / 3 : x > -12 ? 6 : 8;
            for (int z = -half; z <= half; z++) for (int y = 0, brow = top - Math.max(0, Math.abs(z) - half + 2); y <= brow; y++) {
                if (x == -22 && y == 0 && Math.abs(z) == half) continue;
                boolean shell = Math.abs(z) == half || y == 0 || y >= brow || x == -22;
                boolean socket = Math.abs(z) >= half - 1 && x >= -16 && x <= -13 && y >= 4 && y <= 6 && !(x == -16 && y == 6);
                boolean gape = snout && y == 2, nose = x == -22 && y == top - 1 || snout && x < -20 && y == top && Math.abs(z) == 1;
                boolean tooth = gape && Math.abs(z) == half && x % 2 == 0;
                out.put(x, y, z, tooth || shell && !socket && !gape && !nose ? Role.BONE : Role.AIR);
            }
        }
        for (int s = -1; s <= 1; s += 2) for (int i = 0; i <= 8; i++) { // horns, swept back and up
            out.put(-12 + i * 3 / 4, 7 + i * i / 14, s * (4 + (i + 1) / 2), Role.BONE);
            if (i < 5) out.put(-12 + i * 3 / 4, 8 + i * i / 14, s * (4 + (i + 1) / 2), Role.BONE);
        }
        for (int z = -1; z <= 1; z++) for (int y = 1; y <= 3; y++) for (int x = -11; x <= -10; x++) out.put(x, y, z, Role.AIR); // in through the throat
        out.put(-15, 1, 0, Role.CHEST);
        out.put(-14, 7, 0, Role.LIGHT);
    }

    private static int spine(int x) {
        return x < -4 ? 8 + (x + 4) / 3 : x < 6 ? 8 : Math.max(0, 8 - (x - 4) / 2);
    }

    private static void tower(long seed, Sink out) {
        int tall = 24;
        for (int y = 0; y <= tall; y++) {
            int r = y < 8 ? 4 : 3;
            for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
                if (Math.abs(x) == r && Math.abs(z) == r) continue;
                boolean wall = Math.abs(x) == r || Math.abs(z) == r || r - Math.abs(x) + r - Math.abs(z) <= 2;
                // The top third is broken away on one side.
                boolean gone = y > 14 && x + z > (tall - y) / 2 - 2 + 2 * worn(seed, x, 0, z);
                boolean door = x == r && Math.abs(z) <= 1 && y >= 1 && y <= 3, slit = wall && (x == 0 || z == 0) && y % 6 == 4;
                if (y == 0) out.put(x, y, z, Role.FOOTING);
                else if (y > tall - 2 && !gone && wall) out.put(x, y, z, (x + z & 1) == 0 ? Role.TRIM : Role.AIR);
                else out.put(x, y, z, wall && !gone && !door && !slit ? y == 8 ? Role.TRIM : Role.WALL : Role.AIR);
            }
        }
        // A stair of blocks winding up the inside, and the light on a post at its middle.
        int[][] round = {{2, 0}, {1, 1}, {0, 2}, {-1, 1}, {-2, 0}, {-1, -1}, {0, -2}, {1, -1}};
        for (int y = 1; y <= 13; y++) {
            int[] at = round[(y + 2) % 8];
            if (Math.abs(at[0]) + Math.abs(at[1]) > 0) out.put(at[0], y, at[1], Role.WALL);
        }
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) if (Math.abs(x) + Math.abs(z) < 4 && !(x == 1 && Math.abs(z) <= 1) && x != 2) out.put(x, 14, z, Role.WALL);
        out.put(0, 15, 0, Role.TRIM);
        out.put(0, 16, 0, Role.LIGHT);
        out.put(-1, 15, 0, Role.CHEST);
    }

    // ---- P3's twelve -------------------------------------------------------------------------------------------

    /** How far a find's working block stands from the middle, and where, before it is turned; null for one with none. */
    public static int[] use(Site.Kind kind) {
        return switch (kind) {
            case OBSERVATORY -> new int[]{0, 1, 0};
            case GARDEN -> new int[]{0, 0, 0};
            case BEACON -> new int[]{3, 1, 0};
            case ARCHIVE -> new int[]{0, 1, 0};
            default -> null;
        };
    }

    /** A ring of wall round a cracked dome, a brass ring tilted inside it, and the sight glass at its middle. */
    private static void observatory(long seed, Sink out) {
        for (int x = -8; x <= 8; x++) for (int z = -8; z <= 8; z++) {
            double far = Math.hypot(x, z);
            if (far > 7.5) continue;
            out.put(x, -1, z, far < 3 && (x + z & 1) == 0 ? Role.TRIM : Role.FOOTING);
            for (int y = 0; y <= 13; y++) {
                double shell = Math.sqrt(x * x + Math.max(0, y - 5) * Math.max(0, y - 5) + z * z);
                boolean wall = shell > 6.5 && shell <= 7.5;
                boolean crack = y >= 5 && Math.abs(z) <= 1 && x >= -3; // the slot it opened to the sky, and where it split
                boolean holed = y >= 6 && worn(seed, x, y, z) < 0.12;
                boolean door = x >= 6 && Math.abs(z) <= 1 && y <= 2, window = y == 2 && (x == 0 || z == 0) && x != 7;
                if (wall && !crack && !holed && !door && !window) out.put(x, y, z, y == 4 ? Role.TRIM : Role.WALL);
                else out.put(x, y, z, Role.AIR);
            }
        }
        // The brass ring, tilted to where some star rose, round the sight glass.
        for (int i = 0; i < 48; i++) {
            double a = Math.PI * 2 * i / 48;
            double rx = StrictMath.cos(a) * 3.6, ry = StrictMath.sin(a) * 3.6;
            out.put((int) Math.round(rx * 0.7), 4 + (int) Math.round(ry), (int) Math.round(rx * 0.7), Role.METAL);
        }
        out.put(0, 0, 0, Role.TRIM);
        out.put(0, 1, 0, Role.USE);
        for (int y = 0; y <= 2; y++) out.put(-5, y, 3, y == 2 ? Role.LIGHT : Role.TRIM);
        out.put(-5, 0, 0, Role.CHEST);
    }

    /** A square shaft twenty deep, a stair winding down its sides, and water or magma in the middle at the foot. */
    private static void well(Sink out) {
        int deep = -21;
        for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) {
            boolean wall = Math.abs(x) == 3 || Math.abs(z) == 3;
            for (int y = deep; y <= 1; y++) {
                if (y == deep) out.put(x, y, z, Role.WALL);
                else if (wall) out.put(x, y, z, y == 1 ? Role.TRIM : y == 0 ? Role.WALL : y == -1 ? Role.FOOTING : Role.WALL);
                else out.put(x, y, z, Role.AIR);
            }
            if (!wall) for (int y = 2; y <= 5; y++) out.put(x, y, z, Role.AIR);
        }
        out.put(3, 1, 0, Role.AIR); // a gap in the parapet to step in by
        out.put(3, 0, 0, Role.AIR);
        for (int s = -1; s <= 1; s += 2) { // the frame that held the rope
            for (int y = 2; y <= 5; y++) out.put(0, y, s * 3, Role.POST);
            out.put(0, 6, s * 3, Role.WOOD);
        }
        for (int z = -2; z <= 2; z++) out.put(0, 6, z, Role.WOOD);
        out.put(0, 5, 0, Role.LIGHT);
        // Round the sides, one down for each step: sixteen steps make a turn.
        int[][] side = new int[16][];
        int k = 0;
        for (int z = -2; z <= 2; z++) side[k++] = new int[]{2, z};
        for (int x = 1; x >= -2; x--) side[k++] = new int[]{x, 2};
        for (int z = 1; z >= -2; z--) side[k++] = new int[]{-2, z};
        for (int x = -1; x <= 1; x++) side[k++] = new int[]{x, -2};
        for (int i = 0; i < 19; i++) out.put(side[i % 16][0], -1 - i, side[i % 16][1], Role.WALL);
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) out.put(x, deep + 1, z, Role.FLUID);
        int[] chest = side[(19 + 7) % 16];
        out.put(chest[0], deep + 1, chest[1], Role.CHEST);
    }

    /** A walled square gone wild, a cross of paths, and an urn at its middle where the strange plant was first set. */
    private static void garden(long seed, Sink out) {
        int w = 9;
        for (int x = -w; x <= w; x++) for (int z = -w; z <= w; z++) {
            boolean wall = Math.abs(x) == w || Math.abs(z) == w, gate = x == w && Math.abs(z) <= 1;
            boolean path = !wall && (Math.abs(x) <= 0 || Math.abs(z) <= 0);
            out.put(x, -1, z, wall ? Role.FOOTING : path ? Role.TRIM : Role.SOIL);
            int h = wall && !gate ? 1 + (int) Math.round(3 * Math.min(1, 0.5 + 0.5 * StrictMath.sin(x * 0.7 + z * 0.9 + worn(seed, 0, 0, 0) * 6) + 0.3 * worn(seed, x, 1, z))) : 0;
            for (int y = 0; y <= 5; y++) out.put(x, y, z, y < h ? (y == 2 ? Role.TRIM : Role.WALL) : Role.AIR);
            if (!wall && !path && worn(seed, x, 2, z) < 0.42) out.put(x, 0, z, Role.PLANT);
        }
        for (int s = -1; s <= 1; s += 2) for (int t = -1; t <= 1; t += 2) { // four posts with lamps, at the corners of the beds
            for (int y = 0; y <= 2; y++) out.put(s * 5, y, t * 5, y == 2 ? Role.LIGHT : Role.TRIM);
        }
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) if (x != 0 || z != 0) out.put(x, 0, z, Role.PLANT);
        out.put(0, -1, 0, Role.TRIM);
        out.put(0, 0, 0, Role.USE);
        out.put(-7, 0, -7, Role.CHEST);
    }

    /** A head four storeys tall, sunk to its chin, looking east. A tunnel runs in at its left eye to a room behind it. */
    private static void idol(long seed, Sink out) {
        for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) for (int y = -7; y <= 9; y++) {
            double round = Math.max(0, Math.abs(z) - 2.5) + Math.max(0, y - 7.5) + Math.max(0, -x - 2.5);
            if (round > 1.6) continue;
            if (y < 0 && Math.abs(x) <= 3 && Math.abs(z) <= 3) out.put(x, y, z, Role.FOOTING);
            else out.put(x, y, z, y == 9 ? Role.TRIM : Role.WALL);
        }
        // Brow, nose, mouth, and the crown on top.
        for (int z = -3; z <= 3; z++) out.put(5, 7, z, Role.TRIM);
        for (int y = 2; y <= 5; y++) out.put(5, y, 0, Role.WALL);
        for (int z = -1; z <= 1; z += 2) out.put(5, 2, z, Role.WALL);
        for (int z = -2; z <= 2; z++) out.put(4, 0, z, Role.TRIM);
        for (int z = -2; z <= 2; z += 2) out.put(0, 10, z, Role.TRIM);
        for (int s = -1; s <= 1; s += 2) { // the eyes: dark hollows, a lamp deep in the right one
            for (int y = 4; y <= 5; y++) for (int x = 3; x <= 4; x++) out.put(x, y, s * 2, Role.AIR);
            out.put(2, 4, s * 2, s > 0 ? Role.AIR : Role.LIGHT);
        }
        for (int x = 0; x <= 2; x++) for (int y = 4; y <= 5; y++) out.put(x, y, 2, Role.AIR); // in at the left eye
        for (int x = -2; x <= 1; x++) for (int z = 1; z <= 3; z++) {
            out.put(x, 3, z, Role.WALL);
            for (int y = 4; y <= 6; y++) out.put(x, y, z, Role.AIR);
        }
        out.put(-2, 4, 2, Role.CHEST);
        for (int i = 0; i < 6; i++) { // bits of its crown, fallen round it
            int x = (int) (worn(seed, i, 4, 1) * 5) - 9, z = (int) (worn(seed, i, 4, 2) * 14) - 7;
            out.put(x, 0, z, Role.TRIM);
        }
    }

    /** Where a causeway's road runs, before it is turned. */
    static final int CAUSEWAY_DECK = 8, CAUSEWAY_START = -61, CAUSEWAY_END = 54;

    /**
     * A road on arches, climbing from the ground at its west end and running east until it stops in the air. Its last
     * gate stands at the broken end, with the find under it.
     */
    private static void causeway(long seed, Sink out) {
        int deck = CAUSEWAY_DECK, end = CAUSEWAY_END - (int) (worn(seed, 0, 0, 0) * 3);
        for (int x = CAUSEWAY_START; x < CAUSEWAY_START + deck; x++) { // the ramp up from the ground
            int y = x - CAUSEWAY_START;
            for (int z = -2; z <= 2; z++) {
                out.put(x, 0, z, Role.FOOTING);
                for (int f = 1; f < y; f++) out.put(x, f, z, Role.WALL);
                if (y > 0) out.put(x, y, z, Math.abs(z) == 2 ? Role.WALL : Role.STEP);
                for (int a = y + 1; a <= y + 4; a++) out.put(x, a, z, Math.abs(z) == 2 && a == y + 1 ? Role.WALL : Role.AIR);
            }
        }
        int first = CAUSEWAY_START + deck;
        List<Integer> piers = new java.util.ArrayList<>();
        for (int x = first + 5; x < end - 3; x += 12) piers.add(x);
        for (int x = first; x <= end; x++) {
            boolean broken = x > end - 3 && worn(seed, x, 0, 0) < 0.5; // its last blocks crumbling
            for (int z = -2; z <= 2; z++) {
                if (broken && Math.abs(z) == 2) continue;
                out.put(x, deck, z, Math.abs(z) <= 1 && (x & 3) == 0 ? Role.TRIM : Role.WALL);
                if (Math.abs(z) == 2 && worn(seed, x, 1, z) > 0.35) out.put(x, deck + 1, z, Role.WALL); // a broken parapet
                for (int a = deck + 1; a <= deck + 5; a++) if (Math.abs(z) < 2 || a > deck + 1) out.put(x, a, z, Role.AIR);
            }
            // Under the road: a pier, or an arch between two. Past the last pier the road hangs out over nothing.
            int near = Integer.MAX_VALUE;
            for (int p : piers) if (Math.abs(p - x) < Math.abs(near)) near = x - p;
            for (int z = -2; z <= 2; z++) {
                if (Math.abs(near) <= 1) {
                    out.put(x, 0, z, Role.FOOTING);
                    for (int y = 1; y < deck; y++) out.put(x, y, z, y == deck - 1 ? Role.TRIM : Role.WALL);
                } else if (Math.abs(near) <= 6) {
                    int m = 6 - Math.abs(near); // how far from the middle of the span
                    int soffit = (int) Math.ceil(3 + Math.sqrt(Math.max(0, 25 - m * m)));
                    for (int y = Math.min(deck - 1, soffit); y < deck; y++) out.put(x, y, z, Role.WALL);
                }
            }
        }
        for (int x = first + 23; x <= end; x += 24) gate(out, x, deck);
        int last = end - 2;
        gate(out, last, deck);
        out.put(last, deck + 1, 0, Role.CHEST);
    }

    /** A gate over a causeway's road: two posts and a lintel. */
    private static void gate(Sink out, int x, int deck) {
        for (int s = -1; s <= 1; s += 2) for (int y = deck + 1; y <= deck + 4; y++) out.put(x, y, s * 2, y == deck + 4 ? Role.LIGHT : Role.TRIM);
        for (int z = -2; z <= 2; z++) out.put(x, deck + 5, z, Role.TRIM);
    }

    /** A dais, a tall needle of stone with a cold cap, and the lamp at its foot that lights it. */
    private static void beacon(Sink out) {
        for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) {
            if (Math.abs(x) + Math.abs(z) > 6) continue;
            out.put(x, 0, z, Role.FOOTING);
            for (int y = 1; y <= 16; y++) out.put(x, y, z, Role.AIR);
        }
        for (int y = 1; y <= 14; y++) {
            int r = y <= 3 ? 1 : 0;
            for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) out.put(x, y, z, y == 3 || y == 9 ? Role.TRIM : Role.WALL);
        }
        out.put(0, 15, 0, Role.TRIM);
        out.put(3, 1, 0, Role.USE);
        out.put(-3, 1, 0, Role.CHEST);
    }

    /**
     * A timber frame over the mouth of a sloping tunnel, which runs west and down to a gallery across its end. The
     * gallery's walls show the planet's ore. The tunnel's lining is what the ground already has, and the planet's rock
     * where it crosses a cave.
     */
    private static void mine(long seed, Sink out) {
        int mouth = 9, foot = -7, back = -4;
        for (int x = back; x <= mouth + 1; x++) {
            int floor = x >= mouth ? -1 : Math.max(foot, -1 - (mouth - x + 1) / 2);
            for (int z = -2; z <= 2; z++) for (int y = floor - 1; y <= floor + 4; y++) {
                boolean in = Math.abs(z) <= 1 && y >= floor && y <= floor + 2;
                out.put(x, y, z, in ? Role.AIR : y == floor - 1 ? Role.FILL : x >= mouth - 1 && y > -1 ? Role.AIR : Role.FILL);
            }
            if ((mouth - x) % 3 == 0) { // a prop: two posts and a beam
                for (int y = floor; y <= floor + 1; y++) for (int s = -1; s <= 1; s += 2) out.put(x, y, s, Role.POST);
                for (int z = -1; z <= 1; z++) out.put(x, floor + 2, z, Role.WOOD);
            }
            for (int y = Math.max(0, floor + 3); y <= 4; y++) for (int z = -1; z <= 1; z++) out.put(x, y, z, Role.AIR);
        }
        for (int x = back - 3; x <= back; x++) for (int z = -9; z <= 9; z++) for (int y = foot - 1; y <= foot + 3; y++) { // the gallery
            boolean in = x > back - 3 && Math.abs(z) <= 8 && y >= foot && y <= foot + 2;
            boolean ore = !in && y >= foot && worn(seed, x, y, z) < 0.22;
            out.put(x, y, z, in ? Role.AIR : ore ? Role.ORE : Role.FILL);
        }
        for (int z = -8; z <= 8; z += 4) for (int y = foot; y <= foot + 1; y++) out.put(back - 1, y, z, Role.POST);
        out.put(back - 1, foot + 2, 0, Role.LIGHT);
        for (int s = -1; s <= 1; s += 2) { // the head frame, tall enough to see over the trees
            for (int y = 0; y <= 7; y++) out.put(mouth, y, s * 2, Role.POST);
            for (int y = 0; y <= 5; y++) out.put(mouth + 3 - y / 2, y, s * 2, Role.POST);
        }
        for (int z = -2; z <= 2; z++) out.put(mouth, 8, z, Role.WOOD);
        out.put(mouth, 7, 0, Role.LIGHT);
        for (int i = 0; i < 10; i++) { // the spoil heap
            int x = mouth + 2 + (int) (worn(seed, i, 6, 1) * 3), z = 3 + (int) (worn(seed, i, 6, 2) * 4);
            out.put(x, 0, z, Role.FILL);
            if (i < 4) out.put(x, 1, z, Role.FILL);
        }
        out.put(back - 2, foot, -8, Role.CHEST);
    }

    /** How far from its middle a ring's floor runs, where a fight is. */
    public static final int RING_FLOOR = 8;
    /** How far down a ring's floor is sunk. */
    public static final int RING_DEPTH = 4;

    /** A round floor sunk in the ground, rows of seats rising all round it, a rim with lamps, and a stone at the middle. */
    private static void ring(long seed, Sink out) {
        int floor = -RING_DEPTH;
        for (int x = -14; x <= 14; x++) for (int z = -14; z <= 14; z++) {
            double far = Math.hypot(x, z);
            if (far > 13.5) continue;
            if (far <= RING_FLOOR + 0.5) {
                out.put(x, floor - 1, z, Math.abs(far - 4) < 0.5 ? Role.TRIM : Role.FOOTING);
                for (int y = floor; y <= 4; y++) out.put(x, y, z, Role.AIR);
                continue;
            }
            int row = (int) Math.min(5, Math.ceil(far - RING_FLOOR - 0.5));
            int top = floor + row;
            boolean gap = x > 0 && Math.abs(z) <= 1; // the way in, down the rows
            boolean rim = far > 12.5;
            if (rim && !gap) {
                for (int y = floor; y <= 1; y++) out.put(x, y, z, y == 1 ? Role.TRIM : Role.WALL);
                for (int y = 2; y <= 4; y++) out.put(x, y, z, Role.AIR);
                continue;
            }
            for (int y = floor - 1; y <= top; y++) out.put(x, y, z, y == top ? (gap ? Role.TRIM : Role.WALL) : y == floor - 1 ? Role.FOOTING : Role.WALL);
            for (int y = top + 1; y <= 4; y++) out.put(x, y, z, Role.AIR);
        }
        for (int i = 0; i < 8; i++) { // lamps on the rim
            double a = Math.PI * 2 * (i + 0.5) / 8;
            int x = (int) Math.round(StrictMath.cos(a) * 13), z = (int) Math.round(StrictMath.sin(a) * 13);
            out.put(x, 2, z, Role.TRIM);
            out.put(x, 3, z, Role.LIGHT);
        }
        out.put(0, floor, 0, Role.TRIM);
        out.put(0, floor + 1, 0, worn(seed, 0, 1, 0) < 0.5 ? Role.TRIM : Role.BONE);
        out.put(-7, floor, 0, Role.CHEST);
    }

    /** A creature that died long ago, in a block of clear ice on a low plinth: its bones show through. */
    private static void iceTomb(long seed, Sink out) {
        for (int x = -6; x <= 6; x++) for (int z = -4; z <= 4; z++) {
            out.put(x, 0, z, Role.FOOTING);
            boolean ice = Math.abs(x) <= 5 && Math.abs(z) <= 3;
            for (int y = 1; y <= 7; y++) out.put(x, y, z, ice && y <= 6 - (Math.abs(x) == 5 || Math.abs(z) == 3 ? 1 : 0) ? Role.ICE : Role.AIR);
        }
        for (int x = -3; x <= 3; x++) out.put(x, 3 + (x == 3 ? 1 : 0), 0, Role.BONE); // its spine, lifting to the head
        for (int x = 4; x <= 4; x++) for (int y = 3; y <= 5; y++) for (int z = -1; z <= 1; z++) if (y != 4 || z != 0) out.put(x, y, z, Role.BONE);
        for (int s = -1; s <= 1; s += 2) {
            for (int x = -2; x <= 2; x += 2) out.put(x, 3, s, Role.BONE); // ribs
            out.put(-2, 2, s * 2, Role.BONE); // legs, folded under
            out.put(2, 2, s * 2, Role.BONE);
            if (worn(seed, s, 0, 0) < 0.6) out.put(-2, 1, s * 2, Role.BONE);
        }
        for (int x = -6; x >= -5; x--) out.put(x, 3, 0, Role.BONE); // its tail, coming out of the ice
        out.put(6, 1, 3, Role.TRIM);
        out.put(6, 2, 3, Role.LIGHT);
        out.put(-6, 1, -3, Role.CHEST);
    }

    /** Rows of tall stone tablets on a paved floor, most fallen or broken; the one at the middle still stands whole. */
    private static void archive(long seed, Sink out) {
        for (int x = -9; x <= 9; x++) for (int z = -9; z <= 9; z++) {
            out.put(x, 0, z, (x + z & 3) == 0 ? Role.TRIM : Role.FOOTING);
            for (int y = 1; y <= 5; y++) out.put(x, y, z, Role.AIR);
            if ((Math.abs(x) == 9 || Math.abs(z) == 9) && worn(seed, x, 0, z) < 0.55 && !(x == 9 && Math.abs(z) <= 1)) out.put(x, 1, z, Role.WALL);
        }
        for (int x = -6; x <= 6; x += 3) for (int z = -7; z <= 7; z += 3) {
            if (x == 0 && z == -1) continue; // the whole one, below
            double w = worn(seed, x, 3, z);
            if (w < 0.3) { // fallen flat, pointing east
                out.put(x, 1, z, Role.WALL);
                out.put(x + 1, 1, z, Role.WALL);
                out.put(x + 2, 1, z, w < 0.1 ? Role.TRIM : Role.WALL);
                continue;
            }
            int h = w < 0.75 ? 1 + (int) (worn(seed, x, 4, z) * 2) : 3;
            for (int y = 1; y <= h; y++) for (int dz = 0; dz <= 1; dz++) out.put(x, y, z + dz, Role.WALL);
            if (h == 3) for (int dz = 0; dz <= 1; dz++) out.put(x, 4, z + dz, Role.TRIM);
        }
        out.put(0, 1, -1, Role.TRIM);
        out.put(0, 1, 0, Role.USE);
        out.put(0, 2, 0, Role.TRIM);
        out.put(0, 2, -1, Role.TRIM);
        out.put(0, 3, 0, Role.LIGHT);
        out.put(-7, 1, 8, Role.CHEST);
    }

    /** A stone quay out over the water to the east, its mooring posts, and a hull sunk on its side beside it. */
    private static void dock(long seed, Sink out) {
        for (int x = -9; x <= 6; x++) for (int z = -3; z <= 3; z++) {
            out.put(x, -1, z, x >= -2 && (x & 3) == 0 && Math.abs(z) <= 2 ? Role.TRIM : Role.FOOTING);
            for (int y = 0; y <= 4; y++) out.put(x, y, z, Role.AIR);
            if (Math.abs(z) == 3 && (x & 3) == 2) out.put(x, 0, z, Role.POST);
        }
        for (int z = -3; z <= 3; z++) out.put(6, 0, z, z == 0 ? Role.AIR : Role.WALL);
        out.put(6, 1, -3, Role.LIGHT);
        out.put(6, 1, 3, Role.LIGHT);
        // The hull: lying along the quay, keel to the east, deep under the water; its inside is the sea.
        int y0 = -11;
        for (int z = -8; z <= 8; z++) {
            double along = Math.abs(z) / 8.5, half = 3.2 * Math.sqrt(1 - along * along);
            for (int x = 8; x <= 14; x++) for (int y = y0 - 3; y <= y0 + 3; y++) {
                double far = Math.hypot((x - 11) * 1.0, (y - y0) * 1.1);
                if (far > half) continue;
                boolean shell = far > half - 1.1, holed = shell && worn(seed, x, y, z) < 0.15;
                out.put(x, y, z, shell && !holed ? ((y - y0 + 10) % 3 == 0 ? Role.POST : Role.WOOD) : Role.SEA);
            }
        }
        for (int y = y0 + 3; y <= y0 + 10; y++) out.put(10, y, 2, Role.POST); // its mast, still standing up out of it
        out.put(11, y0 - 1, 0, Role.WOOD);
        out.put(11, y0, 0, Role.CHEST);
        out.put(11, y0 + 1, 0, Role.SEA);
    }

    /** A small lander on four legs, its body and dish, a bright rod and the lamp that still blinks; the find under it. */
    private static void probe(Sink out) {
        for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) for (int y = 0; y <= 7; y++) out.put(x, y, z, Role.AIR);
        for (int s = -1; s <= 1; s += 2) for (int t = -1; t <= 1; t += 2) {
            out.put(s * 2, 0, t * 2, Role.METAL);
            out.put(s * 2, 1, t * 2, Role.POST);
        }
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) for (int y = 2; y <= 3; y++)
            out.put(x, y, z, y == 3 && x == 0 && z == 0 ? Role.BAND : Math.abs(x) + Math.abs(z) == 2 ? Role.BAND : Role.HULL);
        for (int x = -2; x <= 2; x++) out.put(x, 2, 0, Role.HULL);
        for (int z = -1; z <= 1; z++) out.put(-2, 4, z, Role.METAL); // the dish, turned to the sky
        out.put(-1, 4, 0, Role.METAL);
        out.put(1, 4, 1, Role.ROD);
        out.put(1, 5, 1, Role.ROD);
        out.put(0, 4, 0, Role.LIGHT);
        out.put(0, 0, 0, Role.CHEST);
        out.put(0, 1, 0, Role.AIR);
    }

    /** How far up a vent's bubbles go: past any sea a find lies under. */
    static final int BUBBLES = 48;

    private static void vent(int x, int y, int z, Sink out) {
        out.put(x, y - 1, z, Role.FOOTING);
        out.put(x, y, z, Role.VENT);
        for (int up = 1; up <= BUBBLES; up++) out.put(x, y + up, z, Role.BUBBLES);
    }

    /** A glass dome on four legs. Water never rises into it through the hole in its floor, so there is air in it still. */
    private static void dome(long seed, Sink out) {
        int floor = 4;
        for (int s = -1; s <= 1; s += 2) for (int t = -1; t <= 1; t += 2) {
            out.put(s * 4, 0, t * 4, Role.FOOTING);
            for (int y = 1; y < floor; y++) out.put(s * 4, y, t * 4, Role.WALL);
        }
        for (int x = -7; x <= 7; x++) for (int z = -7; z <= 7; z++) for (int y = 0; y <= 7; y++) {
            double far = Math.sqrt(x * x + z * z + y * y * 1.1);
            if (far > 7.2) continue;
            boolean skin = far > 6.1, rib = x == 0 || z == 0 || y == 0;
            Role role = y == 0 ? Math.abs(x) <= 1 && Math.abs(z) <= 1 ? Role.SEA : skin ? Role.TRIM : Role.WALL
                    : skin ? rib ? Role.METAL : Role.GLASS : Role.AIR;
            out.put(x, floor + y, z, role);
        }
        out.put(0, floor + 6, 0, Role.LIGHT);
        for (int x = -5; x <= -3; x++) out.put(x, floor + 1, 3, Role.WOOD); // a bench along the wall
        out.put(4, floor + 1, 0, Role.CHEST);
        if (worn(seed, 1, 1, 1) < 0.5) out.put(-4, floor + 1, -2, Role.SOIL);
        vent(8, -1, 0, out);
    }

    /** Two ribbed valves hinged at the west, open to the east, and a pearl of light over what lies in it. */
    private static void shell(long seed, Sink out) {
        for (int x = -7; x <= 7; x++) for (int z = -7; z <= 7; z++) {
            double far = Math.hypot(x, z * 1.05);
            double edge = 6.6 + 0.6 * StrictMath.cos(StrictMath.atan2(z, x + 7) * 14); // scalloped
            if (far > edge) continue;
            double bowl = 3.2 * (far / 6.6) * (far / 6.6);
            int low = (int) Math.round(bowl) - 1, gape = (int) Math.round((x + 7) * 0.42);
            for (int y = -1; y < low; y++) out.put(x, y, z, Role.BONE);
            out.put(x, low, z, (z & 1) == 0 ? Role.BONE : Role.HULL);
            for (int y = low + 1; y <= 7 - (int) Math.round(bowl) + gape; y++) out.put(x, y, z, Role.SEA);
            out.put(x, 7 - (int) Math.round(bowl) + gape, z, (z & 1) == 0 ? Role.BONE : Role.HULL);
        }
        out.put(-3, 0, 0, Role.LIGHT);
        out.put(-3, 1, 0, Role.LIGHT);
        out.put(1, 0, 0, Role.CHEST);
        out.put(1, 1, 0, Role.SEA);
        vent(8, -1, worn(seed, 2, 2, 2) < 0.5 ? 3 : -3, out);
    }

    /** Five to seven chimneys of the planet's rock, veined with its ore, about a spring of bubbles. */
    private static void vents(long seed, Sink out) {
        for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) if (Math.abs(x) + Math.abs(z) < 5) {
            out.put(x, -1, z, Role.TRIM);
            for (int y = 0; y <= 6; y++) out.put(x, y, z, Role.SEA);
        }
        int n = 5 + (int) (worn(seed, 1, 0, 0) * 3);
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * (i + worn(seed, i, 1, 0) * 0.5) / n, r = 5 + worn(seed, i, 2, 0) * 2;
            int cx = (int) Math.round(StrictMath.cos(a) * r), cz = (int) Math.round(StrictMath.sin(a) * r), h = 4 + (int) (worn(seed, i, 3, 0) * 6);
            for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
                int top = x == 0 && z == 0 ? h : Math.abs(x) + Math.abs(z) == 1 ? h * 2 / 3 : h / 3;
                out.put(cx + x, 0, cz + z, Role.FOOTING);
                for (int y = 1; y <= top; y++) out.put(cx + x, y, cz + z, worn(seed, cx + x, y, cz + z) < 0.12 ? Role.ORE : Role.WALL);
            }
            if (i % 2 == 0) out.put(cx, h + 1, cz, Role.LIGHT);
        }
        vent(0, -1, 0, out);
        vent(-1, -1, 1, out);
        out.put(2, 0, 0, Role.CHEST);
        out.put(2, 1, 0, Role.SEA);
    }
}
