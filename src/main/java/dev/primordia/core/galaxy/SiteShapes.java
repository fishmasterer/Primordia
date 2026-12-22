package dev.primordia.core.galaxy;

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
        FOOTING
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
        }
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
}
