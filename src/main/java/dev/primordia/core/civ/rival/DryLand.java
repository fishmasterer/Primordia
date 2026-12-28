package dev.primordia.core.civ.rival;

import java.util.List;
import java.util.Optional;

/**
 * Land a people can stand on, judged by the world's noise before any of it is loaded ({@link CoastRules.Land}), and the
 * walk out from a spot that turned out not to be (0.40.0 playtest: a city tried the same lake nine times, and nearly half
 * of all new cities were put on ground too wet to build on, because only the biome at the middle was looked at).
 */
public final class DryLand {
    private DryLand() {}

    /** Blocks between the spots of a search: about half a village, so the next one is other ground. */
    public static final int STEP = 56;
    /** Spots looked at before a city has no land in reach: some 1400 blocks out. */
    public static final int SPOTS = 625;
    /** A spot this near one that failed is the same spot. */
    public static final int SAME = 40;
    /** One column in this many may be wet where a city is newly put: fewer than {@link RivalCityLayout#WET_SHARE}, as the noise is a guess. */
    public static final int NEW_SHARE = 14;

    private static final double GOLDEN = Math.PI * (3 - Math.sqrt(5));

    public interface Spot {
        boolean at(int x, int z);
    }

    /** The {@code n}-th spot of a search, from 1: evenly over the ground round the first, nearest first, none twice. */
    public static int[] spot(int x, int z, int n) {
        double a = n * GOLDEN, d = STEP * Math.sqrt(n);
        return new int[]{(int) Math.round(x + Math.cos(a) * d), (int) Math.round(z + Math.sin(a) * d)};
    }

    /** The nearest spot round {@code x, z} that {@code fits} and is none of those that {@code failed}; empty if there is no land in reach. */
    public static Optional<int[]> search(int x, int z, List<int[]> failed, Spot fits) {
        for (int n = 1; n <= SPOTS; n++) {
            int[] at = spot(x, z, n);
            if (!failed(failed, at[0], at[1]) && fits.at(at[0], at[1])) return Optional.of(at);
        }
        return Optional.empty();
    }

    public interface Relief {
        int at(int x, int z);
    }

    /**
     * A spot round {@code x, z} for a wide place, which can't stand just anywhere: the nearest whose ground rises and falls no more than
     * {@code flat}, or else the flattest of the {@code looks} nearest that fit. Empty if all of those are over {@code most}.
     */
    public static Optional<int[]> flattest(int x, int z, List<int[]> failed, Spot fits, Relief relief, int flat, int most, int looks) {
        Search s = new Search(x, z, failed, fits, flat, most, looks);
        while (!s.over()) s.next().ifPresent(at -> s.saw(at, relief.at(at[0], at[1])));
        return s.found();
    }

    /** What {@link Search#saw} is told of ground that is no land for a place. It doesn't count as one of the looks. */
    public static final int WET = Integer.MAX_VALUE;

    /** The search of {@link #flattest}, one spot at a time, for whoever reads the ground elsewhere: where there is no land that is thousands of columns. */
    public static final class Search {
        private final int x, z, flat;
        private final List<int[]> failed;
        private final Spot fits;
        private int n = 1, looks, least;
        private int[] best;

        public Search(int x, int z, List<int[]> failed, Spot fits, int flat, int most, int looks) {
            this.x = x;
            this.z = z;
            this.failed = failed;
            this.fits = fits;
            this.flat = flat;
            this.looks = looks;
            this.least = most + 1;
        }

        public boolean over() {
            return n > SPOTS || looks <= 0;
        }

        /** Goes on to the next spot, and gives it if its ground is worth reading: {@link #saw} is told then. */
        public Optional<int[]> next() {
            int[] at = spot(x, z, n++);
            return failed(failed, at[0], at[1]) || !fits.at(at[0], at[1]) ? Optional.empty() : Optional.of(at);
        }

        /** How much the ground at a spot rises and falls, or {@link #WET}. */
        public void saw(int[] at, int relief) {
            if (relief == WET) return;
            looks--;
            if (relief < least) {
                least = relief;
                best = at;
            }
            if (relief <= flat) looks = 0;
        }

        /** What it has found: the answer once it is over. */
        public Optional<int[]> found() {
            return Optional.ofNullable(best);
        }
    }

    /** How much the ground of a place rises and falls, or {@link #WET} if it isn't dry enough for one. Reads the land only, so any thread may ask. */
    public static int ground(CoastRules.Land land, int x, int z, int half, int most) {
        return city(land, x, z, half, NEW_SHARE) ? relief(land, x, z, half, most) : WET;
    }

    public static boolean failed(List<int[]> failed, int x, int z) {
        for (int[] f : failed) if (Math.hypot(f[0] - x, f[1] - z) < SAME) return true;
        return false;
    }

    /**
     * Whether a city's ground is dry enough: every column of its square, and all but one in {@code share} of the ground
     * {@code half} out from its middle. The middle is read first, so open water is turned away at once.
     */
    public static boolean city(CoastRules.Land land, int x, int z, int half, int share) {
        int p = RivalCityLayout.SQUARE;
        if (wet(land, x, z)) return false;
        for (int dx = -p; dx <= p; dx += p / 2) for (int dz = -p; dz <= p; dz += p / 2) if (wet(land, x + dx, z + dz)) return false;
        return around(land, x, z, half, share);
    }

    /** Whether all but one in {@code share} columns of the square {@code half} out from {@code x, z} are dry. */
    public static boolean around(CoastRules.Land land, int x, int z, int half, int share) {
        int all = 49, wet = 0;
        for (int i = -3; i <= 3; i++) for (int k = -3; k <= 3; k++)
            if (wet(land, x + half * i / 3, z + half * k / 3) && ++wet * share > all) return false;
        return true;
    }

    /** How much the ground {@code half} out from {@code x, z} rises and falls: 25 columns, and no more once it is over {@code most}. */
    public static int relief(CoastRules.Land land, int x, int z, int half, int most) {
        int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
        for (int i : new int[] {0, -2, 2, -1, 1}) for (int k : new int[] {0, -2, 2, -1, 1}) {
            int y = Math.max(land.seaLevel(), land.ground(x + half * i / 2, z + half * k / 2));
            low = Math.min(low, y);
            high = Math.max(high, y);
            if (high - low > most) return high - low;
        }
        return high - low;
    }

    /** Whether water stands over a place's ground; in a marsh the lowest ground is under water too, which the noise doesn't show. */
    static boolean wet(CoastRules.Land land, int x, int z) {
        return !land.dry(x, z) || land.marsh(x, z) && land.ground(x, z) == land.seaLevel();
    }
}
