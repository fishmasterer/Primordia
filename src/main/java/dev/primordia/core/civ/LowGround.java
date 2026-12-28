package dev.primordia.core.civ;

import dev.primordia.core.civ.rival.CityGround;
import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.core.tribe.CampPlan;

/**
 * The ground of a city that isn't on dry land (docs/low-cities.md): the cavern dug for one in the rock, and the ways down to
 * either, which stand on its parade ground. Offsets and heights are those of its plan. Pure, and always the same for the same city.
 */
public final class LowGround {
    private LowGround() {}

    /** Open air over a cavern's streets at least, and over the top of whatever stands there. */
    public static final int VAULT = 16, OVER = 6;
    /** The highest a cavern goes over its floor. */
    public static final int HIGHEST = 66;

    /** How high the open air goes over each spot of a cavern; 0 where there is rock. */
    public static final class Cavern {
        private final int x0, z0;
        private final int[][] high;

        /** Vaulted over the city: high over its towers, low over its streets, and coming down to the floor outside its wall. */
        Cavern(CityBuilder.Plan p, CityGround on, CitySize size) {
            CityShape.Rect b = on.bounds(size);
            int bank = RivalCityLayout.WIDE_BANK;
            x0 = b.x0() - bank;
            z0 = b.z0() - bank;
            high = new int[b.x1() + bank - x0 + 1][b.z1() + bank - z0 + 1];
            for (int i = 0; i < high.length; i++) for (int j = 0; j < high[0].length; j++)
                if (on.beyond(x0 + i, z0 + j, size) <= 0) high[i][j] = VAULT + (int) (CampPlan.h(x0 + i >> 3, 0, z0 + j >> 3, 41) * 4);
            p.forEach((x, y, z, s) -> {
                int i = x - x0, j = z - z0;
                if (!s.equals("air") && i >= 0 && j >= 0 && i < high.length && j < high[0].length) high[i][j] = Math.max(high[i][j], Math.min(HIGHEST, y + OVER));
            });
            // A step down for every block away, each way over the ground and back.
            for (int i = 0; i < high.length; i++) for (int j = 0; j < high[0].length; j++) high[i][j] = Math.max(high[i][j], Math.max(raw(i - 1, j), raw(i, j - 1)) - 1);
            for (int i = high.length - 1; i >= 0; i--) for (int j = high[0].length - 1; j >= 0; j--) high[i][j] = Math.max(high[i][j], Math.max(raw(i + 1, j), raw(i, j + 1)) - 1);
            for (int i = 0; i < high.length; i++) for (int j = 0; j < high[0].length; j++)
                if (high[i][j] < 3 || on.beyond(x0 + i, z0 + j, size) >= bank - 1) high[i][j] = 0;
        }

        private int raw(int i, int j) {
            return i < 0 || j < 0 || i >= high.length || j >= high[0].length ? 0 : high[i][j];
        }

        public int high(int x, int z) {
            return raw(x - x0, z - z0);
        }

        /** As high as the air goes over any spot beside this one: up to there its rock is the cavern's wall. */
        public int beside(int x, int z) {
            return Math.max(Math.max(high(x - 1, z), high(x + 1, z)), Math.max(high(x, z - 1), high(x, z + 1)));
        }
    }

    public static Cavern cavern(CityBuilder.Plan p, CityGround on, CitySize size) {
        return new Cavern(p, on, size);
    }

    /** The middle of the parade ground, where the way down to a low city comes out. */
    public static int[] way(CityGround on) {
        for (CityShape.Spot s : on.shape().orElseThrow().places())
            if (s.kind() == CityShape.Place.PARADE) return CityGround.turned(s.x0() + CityShape.PLACE / 2, s.z0() + CityShape.PLACE / 2, on.turn());
        throw new IllegalArgumentException("no parade ground");
    }

    /** Clears the parade ground round a spot, {@code reach} each way, and paves it. */
    private static void clear(CityBuilder.Plan p, int cx, int cz, int reach, int up, String pave) {
        for (int x = cx - reach; x <= cx + reach; x++) for (int z = cz - reach; z <= cz + reach; z++) {
            for (int y = 1; y <= up; y++) p.set(x, y, z, "air");
            p.set(x, 0, z, pave);
        }
    }

    /** Half the width of a stair's shaft with its walls, of its mouth above, and of the landing stage over the sea. */
    public static final int SHAFT = 5, MOUTH = 7, STAGE = 6;

    /**
     * The ways of a city of the sea: over its parade ground a landing stage on the surface, {@code top} blocks up, with an opening to
     * swim down through and a column of bubbles that lifts one back up; and a conduit there and over the square, by whose light land folk breathe.
     */
    public static void sea(CityBuilder.Plan p, CityGround on, int top) {
        int[] at = way(on);
        int cx = at[0], cz = at[1];
        clear(p, cx, cz, STAGE + 1, 24, "prismarine_bricks");
        p.set(cx - 4, 0, cz, "soul_sand");
        for (int y = 1; y < top; y++) p.set(cx - 4, y, cz, "bubble_column[drag=false]");
        for (int x = -STAGE; x <= STAGE; x++) for (int z = -STAGE; z <= STAGE; z++) {
            boolean lift = x == -4 && z == 0, down = Math.abs(x - 4) <= 1 && Math.abs(z) <= 1, corner = Math.abs(x) == STAGE && Math.abs(z) == STAGE;
            if (corner) for (int y = 1; y <= top + 4; y++) p.set(cx + x, y, cz + z, y == top + 4 ? "sea_lantern" : y > top ? "prismarine_wall" : "dark_prismarine");
            else if (!lift && !down) p.set(cx + x, top, cz + z, Math.max(Math.abs(x), Math.abs(z)) == STAGE ? "dark_prismarine" : "prismarine_bricks");
        }
        // Seen from afar: a mast with the city's light on it.
        for (int y = top + 1; y <= top + 9; y++) p.set(cx, y, cz, y >= top + 8 ? "sea_lantern" : "prismarine_wall");
        conduit(p, 0, 9, 0);
        conduit(p, cx, 8, cz);
    }

