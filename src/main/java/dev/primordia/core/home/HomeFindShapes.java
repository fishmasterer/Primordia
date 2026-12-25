package dev.primordia.core.home;

import dev.primordia.core.galaxy.Site;
import dev.primordia.core.galaxy.SiteShapes;
import dev.primordia.core.galaxy.SiteShapes.Role;
import dev.primordia.core.home.HomeFinds.Kind;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * What a find on the home world looks like, block by block: its dressing (ordinary blocks, which can be mined, and
 * the find works without them) and its working blocks (one block, {@code primordia:home_find}, never broken in
 * survival). Built from the planets' {@link SiteShapes} where a planet has the same thing. The same find always comes
 * out the same. y 0 is the first block above the ground at its middle.
 */
public final class HomeFindShapes {
    private HomeFindShapes() {}

    /** What a working block is, as its block state names it. */
    public enum Look {
        /** A rib of the bone field to dig. */
        RIB,
        /** The bone field's skull, opened after the ribs. */
        SKULL,
        /** The empty nest. */
        NEST,
        /** The crashed ship's hatch. */
        HATCH,
        /** Its dead console. */
        CONSOLE,
        /** One of its hull plates, thrown clear. */
        PLATE,
        /** A bone of the giant's heap. */
        BONE,
        /** An old camp's cache. */
        CACHE;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * A working block.
     *
     * @param onGround true when it lies on the ground in its own column, wherever that is, and {@code y} means nothing
     * @param spot     which rib, bone or plate it is (0 up); 0 for the rest
     */
    public record Work(int x, int y, int z, Look look, int spot, boolean onGround) {}

    @FunctionalInterface
    public interface Sink {
        void put(int x, int y, int z, Role role);
    }

    /** A place turned a quarter {@code turn} times, as {@link SiteShapes} turns a site. */
    public static int[] turned(int x, int z, int turn) {
        return switch (Math.floorMod(turn, 4)) {
            case 0 -> new int[]{x, z};
            case 1 -> new int[]{-z, x};
            case 2 -> new int[]{-x, -z};
            default -> new int[]{z, -x};
        };
    }

    private static Sink turning(int turn, Sink out) {
        return (x, y, z, role) -> {
            int[] t = turned(x, z, turn);
            out.put(t[0], y, t[1], role);
        };
    }

    /** A find's dressing, turned. Working blocks go where {@link #works} puts them, over whatever this puts there. */
    public static void build(Kind kind, long seed, int turn, Sink out) {
        switch (kind) {
            case BONE_FIELD -> boneField(seed, turning(turn, out));
            case EMPTY_NEST -> emptyNest(seed, turning(turn, out));
            case CRASHED_SHIP -> SiteShapes.build(new Site(Site.Kind.WRECK, 0, 0, turn, seed), (x, y, z, role) -> {
                if (role != Role.CHEST) out.put(x, y, z, role);
            });
            case BONE_HEAP -> heap(seed, turning(turn, out));
            case OLD_CAMP -> oldCamp(seed, turning(turn, out));
        }
    }

    /** A find's working blocks, turned. */
    public static List<Work> works(Kind kind, long seed, String key, int turn) {
        List<Work> out = new ArrayList<>();
        switch (kind) {
            case BONE_FIELD -> {
                int[][] ribs = {{-2, 6}, {-2, -6}, {2, 6}, {2, -6}};
                for (int i = 0; i < ribs.length; i++) out.add(work(ribs[i][0], 0, ribs[i][1], Look.RIB, i, turn));
                out.add(work(-13, 0, 0, Look.SKULL, 0, turn));
            }
            case EMPTY_NEST -> out.add(work(0, 0, 0, Look.NEST, 0, turn));
            case CRASHED_SHIP -> {
                Site s = new Site(Site.Kind.WRECK, 0, 0, turn, seed);
                int[] hatch = SiteShapes.where(s, Role.CHEST);
                if (hatch == null) hatch = new int[]{0, 0, 0};
                out.add(new Work(hatch[0], hatch[1], hatch[2], Look.HATCH, 0, false));
                int[] beside = turned(0, -2, turn);
                out.add(new Work(hatch[0] + beside[0], hatch[1], hatch[2] + beside[1], Look.CONSOLE, 0, false));
                List<int[]> plates = HomeFinds.plates(seed, key);
                for (int i = 0; i < plates.size(); i++) out.add(new Work(plates.get(i)[0], 0, plates.get(i)[1], Look.PLATE, i, true));
            }
            case BONE_HEAP -> {
                for (int i = 0; i < BONES.length; i++) out.add(work(BONES[i][0], mound(BONES[i][0], BONES[i][1]), BONES[i][1], Look.BONE, i, turn));
            }
            case OLD_CAMP -> out.add(work(0, 0, 3, Look.CACHE, 0, turn));
        }
        return out;
    }

    private static Work work(int x, int y, int z, Look look, int spot, int turn) {
        int[] t = turned(x, z, turn);
        return new Work(t[0], y, t[1], look, spot, false);
    }

    /** 0 to 1, the same for the same place on the same find. */
    static double worn(long seed, int x, int y, int z) {
        long h = seed + x * 0x9E3779B97F4A7C15L + y * 0xC2B2AE3D27D4EB4FL + z * 0x165667B19E3779F9L;
        h = (h ^ h >>> 30) * 0xBF58476D1CE4E5B9L;
        h = (h ^ h >>> 27) * 0x94D049BB133111EBL;
        return ((h ^ h >>> 31) >>> 11) * 0x1.0p-53;
    }

