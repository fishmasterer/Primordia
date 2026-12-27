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
                case CITY, GREAT_CITY -> STONE;
            };
        }
    }

    /** Half-width of the square (city-design spec section 6: 21 x 21). */
    public static final int SQUARE = dev.primordia.core.civ.CityGrid.SQUARE;

    /** Half-width of the streets of a size: a village's lanes end inside its fence, a town's and city's at the wall street. */
    public static int gridEdge(CitySize size) {
        return size == CitySize.VILLAGE ? dev.primordia.core.civ.CityBuilder.VILLAGE_HALF - 1 : dev.primordia.core.civ.CityGrid.WALL - 1;
    }

    /** Half-width of the wall ring: the wall's inner face. */
    public static int wallRing(CitySize size) {
        return dev.primordia.core.civ.CityGrid.WALL;
    }

    /**
     * Half-width of the ground a city of this size covers: a village's 43 across; a town's and city's 81 inside the
     * wall's towers, with gate turrets and a Martial ditch beyond them; plus a block. Only a square city's and a planet's:
     * for any city in the world ask {@link RivalCity#beyond} or {@link RivalCity#reach}.
     */
    public static int footprint(CitySize size) {
        return size == CitySize.VILLAGE ? dev.primordia.core.civ.CityBuilder.VILLAGE_HALF + 1 : dev.primordia.core.civ.CityBuilder.WALLED_HALF + 1;
    }

    /** The most ground a city can ever cover: what it claims from the start, so it can grow without meeting claims. */
    public static int maxFootprint() {
        return footprint(CitySize.CITY);
    }

    /** What sits at a wall-ring offset: wall, gate, or nothing (not on the ring, or no wall at this size). */
    public enum WallPart { WALL, GATE }

    public static Optional<WallPart> wallAt(int dx, int dz, CitySize size) {
        if (Wall.of(size) == Wall.NONE) return Optional.empty();
        int r = wallRing(size);
        int ax = Math.abs(dx), az = Math.abs(dz);
        if (Math.max(ax, az) != r) return Optional.empty();
        return Optional.of(Math.min(ax, az) <= dev.primordia.core.civ.CityGrid.AVENUE ? WallPart.GATE : WallPart.WALL);
    }

    /** Every wall-ring offset of a size, gates included, in a fixed order. */
    public static List<int[]> wallCells(CitySize size) {
        List<int[]> out = new ArrayList<>();
        if (Wall.of(size) == Wall.NONE) return out;
        int r = wallRing(size);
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
    public static final int PLAN_VERSION = 2;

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

    public static int rowsPerPass(boolean watched) {
        return watched ? PER_PASS : UNWATCHED_PER_PASS;
    }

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
        List<int[]> out = new ArrayList<>();
        for (int x = -half; x <= half; x += 4) for (int z = -half; z <= half; z += 4) out.add(new int[]{x, z});
        for (int i = -half; i <= half; i += 4) {
            out.add(new int[]{half, i});
            out.add(new int[]{i, half});
        }
        out.add(new int[]{half, half});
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
