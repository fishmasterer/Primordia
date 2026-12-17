package dev.primordia.core.civ.rival;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.OptionalDouble;

/**
 * The risky side of trade (trade-risk-design.md; win-routes 2.1, 2.2): a hostile rival may rob one crew delivery a
 * day, more often on a poor road, and Waystations along a route guard it. Pure numbers and the coverage rule.
 */
public final class RobberyRules {
    private RobberyRules() {}

    /** Robbers in an ambush: {@link #RAIDERS}, one more on a coin flip. */
    public static final int RAIDERS = 3;
    /** A member this close to the spot springs the ambush. */
    public static final int SPRING = 48;
    /** A Waystation guards this far along the route, each way. */
    public static final int REACH = 128;
    /** ...if it stands within this distance of the route's line. */
    public static final int LANE = 64;
    /** The first stretch from the Hall is the town's own land: always guarded. */
    public static final int HOME = 128;
    /** Robberies by one rival on one route that turn the road red. */
    public static final int RED = 3;
    /** Materials a Waystation costs. */
    public static final int WAYSTATION_COST = 20;
    /** Cheer each member near a cleared ambush gets. */
    public static final int CHEER = 3;

    /** The chance a marked route is robbed today, by its grade. */
    public static double chance(TradeRoute.Grade grade) {
        return switch (grade) {
            case TRAIL -> 0.5;
            case ROAD -> 0.3;
            case RAIL -> 0.1;
        };
    }

    public static boolean robs(TradeRoute.Grade grade, double roll) {
        return roll < chance(grade);
    }

    /** One Nether block is this many surface blocks: a Nether road is measured in Nether blocks. */
    public static final int NETHER_SCALE = 8;
    /** An unguarded Nether road's Trail is robbed this often (one grade worse than Trail). */
    public static final double NETHER_TRAIL = 0.6;

    /**
     * The chance a route is robbed today. An unguarded Nether road is robbed one grade worse than its surface grade
     * (Nether design, step 4): Rail as Road, Road as Trail, Trail at 60%.
     */
    public static double chance(TradeRoute.Grade grade, boolean nether) {
        if (!nether) return chance(grade);
        return grade == TradeRoute.Grade.TRAIL ? NETHER_TRAIL : chance(TradeRoute.Grade.of(grade.ordinal() - 1));
    }

    public static boolean robs(TradeRoute.Grade grade, boolean nether, double roll) {
        return roll < chance(grade, nether);
    }

    public static int raiders(double roll) {
        return RAIDERS + (roll < 0.5 ? 1 : 0);
    }

    /** Where a Waystation stands relative to a route: how far along it and how far off its line. */
    public record Along(double t, double off) {}

    /** Projects a point onto the route from (hx, hz) to (cx, cz). */
    public static Along along(double hx, double hz, double cx, double cz, double x, double z) {
        double dx = cx - hx, dz = cz - hz, len = Math.sqrt(dx * dx + dz * dz);
        if (len < 1e-6) return new Along(0, Math.hypot(x - hx, z - hz));
        double ux = dx / len, uz = dz / len, px = x - hx, pz = z - hz;
        return new Along(px * ux + pz * uz, Math.abs(px * uz - pz * ux));
    }

    /**
     * The middle of the first unguarded stretch of a route {@code length} long, or empty when it is guarded end to end.
     * The first {@link #HOME} blocks are guarded; each Waystation within {@link #LANE} of the line guards {@link #REACH}
     * either way of where it stands along it.
     */
    public static OptionalDouble gap(double length, List<Along> waystations) {
        List<double[]> spans = new ArrayList<>();
        spans.add(new double[] {0, HOME});
        for (Along w : waystations) if (w.off() <= LANE) spans.add(new double[] {w.t() - REACH, w.t() + REACH});
        spans.sort(Comparator.comparingDouble(s -> s[0]));
        double reached = 0;
        for (double[] s : spans) {
            if (s[0] > reached) break;
            reached = Math.max(reached, s[1]);
        }
        if (reached >= length) return OptionalDouble.empty();
        double next = length;
        for (double[] s : spans) if (s[0] > reached) { next = Math.min(next, s[0]); }
        return OptionalDouble.of((reached + Math.min(next, length)) / 2);
    }

    public static boolean red(int robbedBy) {
        return robbedBy >= RED;
    }
}
