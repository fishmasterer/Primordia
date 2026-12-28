package dev.primordia.core.civ;

import dev.primordia.core.civ.rival.CityGround;

import java.util.List;
import java.util.Optional;

/**
 * The keep of a lord (docs/castles.md, "The great hall"): one strong building with a single high room in it, where they receive whoever
 * is let in and where a siege has its last fight. Its front, with the only way in, looks south. Going in, the middle is clear from wall to
 * dais, long tables stand under a gallery on either side, and the high seat is at the far end. It stands in a big city's keep and in a castle.
 *
 * <p>Spots are offsets from the middle of the front wall: {@code x} east, {@code y} up from the ground it stands on (feet at 1), and
 * {@code z} south, so everything inside has a {@code z} below 0.
 */
public final class GreatHall {
    private GreatHall() {}

    /** Half its width, and how deep it is, walls and all: 23 by 27. */
    public static final int HALF = 11, DEEP = 27;
    /** How high its walls stand, and the floor of its gallery. */
    static final int HIGH = 14, GALLERY = 5;
    private static final int HIGH_IN = HIGH - 1;
    /** Where the step of the dais is, counted from the front wall. */
    public static final int STEP = 22;

    /** A place in it. */
    public record Spot(int x, int y, int z) {}

    /** The clear floor: 15 wide and 21 deep, with nothing on it but a carpet, and nothing over it lower than 7. */
    public static final Spot CLEAR_FROM = new Spot(-7, 1, -21), CLEAR_TO = new Spot(7, 1, -1);
    /** Just inside the way in, before the door outside, and in front of the high seat. */
    public static final Spot DOOR = new Spot(0, 1, -2), DOORSTEP = new Spot(0, 1, 3), SEAT = new Spot(0, 2, -23);
    /** All the room inside its walls, under the ceiling, dais and gallery too. */
    public static final Spot IN_FROM = new Spot(-HALF + 1, 1, -DEEP + 2), IN_TO = new Spot(HALF - 1, HIGH_IN, -1);
    /** The middle of the floor, under the bell: where a siege's last stand is made, with 5 clear blocks every way. */
    public static final Spot STAND = new Spot(0, 1, -14);
    /** The middles of two lines that face each other: those who come in, and those who hold it. */
    public static final Spot COMING = new Spot(0, 1, -4), HOLDING = new Spot(0, 1, -18);
    /** Where somebody who shoots stands on the gallery, and the stair to it is behind the door on either side. */
    public static final List<Spot> SHOOTERS = List.of(new Spot(-9, 6, -10), new Spot(9, 6, -10), new Spot(-9, 6, -17), new Spot(9, 6, -17));
    /** Beside the high seat, the nearest first: a lord's family, and other lords. */
    public static final List<Spot> BESIDE = List.of(new Spot(-3, 2, -23), new Spot(3, 2, -23), new Spot(-6, 2, -23), new Spot(6, 2, -23));
    /** On the floor by the tables, for guests and those who wait on them. */
    public static final List<Spot> GUESTS = List.of(new Spot(-6, 1, -12), new Spot(6, 1, -14), new Spot(6, 1, -9), new Spot(-6, 1, -18));
    /** On either side of the way in, outside. */
    public static final List<Spot> GUARDS = List.of(new Spot(-4, 1, 2), new Spot(4, 1, 2));

    /** Where a hall stands: the middle of its front wall on the ground, as offsets from the bell stone, and how it is turned. */
    public record Place(int x, int y, int z, int turn) {
        /** Where one of its spots is, as offsets from the bell stone. */
        public int[] of(Spot s) {
            int[] at = CityGround.turned(s.x(), s.z(), turn);
            return new int[] {x + at[0], y + s.y(), z + at[1]};
        }
    }