    // ---- the bone field ---------------------------------------------------------------------------------------------

    /** The planets' great bones at half size and half buried: two blocks of theirs to one of these, two down. */
    private static void boneField(long seed, Sink out) {
        Set<Long> bones = new HashSet<>();
        SiteShapes.build(new Site(Site.Kind.BONES, 0, 0, 0, seed), (x, y, z, role) -> {
            if (role != Role.BONE) return;
            int hx = Math.floorDiv(x, 2), hy = Math.floorDiv(y, 2) - 2, hz = Math.floorDiv(z, 2);
            bones.add(pack(hx, hy, hz));
        });
        for (long b : bones) {
            int x = unpackX(b), y = unpackY(b), z = unpackZ(b);
            if (y < -3) continue;
            out.put(x, y, z, Role.BONE);
        }
        // Trodden ground round the skull, where the alpha stands.
        for (int x = -15; x <= -8; x++) for (int z = -3; z <= 3; z++)
            if (worn(seed, x, -1, z) < 0.55) out.put(x, -1, z, Role.SOIL);
    }

    private static long pack(int x, int y, int z) {
        return ((long) (x + 512) << 22) | ((long) (y + 512) << 11) | (z + 512);
    }

    private static int unpackX(long p) {
        return (int) (p >>> 22) - 512;
    }

    private static int unpackY(long p) {
        return (int) (p >>> 11 & 0x7FF) - 512;
    }

    private static int unpackZ(long p) {
        return (int) (p & 0x7FF) - 512;
    }

    // ---- the empty nest ---------------------------------------------------------------------------------------------

    private static void emptyNest(long seed, Sink out) {
        for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) {
            if (x * x + z * z > 18) continue;
            out.put(x, -1, z, Role.SOIL);
            out.put(x, 0, z, Role.AIR);
            out.put(x, 1, z, Role.AIR);
        }
        // Old bones and a shell or two at the rim: something was eaten here.
        for (int i = 0; i < 4; i++) {
            double a = worn(seed, i, 0, 1) * Math.PI * 2;
            int x = (int) Math.round(StrictMath.cos(a) * 3.4), z = (int) Math.round(StrictMath.sin(a) * 3.4);
            out.put(x, 0, z, i % 2 == 0 ? Role.BONE : Role.TRIM);
        }
    }

    // ---- the giant's bone heap ------------------------------------------------------------------------------------

    /** Where the sleeping giant lies, as {x, z} before turning, and where its head is. */
    public static final int[] GIANT = {9, 0}, HEAD = {5, 0};
    /** The three bones to take: 8, 5 and 2 blocks from its head, on the mound. */
    private static final int[][] BONES = {{-3, 0}, {0, -1}, {3, 0}};

    /** Where the giant sleeps, turned, as {x, z}. */
    public static int[] giant(int turn) {
        return turned(GIANT[0], GIANT[1], turn);
    }

    public static int[] head(int turn) {
        return turned(HEAD[0], HEAD[1], turn);
    }

    /** How high the mound stands at a place, in blocks. */
    static int mound(int x, int z) {
        double r = Math.hypot(x, z);
        return r > 4.5 ? 0 : (int) Math.round(3 * (1 - r * r / 20.25));
    }

    private static void heap(long seed, Sink out) {
        for (int x = -10; x <= 12; x++) for (int z = -10; z <= 10; z++) {
            double r = Math.hypot(x - 1, z);
            if (r > 10.5) continue;
            if (worn(seed, x, -1, z) < 0.7) out.put(x, -1, z, Role.SOIL); // trampled
            for (int y = 0; y <= 4; y++) out.put(x, y, z, Role.AIR);
            int h = mound(x, z);
            for (int y = 0; y < h; y++) out.put(x, y, z, worn(seed, x, y, z) < 0.2 ? Role.TRIM : Role.BONE);
        }
    }

    // ---- the old camp ---------------------------------------------------------------------------------------------

    /** Fallen huts round a cold firepit. */
    private static void oldCamp(long seed, Sink out) {
        for (int x = -9; x <= 9; x++) for (int z = -9; z <= 9; z++) {
            if (x * x + z * z > 90) continue;
            if (worn(seed, x, -1, z) < 0.45) out.put(x, -1, z, Role.SOIL);
            for (int y = 0; y <= 3; y++) out.put(x, y, z, Role.AIR);
        }
        // The cold firepit.
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) out.put(x, -1, z, Role.WALL);
        out.put(0, 0, 0, Role.LIGHT);
        // Three huts fallen in: a ring of posts, some still up, and their roofs on the ground.
        for (int h = 0; h < 3; h++) {
            double a = Math.PI * 2 * h / 3 + worn(seed, h, 9, 9) * 0.6;
            int cx = (int) Math.round(StrictMath.cos(a) * 6), cz = (int) Math.round(StrictMath.sin(a) * 6);
            for (int i = 0; i < 6; i++) {
                double b = Math.PI * 2 * i / 6;
                int px = cx + (int) Math.round(StrictMath.cos(b) * 2), pz = cz + (int) Math.round(StrictMath.sin(b) * 2);
                int tall = worn(seed, px, h, pz) < 0.4 ? 0 : 1 + (int) (worn(seed, pz, h, px) * 2);
                for (int y = 0; y < tall; y++) out.put(px, y, pz, Role.POST);
            }
            for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++)
                if (worn(seed, cx + x, 3, cz + z) < 0.6) out.put(cx + x, 0, cz + z, Role.WOOD);
        }
    }
}