    /** A conduit in its whole frame, three rings of prismarine, with water all round it. */
    private static void conduit(CityBuilder.Plan p, int cx, int cy, int cz) {
        for (int x = -2; x <= 2; x++) for (int y = -2; y <= 2; y++) for (int z = -2; z <= 2; z++) {
            int far = Math.max(Math.max(Math.abs(x), Math.abs(y)), Math.abs(z));
            boolean ring = far == 2 && (x == 0 || y == 0 || z == 0);
            p.set(cx + x, cy + y, cz + z, far == 0 ? "conduit[waterlogged=true]" : ring ? (x == 0 ? 1 : 0) + (y == 0 ? 1 : 0) + (z == 0 ? 1 : 0) == 2 ? "sea_lantern" : "prismarine_bricks" : "air");
        }
    }

    /**
     * The way of a city in the rock: a stair of stone in a square shaft, from its parade ground to a gatehouse on the land
     * {@code top} blocks above.
     */
    public static void caves(CityBuilder.Plan p, CityGround on, int top) {
        int[] at = way(on);
        int cx = at[0], cz = at[1];
        clear(p, cx, cz, SHAFT + 1, VAULT - 2, "polished_deepslate");
        for (int y = 1; y <= top; y++) for (int x = -SHAFT; x <= SHAFT; x++) for (int z = -SHAFT; z <= SHAFT; z++) {
            int far = Math.max(Math.abs(x), Math.abs(z));
            String b = far == SHAFT ? y % 8 == 0 ? "polished_deepslate" : "deepslate_bricks" : far <= 1 ? far == 1 && (x == 0 || z == 0) && y % 6 == 3 ? "shroomlight" : "deepslate_bricks" : "air";
            if (z == SHAFT && x >= 1 - SHAFT && x <= -2 && y <= 4) b = "air"; // out onto the parade ground
            p.set(cx + x, y, cz + z, b);
        }
        // Round and round: three steps up each side, and a landing on each corner.
        int h = 0;
        for (int side = 0; h < top; side++) {
            for (int step = -1; step <= 1 && h < top; step++) {
                h++;
                for (int across = 2; across < SHAFT; across++) {
                    int[] o = CityGround.turned(step, across, 3 * side);
                    p.set(cx + o[0], h, cz + o[1], "deepslate_brick_stairs[facing=" + FACING[side % 4] + "]");
                    p.set(cx + o[0], h - 1, cz + o[1], h == 1 ? "polished_deepslate" : "deepslate_bricks");
                }
            }
            if (h >= top) break;
            for (int a = 2; a < SHAFT; a++) for (int b = 2; b < SHAFT; b++) {
                int[] o = CityGround.turned(a, b, 3 * side);
                p.set(cx + o[0], h, cz + o[1], "polished_deepslate");
            }
        }
        // All of the top is a floor to walk out on, but over the last steps up to it.
        for (int x = 1 - SHAFT; x < SHAFT; x++) for (int z = 1 - SHAFT; z < SHAFT; z++) {
            boolean open = false;
            for (int y = top - 4; y < top; y++) open |= !"air".equals(p.get(cx + x, y, cz + z));
            if (Math.max(Math.abs(x), Math.abs(z)) <= 1 || !open && "air".equals(p.get(cx + x, top, cz + z))) p.set(cx + x, top, cz + z, "polished_deepslate");
        }
        gatehouse(p, cx, cz, top);
    }

    /** Which way one climbs along each side of the stair, by {@link CityGround#turned}. */
    private static final String[] FACING = {"east", "north", "west", "south"};

    private static void gatehouse(CityBuilder.Plan p, int cx, int cz, int top) {
        for (int x = -MOUTH; x <= MOUTH; x++) for (int z = -MOUTH; z <= MOUTH; z++) {
            int far = Math.max(Math.abs(x), Math.abs(z));
            for (int y = 1; y <= 12; y++) p.set(cx + x, top + y, cz + z, "air");
            if (far > SHAFT) for (int y = 0; y >= -3; y--) p.set(cx + x, top + y, cz + z, y == 0 ? "polished_tuff" : "stone");
            if (far != SHAFT) continue;
            boolean door = Math.min(Math.abs(x), Math.abs(z)) <= 2, post = Math.abs(x) == SHAFT && Math.abs(z) == SHAFT;
            p.set(cx + x, top, cz + z, "polished_deepslate");
            for (int y = 1; y <= 5; y++) if (!door || y == 5) p.set(cx + x, top + y, cz + z, post ? "polished_basalt[axis=y]" : y == 3 && !door ? "chiseled_tuff_bricks" : "deepslate_bricks");
        }
        for (int in = 0; in <= SHAFT + 1; in++) for (int x = -SHAFT - 1 + in; x <= SHAFT + 1 - in; x++) for (int z = -SHAFT - 1 + in; z <= SHAFT + 1 - in; z++)
            if (Math.max(Math.abs(x), Math.abs(z)) >= SHAFT - in) p.set(cx + x, top + 6 + in, cz + z, "mud_bricks");
        for (int[] o : new int[][] {{MOUTH, MOUTH}, {-MOUTH, MOUTH}, {MOUTH, -MOUTH}, {-MOUTH, -MOUTH}}) {
            for (int y = 1; y <= 3; y++) p.set(cx + o[0], top + y, cz + o[1], "deepslate_brick_wall");
            p.set(cx + o[0], top + 4, cz + o[1], "shroomlight");
        }
    }
}