    /**
     * Where the hall is in a place that has built this size to this version of its plan. Empty where there is none: a square city, one on
     * a plan that is no city yet, and one that still has the keep it was first built with.
     */
    public static Optional<Place> place(CityGround on, CitySize built, int version) {
        if (built == CitySize.CASTLE) return version < 4 ? Optional.empty() : Optional.of(new Place(0, 0, CastlePlan.HALL_FRONT, 0));
        if (!on.planned() || !built.atLeast(CitySize.CITY) || version < 4) return Optional.empty();
        CityShape s = on.shape().orElseThrow();
        int[] at = CityGround.turned(s.keepX, s.keepZ + BigCityBuilder.HALL_FRONT, on.turn());
        return Optional.of(new Place(at[0], s.keepRise, at[1], on.turn()));
    }

    /** Where something of the hall is, counted from its middle-front, in a plan. */
    private static final class Put {
        final CityBuilder.Plan p;
        final int cx, y, front;

        Put(CityBuilder.Plan p, int cx, int y, int front) {
            this.p = p;
            this.cx = cx;
            this.y = y;
            this.front = front;
        }

        /** {@code d} blocks in from the front wall. */
        void set(int x, int yy, int d, String b) {
            p.set(cx + x, y + yy, front - d, b);
        }

        void both(int x, int yy, int d, String west, String east) {
            set(-x, yy, d, west);
            set(x, yy, d, east);
        }
    }

    /** Builds it with the middle of its front wall at {@code cx}, {@code front}, on ground at {@code y}. */
    static void build(CityBuilder.Plan p, CityKit k, int cx, int y, int front, int seed) {
        Put to = new Put(p, cx, y, front);
        int back = DEEP - 1;
        CityKit.Mix stone = k.wallStone();
        for (int x = -HALF; x <= HALF; x++)
            for (int d = 0; d <= back; d++) {
                boolean edge = Math.abs(x) == HALF || d == 0 || d == back;
                to.set(x, 0, d, edge ? stone.at(cx + x, 0, front - d) : k.floor());
                for (int h = 1; h < HIGH; h++) to.set(x, h, d, edge ? stone.at(cx + x, h, front - d) : "air");
                to.set(x, HIGH, d, edge ? stone.at(cx + x, HIGH, front - d) : k.planks());
            }
        door(to, k);
        windows(to, k);
        gallery(to, k);
        tables(to, k, seed);
        dais(to, k);
        lights(to, k);
        roof(to, k);
    }

    /** The way in, 3 wide and 4 high, never shut, under a raised grating, between two piers with the city's colours. */
    private static void door(Put to, CityKit k) {
        for (int x = -1; x <= 1; x++) {
            for (int h = 1; h <= 4; h++) to.set(x, h, 0, "air");
            to.set(x, 5, 0, "iron_bars");
            to.set(x, 0, 0, k.pave().at(x, 0, 0));
        }
        for (int s : new int[] {-1, 1}) {
            for (int h = 1; h <= 7; h++) to.set(2 * s, h, -1, k.wallStone().at(2 * s, h, 0));
            to.set(s, 6, -1, k.trim() + "_stairs[facing=" + (s < 0 ? "west" : "east") + ",half=top]");
            to.set(s, 7, -1, k.wallStone().at(s, 7, 0));
            for (int x : new int[] {5, 8}) to.set(s * x, 5, -1, k.hi() + "_wall_banner[facing=south]");
        }
        to.set(0, 6, -1, k.trim() + "_slab[type=top]");
        to.set(0, 7, -1, k.wallStone().at(0, 7, 0));
        to.set(0, 8, -1, k.hi() + "_banner[rotation=0]");
    }

    /** Slits below, tall lights above the gallery, and coloured glass behind the high seat. */
    private static void windows(Put to, CityKit k) {
        for (int d = 9; d <= 17; d += 4) {
            to.both(HALF, 2, d, "iron_bars", "iron_bars");
            for (int h = 7; h <= 10; h++) to.both(HALF, h, d, "glass_pane", "glass_pane");
        }
        for (int x : new int[] {-6, 6}) for (int h = 8; h <= 10; h++) to.set(x, h, 0, "glass_pane");
        for (int x = -2; x <= 2; x++) for (int h = 7; h <= 11 - Math.abs(x); h++) to.set(x, h, DEEP - 1, k.hi() + "_stained_glass_pane");
    }

