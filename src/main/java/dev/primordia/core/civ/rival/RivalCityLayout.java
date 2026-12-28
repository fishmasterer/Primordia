package dev.primordia.core.civ.rival;

import dev.primordia.core.civ.CitySize;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Where a rival city's blocks go: the 81 x 81 {@link dev.primordia.core.civ.CityGrid} plan of the city-design spec,
 * built whole by {@link dev.primordia.core.civ.CityBuilder} in its trait's look, with a wall by size: a fence for a
 * village, a palisade for a town, stone for a city, with a gate where each avenue meets it. Pure: the mod side asks
 * this where to put things.
 */
public final class RivalCityLayout {
    private RivalCityLayout() {}

    /** The wall a city of each size has. */
    public enum Wall {
        NONE(0), PALISADE(3), STONE(4);

        /** Blocks high above the ground. */
        public final int height;

        Wall(int height) {
            this.height = height;
        }

        public static Wall of(CitySize size) {
            return switch (size) {
                case VILLAGE -> NONE;
                case TOWN -> PALISADE;
                case CITY, GREAT_CITY, CAPITAL, CASTLE -> STONE;
            };
        }
    }

    /** Half-width of the square (city-design spec section 6: 21 x 21). */
    public static final int SQUARE = dev.primordia.core.civ.CityGrid.SQUARE;

    /** Half-width of the streets of a size: a village's lanes end inside its fence, a town's and city's at the wall street. */
    public static int gridEdge(CitySize size) {
        return size == CitySize.VILLAGE ? dev.primordia.core.civ.CityBuilder.VILLAGE_HALF - 1 : wallRing(size) - 1;
    }

    /** Half-width of the wall ring: the wall's inner face. A castle's stands so far out only where it is attacked ({@link dev.primordia.core.civ.CastlePlan#out}). */
    public static int wallRing(CitySize size) {
        return size == CitySize.CASTLE ? dev.primordia.core.civ.CastlePlan.RING : dev.primordia.core.civ.CityGrid.WALL;
    }

    /**
     * Half-width of the ground a city of this size covers: a village's 43 across; a town's and city's 81 inside the
     * wall's towers, with gate turrets and a Martial ditch beyond them; a castle's 153 the same way; plus a block. Only a square city's, a planet's and a castle's:
     * for any city in the world ask {@link RivalCity#beyond} or {@link RivalCity#reach}.
     */
    public static int footprint(CitySize size) {
        if (size == CitySize.CASTLE) return dev.primordia.core.civ.CastlePlan.HALF + 1;
        return size == CitySize.VILLAGE ? dev.primordia.core.civ.CityBuilder.VILLAGE_HALF + 1 : dev.primordia.core.civ.CityBuilder.WALLED_HALF + 1;
    }

    /** Half the width of the ground every city was laid on when all of them were 81 across. Never changes: cities in older worlds hold just that. */
    public static final int USUAL_HALF = 43;

    /** The most ground a city can ever cover: what it claims from the start, so it can grow without meeting claims. */
    public static int maxFootprint() {
        return footprint(CitySize.CITY);
    }

    /** The most ground a place of this size can come to cover: a city's, or a castle's own, which never grows. */
    public static int maxFootprint(CitySize size) {
        return size == CitySize.CASTLE ? footprint(size) : maxFootprint();
    }

    /** As above, east and west and north and south apart. */
    public static Extent extent(CitySize size) {
        return Extent.square(maxFootprint(size));
    }

    /** What sits at a wall-ring offset: wall, gate, or nothing (not on the ring, or no wall at this size). */
    public enum WallPart { WALL, GATE }

    public static Optional<WallPart> wallAt(int dx, int dz, CitySize size) {
        if (Wall.of(size) == Wall.NONE) return Optional.empty();
        int r = wallRing(size);
        int ax = Math.abs(dx), az = Math.abs(dz);
        if (size == CitySize.CASTLE) return dev.primordia.core.civ.CastlePlan.out(dx, dz) != 0 ? Optional.empty()
                : Optional.of(dz == r && ax <= dev.primordia.core.civ.CityGrid.AVENUE ? WallPart.GATE : WallPart.WALL);
        if (Math.max(ax, az) != r) return Optional.empty();
        return Optional.of(Math.min(ax, az) <= dev.primordia.core.civ.CityGrid.AVENUE ? WallPart.GATE : WallPart.WALL);
    }

