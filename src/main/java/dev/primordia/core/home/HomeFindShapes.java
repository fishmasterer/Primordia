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
        CACHE,
        /** A great shell with something in it. */
        SHELL,
        /** A crust on a warm chimney. */
        CRUST,
        /** A ripe crystal. */
        CRYSTAL,
        /** The heart of a painted wall. */
        PAINTING;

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
            case SUNKEN_RIBS -> bones(seed, turning(turn, out));
            case SHELL_FIELD -> shells(seed, turning(turn, out));
            case CHIMNEY_RING -> chimneys(seed, turning(turn, out));
            case CRYSTAL_CHAMBER -> crystals(seed, turning(turn, out));
            case BONE_PIT -> pit(seed, turning(turn, out));
            case PAINTED_WALL -> painted(seed, turning(turn, out));
        }
    }

    /** Whether a find's blocks each sit on the ground of their own column, wherever that is, rather than level with its middle. */
    public static boolean followsGround(Kind kind) {
        return kind == Kind.SHELL_FIELD || kind == Kind.CHIMNEY_RING;
    }

    /** A find's working blocks, turned. */
    public static List<Work> works(Kind kind, long seed, String key, int turn) {
        List<Work> out = new ArrayList<>();
        switch (kind) {
            case BONE_FIELD, SUNKEN_RIBS, BONE_PIT -> {
                int[][] ribs = {{-2, 6}, {-2, -6}, {2, 6}, {2, -6}};
                boolean ground = kind == Kind.SUNKEN_RIBS; // the sea floor rolls, and a hollow's is level
                for (int i = 0; i < ribs.length; i++) out.add(work(ribs[i][0], 0, ribs[i][1], Look.RIB, i, turn, ground));
                out.add(work(-13, 0, 0, Look.SKULL, 0, turn, ground));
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
            case SHELL_FIELD -> three(out, Look.SHELL, SHELLS, turn, true);
            case CHIMNEY_RING -> three(out, Look.CRUST, CRUSTS, turn, true);
            case CRYSTAL_CHAMBER -> three(out, Look.CRYSTAL, CRYSTALS, turn, false);
            case PAINTED_WALL -> out.add(work(WALL_X, 1, 0, Look.PAINTING, 0, turn));
        }
        return out;
    }

    private static void three(List<Work> out, Look look, int[][] at, int turn, boolean onGround) {
        for (int i = 0; i < at.length; i++) out.add(work(at[i][0], 0, at[i][1], look, i, turn, onGround));
    }

    private static Work work(int x, int y, int z, Look look, int spot, int turn) {
        return work(x, y, z, look, spot, turn, false);
    }

    private static Work work(int x, int y, int z, Look look, int spot, int turn, boolean onGround) {
        int[] t = turned(x, z, turn);
        return new Work(t[0], y, t[1], look, spot, onGround);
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
        bones(seed, out);
        // Trodden ground round the skull, where the alpha stands.
        for (int x = -15; x <= -8; x++) for (int z = -3; z <= 3; z++)
            if (worn(seed, x, -1, z) < 0.55) out.put(x, -1, z, Role.SOIL);
    }

    private static void bones(long seed, Sink out) {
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

    // ---- under the sea ----------------------------------------------------------------------------------------------

    /** The three shells with something in, the three crusts, and the three ripe crystals. */
    private static final int[][] SHELLS = {{4, 1}, {-3, 4}, {-2, -5}}, CRUSTS = {{3, 0}, {-2, 3}, {-2, -3}}, CRYSTALS = {{6, 2}, {-4, 4}, {-2, -5}};

    /** Great shells lying open and shut on a bed of broken ones: a low dome of three by three with a ridge on it. */
    private static void shells(long seed, Sink out) {
        for (int x = -9; x <= 9; x++) for (int z = -9; z <= 9; z++)
            if (x * x + z * z <= 81 && worn(seed, x, -1, z) < 0.4) out.put(x, -1, z, Role.TRIM);
        for (int i = 0; i < 9; i++) {
            double a = Math.PI * 2 * i / 9 + worn(seed, i, 1, 1) * 0.4, far = 7.2 - (i % 3) * 0.6;
            int cx = (int) Math.round(StrictMath.cos(a) * far), cz = (int) Math.round(StrictMath.sin(a) * far);
            Role shell = i % 2 == 0 ? Role.BAND : Role.HULL;
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) if (Math.abs(dx) + Math.abs(dz) < 2) out.put(cx + dx, 0, cz + dz, shell);
            if (i % 3 != 2) out.put(cx, 1, cz, Role.TRIM);
        }
    }

    /** Six chimneys round a patch of warm ground, no two the same height. */
    private static void chimneys(long seed, Sink out) {
        for (int x = -8; x <= 8; x++) for (int z = -8; z <= 8; z++)
            if (x * x + z * z <= 64 && worn(seed, x, -1, z) < 0.65) out.put(x, -1, z, worn(seed, x, -2, z) < 0.3 ? Role.WALL : Role.SOIL);
        for (int i = 0; i < 6; i++) {
            double a = Math.PI * 2 * i / 6 + 0.3 + worn(seed, i, 2, 2) * 0.3;
            int cx = (int) Math.round(StrictMath.cos(a) * 6), cz = (int) Math.round(StrictMath.sin(a) * 6), tall = 3 + (int) (worn(seed, i, 3, 3) * 4);
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                int up = dx == 0 && dz == 0 ? tall : Math.abs(dx) + Math.abs(dz) == 1 ? tall / 2 : worn(seed, cx + dx, 4, cz + dz) < 0.5 ? 1 : 0;
                for (int y = 0; y < up; y++) out.put(cx + dx, y, cz + dz, worn(seed, cx + dx, y, cz + dz) < 0.25 ? Role.WALL : Role.POST);
            }
            out.put(cx, tall, cz, Role.LIGHT);
        }
    }

    // ---- in the caves -----------------------------------------------------------------------------------------------

    /**
     * Hollows a room out of the rock, {@code rx} by {@code rz} and {@code high} over a level floor, with three ways in
     * that run on past its wall to meet what caves there are. Its skin comes first ({@link Role#FOOTING}: rock wherever
     * water, lava or loose ground would come in), then the room, then its floor.
     */
    private static Set<Long> hollow(long seed, int rx, int rz, int high, Sink out) {
        Set<Long> room = new HashSet<>();
        for (int x = -rx; x <= rx; x++) for (int z = -rz; z <= rz; z++) for (int y = 0; y < high; y++) {
            double e = (double) x * x / (rx * rx) + (double) z * z / (rz * rz) + (double) y * y / (high * high);
            if (e <= 1 - 0.14 * worn(seed, x, y, z)) room.add(pack(x, y, z));
        }
        for (int i = 0; i < HomeFinds.WAYS_IN; i++) {
            double a = (i == 0 ? 1.05 : i == 1 ? 2.9 : 4.75) + worn(seed, i, 7, 7) * 0.45; // never through a painted wall, which stands east
            double climb = (worn(seed, i, 8, 8) - 0.4) * 0.7, from = Math.min(rx, rz) - 2, to = Math.max(rx, rz) + HomeFinds.WAY_IN - 2;
            for (double t = from; t <= to; t += 0.5) {
                double r = Math.min(t, Math.max(rx, rz) + HomeFinds.WAY_IN - 2);
                double cx = StrictMath.cos(a) * r, cz = StrictMath.sin(a) * r, cy = (t - from) * climb;
                for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) for (int dy = 0; dy <= 2; dy++)
                    room.add(pack((int) Math.round(cx) + dx, (int) Math.round(cy) + dy, (int) Math.round(cz) + dz));
            }
        }
        Set<Long> skin = new HashSet<>();
        int[][] sides = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        for (long at : room) for (int[] d : sides) {
            long n = pack(unpackX(at) + d[0], unpackY(at) + d[1], unpackZ(at) + d[2]);
            if (!room.contains(n)) skin.add(n);
        }
        for (long at : skin) out.put(unpackX(at), unpackY(at), unpackZ(at), Role.FOOTING);
        for (long at : room) out.put(unpackX(at), unpackY(at), unpackZ(at), Role.AIR);
        for (int x = -rx; x <= rx; x++) for (int z = -rz; z <= rz; z++)
            if (room.contains(pack(x, 0, z))) out.put(x, -1, z, worn(seed, x, -1, z) < 0.3 ? Role.SOIL : Role.WALL);
        return room;
    }

    /** Crystal growing from the floor and hanging from the roof, thickest by the walls. */
    private static void crystals(long seed, Sink out) {
        Set<Long> room = hollow(seed, 11, 11, 9, out);
        for (long at : room) {
            int x = unpackX(at), y = unpackY(at), z = unpackZ(at);
            boolean kept = false; // open ground round each ripe one, so it can be reached
            for (int[] c : CRYSTALS) kept |= Math.abs(x - c[0]) <= 1 && Math.abs(z - c[1]) <= 1;
            double far = Math.hypot(x, z);
            if (kept || far < 3 || far > 10.4) continue;
            double grown = worn(seed, x, 40, z);
            boolean roof = !room.contains(pack(x, y + 1, z));
            if (y == 0 && grown < 0.05 + far * 0.012) {
                int tall = 1 + (int) (worn(seed, x, 41, z) * far * 0.4);
                for (int i = 0; i < tall && room.contains(pack(x, i, z)); i++) out.put(x, i, z, Role.GLASS);
                if (room.contains(pack(x, tall, z))) out.put(x, tall, z, Role.LIGHT);
            } else if (roof && y >= 4 && grown > 0.88) {
                out.put(x, y, z, Role.GLASS);
            }
        }
    }

    /** The same great bones as a bone field's, at the bottom of a hole in the rock. */
    private static void pit(long seed, Sink out) {
        Set<Long> room = hollow(seed, 17, 10, 8, out);
        bones(seed, (x, y, z, role) -> {
            if (y >= -1 && room.contains(pack(x, Math.max(0, y), z))) out.put(x, y, z, role);
        });
    }

    /** Where the painted wall stands, and what is on it: a great beast, and small ones who followed it down. */
    private static final int WALL_X = 6;
    private static final String[] PAINTED = {
            "............",
            "..o.....RR..",
            "....RRRRRRo.",
            "o..RRRRRRR..",
            "...R.R..R.R.",
            ".b..b..b..b."};

    private static void painted(long seed, Sink out) {
        Set<Long> room = hollow(seed, 10, 9, 7, out);
        for (int z = -8; z <= 8; z++) for (int y = 0; y < 8; y++) for (int x = WALL_X; x <= 9; x++)
            if (room.contains(pack(x, y, z)) && Math.abs(z) <= 7) out.put(x, y, z, x == WALL_X ? Role.TRIM : Role.WALL);
        for (int row = 0; row < PAINTED.length; row++) for (int col = 0; col < PAINTED[row].length(); col++) {
            char c = PAINTED[row].charAt(col);
            int y = PAINTED.length - 1 - row, z = col - PAINTED[row].length() / 2;
            if (c == '.' || !room.contains(pack(WALL_X, y, z))) continue;
            out.put(WALL_X, y, z, c == 'R' ? Role.BAND : c == 'b' ? Role.METAL : Role.ORE);
        }
        out.put(1, 0, 0, Role.LIGHT); // the painter's cold fire
        out.put(-2, 0, 3, Role.BONE);
    }
}