    /** A walk along each side over the tables, 3 wide, with a stair up to it behind the front wall. */
    private static void gallery(Put to, CityKit k) {
        for (int d = 7; d <= STEP - 1; d++)
            for (int x = 8; x <= 10; x++) to.both(x, GALLERY, d, k.planks(), k.planks());
        for (int d = 7; d <= STEP - 1; d++) to.both(8, GALLERY + 1, d, k.fence(), k.fence());
        for (int x = 9; x <= 10; x++) to.both(x, GALLERY + 1, STEP - 1, k.fence(), k.fence());
        for (int i = 0; i < GALLERY; i++)
            for (int x = 9; x <= 10; x++) {
                String step = k.trim() + "_stairs[facing=north,half=bottom]";
                to.both(x, 1 + i, 2 + i, step, step);
                for (int h = 1; h <= i; h++) to.both(x, h, 2 + i, k.wallStone().at(-x, h, i), k.wallStone().at(x, h, i));
            }
        for (int d = 7; d <= STEP - 1; d += 7) for (int h = 1; h < GALLERY; h++) to.both(8, h, d, k.post() + "[axis=y]", k.post() + "[axis=y]");
        // Beams from post to post under the ceiling.
        for (int d = 7; d <= STEP - 1; d += 7) for (int x = -HALF + 1; x < HALF; x++) to.set(x, HIGH - 1, d, k.post() + "[axis=x]");
    }

    /** A long table under each gallery, laid for a feast, with a bench on both sides. */
    private static void tables(Put to, CityKit k, int seed) {
        String[] laid = {"cake", null, k.hi() + "_candle[candles=3,lit=true]", null, k.potted(seed), null, "white_candle[candles=2,lit=true]", null};
        for (int d = 8; d <= STEP - 2; d++) {
            if (d == 14) continue; // the post, and room to pass
            to.both(9, 1, d, k.wood() + "_slab[type=top]", k.wood() + "_slab[type=top]");
            for (int s : new int[] {-1, 1}) {
                String on = laid[Math.floorMod(d + (s < 0 ? 0 : 3) + seed, laid.length)];
                if (on != null) to.set(9 * s, 2, d, on);
            }
            to.both(10, 1, d, k.wood() + "_stairs[facing=west,half=bottom]", k.wood() + "_stairs[facing=east,half=bottom]");
            to.both(8, 1, d, k.wood() + "_stairs[facing=east,half=bottom]", k.wood() + "_stairs[facing=west,half=bottom]");
        }
    }

    /** One step up at the far end: the high seat under a canopy, seats beside it, and the way to it laid with carpet. */
    private static void dais(Put to, CityKit k) {
        int back = DEEP - 1;
        for (int d = 1; d < STEP; d++) for (int x = -1; x <= 1; x++) to.set(x, 1, d, k.carpet());
        for (int x = -HALF + 1; x < HALF; x++) {
            to.set(x, 1, STEP, k.trim() + "_stairs[facing=north,half=bottom]");
            for (int d = STEP + 1; d < back; d++) to.set(x, 1, d, k.stone().at(x, 1, d));
        }
        for (int x = -1; x <= 1; x++) to.set(x, 2, STEP + 1, k.carpet());
        // The high seat stands on a block of its own, with a tall back.
        int at = back - 1;
        to.set(0, 2, at, k.trim() + "_stairs[facing=north,half=bottom]");
        for (int s : new int[] {-1, 1}) {
            to.set(s, 2, at, k.post() + "[axis=y]");
            to.set(s, 3, at, "gold_block");
            for (int x : new int[] {3, 6}) to.set(s * x, 2, at, k.wood() + "_stairs[facing=north,half=bottom]");
            to.set(9 * s, 2, at, k.fence());
            to.set(9 * s, 3, at, k.look() == CityKit.Look.DEVOUT ? "sea_lantern" : "lantern");
        }
        for (int x : new int[] {-8, -5, 5, 8}) to.set(x, 6, at, k.hi() + "_wall_banner[facing=south]");
        for (int x = -2; x <= 2; x++) to.set(x, 6, at, k.wool());
        for (int s : new int[] {-1, 1}) for (int h = 5; h >= 4; h--) to.set(2 * s, h, at, k.hi() + "_wall_banner[facing=south]");
        for (int s : new int[] {-1, 1}) to.set(2 * s, 4, at, "air");
        to.set(0, 5, at, k.hi() + "_wall_banner[facing=south]");
        for (int d = 11; d <= 15; d += 4) to.both(HALF - 1, 9, d, k.hi() + "_wall_banner[facing=east]", k.hi() + "_wall_banner[facing=west]");
    }