    /** Every wall-ring offset of a size, gates included, in a fixed order. */
    public static List<int[]> wallCells(CitySize size) {
        List<int[]> out = new ArrayList<>();
        if (Wall.of(size) == Wall.NONE) return out;
        int r = wallRing(size);
        if (size == CitySize.CASTLE) {
            for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) if (dev.primordia.core.civ.CastlePlan.out(x, z) == 0) out.add(new int[]{x, z});
            return out;
        }
        for (int i = -r; i <= r; i++) {
            out.add(new int[]{i, -r});
            out.add(new int[]{i, r});
            if (i != -r && i != r) {
                out.add(new int[]{-r, i});
                out.add(new int[]{r, i});
            }
        }
        return out;
    }

    /** Where the market keeper stands: in front of the stall on the square's south-east side. */
    public static final int[] KEEPER = {4, 8};
    /**
     * Where the market keeper sits at night: inside the Hall, at the treasury's bars, out of the weather but still
     * reachable from the square (through the arcade, or a Keep's east door).
     */
    public static final int[] NIGHT_DESK = {dev.primordia.core.civ.CityGrid.HALL_X1 - 5, dev.primordia.core.civ.CityGrid.HALL_Z1 - 3};
    /** Where the chief goes in for the night: inside the Hall's west arcade, by the archive (a Keep's west door). */
    public static final int[] CHIEF_HALL = {dev.primordia.core.civ.CityGrid.HALL_X0 + 4, dev.primordia.core.civ.CityGrid.HALL_Z1 - 2};

    /** Rows of the city stamped in one pass, and the ticks between passes: a whole city goes down in about half a minute. */
    public static final int PER_PASS = 6, PASS_TICKS = 40;
    /**
     * Rows a pass while nobody stands close enough to watch ({@link #WATCHED} blocks): the city is mostly up before a
     * player walks in, instead of rising six rows every two seconds in front of them (0.24 playtest: "why do cities
     * take so long to load even after the player is already there?"). Its ground loads at view distance, well before.
     */
    public static final int UNWATCHED_PER_PASS = 16, WATCHED = 48;

    /**
     * The city plan's version. Raise it whenever CityBuilder changes what a city looks like: every standing city built
     * to an older version is stamped again, a few rows a pass, so fixes reach cities already in a world (0.24.10
     * playtest: a shop still had its knocked-out front after the fix, because the city was built before it).
     */
    public static final int PLAN_VERSION = 3;

    /**
     * A city built to this version or later isn't stamped again: only what {@code PlanTidy} does to its plan is done to it, and
     * what players built or changed there stays. 3: lamps, beds, ladders and windows put right.
     */
    public static final int MENDABLE = 2;

    /**
     * The same for a city on a plan ({@code BigCityBuilder}), which isn't stamped again but goes from the plan it was built on to
     * the one there is now, block by block, so what players built there stays (docs/big-cities.md, "Mending"). 3: houses keep
     * their walls and awnings in a village and a town, and what {@code PlanTidy} puts right. 4: the keep has a great hall.
     * 5: the ground under its yard is solid, and a paved way leads to the door.
     */
    public static final int BIG_PLAN_VERSION = 5;

    /** The same for a castle ({@code CastlePlan}), which is mended as a square city is. 4: its keep is a great hall. */
    public static final int CASTLE_PLAN_VERSION = 4;

    /** The version a place without a plan of a big city's is built to now. */
    public static int version(boolean castle) {
        return castle ? CASTLE_PLAN_VERSION : PLAN_VERSION;
    }

    /** How wide the graded ring round a city is: the land meets the city's level over this many blocks. */
    public static final int TAPER = 12;

    /**
     * The graded ground height {@code d} blocks out from a city's edge (1..TAPER): from the city's level {@code city}
     * to the land's own {@code land}, eased so the bank is gentle at both ends.
     */
    public static int taperHeight(int city, int land, int d) {
        return taperHeight(city, land, d, TAPER);
    }

    /** As {@link #taperHeight(int, int, int)} over a ring {@code width} blocks wide (a tribe camp's is narrower). */
    public static int taperHeight(int city, int land, int d, int width) {
        if (d <= 0) return city;
        if (d > width) return land;
        double t = (double) d / (width + 1);
        double ease = t * t * (3 - 2 * t);
        return (int) Math.round(city + (land - city) * ease);
    }

    /** Beside a city the land lies level this far, and then may rise or fall so much a block and stay as it is. */
    private static final double LEVEL = 2, GENTLE = 0.6;
    /** The most a bank's foot wanders in and out. */
    private static final double WANDER = 2.5;

    /**
     * The height of the bank round a city at a spot {@code d} blocks out, of {@code width} it is wide: the land's own wherever that is gentle
     * already, so a bank is only where one is needed, and it wanders a little instead of running in steps along a line.
     */
    public static int bankHeight(int city, int land, double d, int width, int x, int z) {
        double from = d + WANDER * wander(x, z) * Math.clamp((d - 1) / 6, 0, 1) * Math.clamp((width - d) / 6, 0, 1);
        int apart = Math.abs(land - city);
        double kept = Math.max(0, from - LEVEL) * GENTLE;
        if (d > width || apart <= kept) return land;
        double t = Math.clamp(from / (width + 1), 0, 1), to = Math.min(apart, Math.max(kept, apart * t * t * (3 - 2 * t)));
        return (int) Math.round(city + Math.signum(land - city) * to);
    }

    /** Smooth over some blocks, from -1 to 1, and the same at a spot every time. */
    private static double wander(int x, int z) {
        int grid = 9, gx = Math.floorDiv(x, grid), gz = Math.floorDiv(z, grid);
        double u = Math.floorMod(x, grid) / (double) grid, v = Math.floorMod(z, grid) / (double) grid;
        u = u * u * (3 - 2 * u);
        v = v * v * (3 - 2 * v);
        double a = knot(gx, gz) + u * (knot(gx + 1, gz) - knot(gx, gz)), b = knot(gx, gz + 1) + u * (knot(gx + 1, gz + 1) - knot(gx, gz + 1));
        return 2 * (a + v * (b - a)) - 1;
    }

    private static double knot(int x, int z) {
        return dev.primordia.core.tribe.CampPlan.h(x, 0, z, 23);
    }

    public static int rowsPerPass(boolean watched) {
        return watched ? PER_PASS : UNWATCHED_PER_PASS;
    }

    /** As above for a place {@code half} its width: the wider it is, the fewer rows, so a pass is never more columns than a city's. */
    public static int rowsPerPass(boolean watched, int half) {
        return Math.max(2, rowsPerPass(watched) * USUAL_HALF / Math.max(half, USUAL_HALF));
    }

    /** A place wider than any city was when cities were 81 across: its ground falls and rises more, so it gets a wider bank. */
    public static boolean wide(int half) {
        return half > USUAL_HALF;
    }

    /** How wide the graded ring is round a place {@code half} its width. A small city's was {@link #TAPER} once: on a hill it stood on steep steps. */
    public static int bank(int half) {
        return WIDE_BANK;
    }

    /** The graded ring round a wide place: a hill of thirty blocks beside it is still a slope one can walk. */
    public static final int WIDE_BANK = 32;
    /** Blocks a wide place's ground may rise and fall, by the land's noise, where it is newly put: so much is flat enough to stop looking, and more than the second is never taken. */
    public static final int WIDE_FLAT = 14, WIDE_STEEP = 32;
    /** Spots looked at for a wide place: the noise of each takes a few thousandths of a second. */
    public static final int WIDE_LOOKS = 40;

    // ---- the site ---------------------------------------------------------------------------------------------

    /** Whether ground can hold a city. */
    public enum Site { GOOD, WET, STEEP, CLAIMED, BUILT }

    /** The plaza may rise or fall this much at most (design); the rest of the footprint twice that. */
    public static final int PLAZA_RANGE = 6, FOOTPRINT_RANGE = 12;
    /** More than one sample in this many wet and the site is wet. */
    public static final int WET_SHARE = 8;

    /** One sampled column: its offset from the centre, its ground height, and whether water tops it. */
    public record Sample(int dx, int dz, int y, boolean wet) {}

    /** Offsets to sample over a footprint: every 4 blocks, edges included. */
    public static List<int[]> sampleOffsets(int half) {
        return sampleOffsets(Extent.square(half));
    }

    public static List<int[]> sampleOffsets(Extent of) {
        List<int[]> out = new ArrayList<>();
        for (int x = -of.x(); x <= of.x(); x += 4) for (int z = -of.z(); z <= of.z(); z += 4) out.add(new int[]{x, z});
        for (int z = -of.z(); z <= of.z(); z += 4) out.add(new int[]{of.x(), z});
        for (int x = -of.x(); x <= of.x(); x += 4) out.add(new int[]{x, of.z()});
        out.add(new int[]{of.x(), of.z()});
        int p = SQUARE;
        for (int[] o : new int[][]{{0, 0}, {p, p}, {-p, p}, {p, -p}, {-p, -p}}) out.add(o);
        return out;
    }

    /**
     * Judges the sampled ground: wet if any plaza column is water or more than one in {@link #WET_SHARE} of the
     * footprint is; steep if the plaza's heights spread more than {@link #PLAZA_RANGE} or the footprint's more than
     * {@link #FOOTPRINT_RANGE}.
     */
    public static Site judge(List<Sample> samples) {
        int wet = 0, pMin = Integer.MAX_VALUE, pMax = Integer.MIN_VALUE, fMin = Integer.MAX_VALUE, fMax = Integer.MIN_VALUE;
        for (Sample s : samples) {
            boolean plaza = Math.abs(s.dx()) <= SQUARE && Math.abs(s.dz()) <= SQUARE;
            if (s.wet()) {
                if (plaza) return Site.WET;
                wet++;
            }
            if (plaza) { pMin = Math.min(pMin, s.y()); pMax = Math.max(pMax, s.y()); }
            fMin = Math.min(fMin, s.y());
            fMax = Math.max(fMax, s.y());
        }
        if (!samples.isEmpty() && wet * WET_SHARE > samples.size()) return Site.WET;
        if (pMax != Integer.MIN_VALUE && pMax - pMin > PLAZA_RANGE) return Site.STEEP;
        if (fMax - fMin > FOOTPRINT_RANGE) return Site.STEEP;
        return Site.GOOD;
    }

    /**
     * Failed tries before a city builds on steep ground where it stands. None (0.24.6 playtest log: a city in the
     * hills hopped 45 blocks a minute, the count started over at each reload, and it was never built while the player
     * stood there). Its columns are levelled as it is stamped; only water, a claim or someone's build turn it away.
     */
    public static final int STEEP_TRIES = 0;

    /** Whether a city lays on a site judged {@code site} after {@code tries} failed tries. */
    public static boolean accepts(Site site, int tries) {
        return site == Site.GOOD || (site == Site.STEEP && tries >= STEEP_TRIES);
    }

    /** Whether a city that failed on {@code site} after {@code tries} failed tries looks elsewhere, or waits to build here. */
    public static boolean movesOn(Site site, int tries) {
        return site != Site.STEEP || tries < STEEP_TRIES;
    }

    /** The plaza's level: the middle of its sampled heights, so the city sits in its ground rather than on a peak. */
    public static int plazaY(List<Sample> samples) {
        List<Integer> ys = new ArrayList<>();
        for (Sample s : samples) if (Math.abs(s.dx()) <= SQUARE && Math.abs(s.dz()) <= SQUARE) ys.add(s.y());
        if (ys.isEmpty()) for (Sample s : samples) ys.add(s.y());
        ys.sort(Integer::compare);
        return ys.get(ys.size() / 2);
    }
}