    /** Wheels of lanterns on chains from the beams, and a lantern under the gallery. */
    private static void lights(Put to, CityKit k) {
        boolean sea = k.look() == CityKit.Look.DEVOUT;
        for (int d = 7; d <= STEP - 1; d += 7) {
            for (int h = HIGH - 2; h >= 10; h--) to.set(0, h, d, "chain[axis=y]");
            to.set(0, 9, d, k.planks());
            for (int[] a : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                to.set(a[0], 9, d + a[1], k.fence());
                to.set(2 * a[0], 9, d + 2 * a[1], k.fence());
                to.set(2 * a[0], 8, d + 2 * a[1], sea ? "sea_lantern" : "lantern[hanging=true]");
            }
        }
        to.set(0, 8, -STAND.z(), "bell[attachment=ceiling]");
        for (int d = 11; d <= 18; d += 7) to.both(9, GALLERY - 1, d, sea ? "sea_lantern" : "lantern[hanging=true]", sea ? "sea_lantern" : "lantern[hanging=true]");
    }

    /** A walk behind battlements round a roof of the land's own kind. */
    private static void roof(Put to, CityKit k) {
        int back = DEEP - 1, top = HIGH + 1;
        for (int x = -HALF; x <= HALF; x++)
            for (int d = 0; d <= back; d++) {
                if (Math.abs(x) != HALF && d != 0 && d != back) continue;
                to.set(x, top, d, k.wallStone().at(x, top, d));
                if ((x + d + HALF) % 2 == 0) to.set(x, top + 1, d, k.wallStone().at(x, top + 1, d));
            }
        LandShapes.Put at = (x, h, z, b) -> to.p.set(x, h, z, b);
        int x0 = to.cx - HALF + 2, x1 = to.cx + HALF - 2, z0 = to.front - back + 2, z1 = to.front - 2, y = to.y + top;
        switch (k.roofShape()) {
            case FLAT -> {
                for (int dz : new int[] {-7, 7}) LandShapes.dome(at, k, to.cx, to.front - back / 2 + dz, 5, y);
            }
            case STEEP -> LandShapes.steep(at, k, z0, z1, x0, x1, y, k.wallStone(), false);
            default -> {
                boolean hip = k.roofShape() == CityKit.RoofShape.HIP;
                for (int i = 0; x0 + i <= x1 - i; i++) {
                    int lo = x0 + i, hi = x1 - i, from = hip ? z0 + i : z0, till = hip ? z1 - i : z1;
                    for (int z = from; z <= till; z++) {
                        if (lo == hi) at.set(lo, y + i, z, k.roofSlab());
                        else {
                            at.set(lo, y + i, z, k.roofStair("east", false));
                            at.set(hi, y + i, z, k.roofStair("west", false));
                        }
                    }
                    for (int x = lo + 1; x < hi; x++) for (int z : new int[] {from, till})
                        at.set(x, y + i, z, hip ? k.roofStair(z == from ? "south" : "north", false) : k.wallStone().at(x, y + i, z));
                }
            }
        }
    }
}
