package dev.primordia.core.civ.war;

import dev.primordia.core.tribe.CampShots;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Finds where a line-up stands in a real place and where it is seen from, so that everybody in it can be seen: the ground has to be level and
 * free from one end of the line to the other, and no wall, roof or tree may be before any part of it. No game classes.
 */
public final class YardSearch {
    private YardSearch() {}

    /** What the world says about a spot. */
    public interface Ground {
        /** How high the floor is there, near the height that is asked for. */
        double floor(double[] at);

        /** Whether somebody could stand at that spot of the floor, out of the water. */
        boolean stands(double[] at);

        /** Whether nothing is between two spots. */
        boolean open(double[] a, double[] b);
    }

    /** The views that can be had of a line-up, the plain one first and the one for the least room last. */
    public interface Views {
        int count();

        CampShots.Shot at(double[] middle, double[] dir, int view);

        /** How much worse a view is than the plain one, all else being the same. */
        double cost(int view);
    }

    /** A place to try, and how much worse it is than the first. */
    public record Try(double[] at, double cost) {}

    /** @param shown how much of the line-up can be seen there, 0 to 1 */
    public record Found(double[] middle, double[] dir, int view, double shown) {}

    /** The rows of a line-up: how far to the viewer each is. */
    private static final double[] ROWS = {2.6, 0, -2.6, -4.2};
    /** The ground between the rows and before the line, where a thing would stand in the way, and the ground behind it, which is best open: how much each counts. */
    private static final double[] BEFORE = {-3.4, -1.9, -1.2, 0.8, 1.5, 3.3, 4, 4.8, 5.6}, BEHIND = {-6, -8.5, -11, -14};
    private static final double CLEAR_BEFORE = 0.5, CLEAR_BEHIND = 0.35;
    /** A single thing among them or before them, such as a bell, spoils a line-up nearly as much as several: so many spots with something on them do half of it. */
    private static final double ONE_THING = 3;
    /** How uneven the floor may be, how much higher or lower than wanted, and the most places that are looked at from every view. */
    private static final double STEP = 0.55, OFF = 3;
    private static final int LOOKED = 28;
    /** The part of the picture that is clear of the words, from the left, the top, the right and the bottom. */
    private static final double[] CLEAR = {0.02, 0.07, 0.98, 0.8};
    /** How much the worst part of the line counts beside all of it, and how much things before the line do that hide nobody. */
    private static final double WORST = 0.8, CLUTTER = 0.6;
    /** Where less of the line than this is seen, there is no room for one. */
    private static final double POOR = 0.4;

    private record Level(double[] middle, double[] dir, List<double[]> line, double good) {}

    /**
     * @param ways   the ways to the viewer that are tried, with their costs in {@code turns}
     * @param half   half the width of the line-up
     * @param behind something that is good to have in the picture, or null
     * @return null where there is no floor at any of the places
     */
    public static Found find(List<Try> tries, double[][] ways, double[] turns, double half, double aspect, double[] behind, Views views, Ground ground) {
        List<Level> all = new ArrayList<>();
        for (Try t : tries) {
            double[] on = {t.at[0], ground.floor(t.at), t.at[2]};
            if (Math.abs(on[1] - t.at[1]) > OFF) continue;
            for (int i = 0; i < ways.length; i++) all.add(level(on, ways[i], t.cost + turns[i], half, ground));
        }
        all.sort(Comparator.comparingDouble(Level::good).reversed());
        if (all.isEmpty()) return null;
        Found best = null;
        double most = Double.NEGATIVE_INFINITY;
        for (Level l : all.subList(0, Math.min(LOOKED, all.size()))) for (int v = 0; v < views.count(); v++) {
            double good = l.good - views.cost(v);
            if (good <= most) continue;
            CampShots.Shot s = views.at(l.middle, l.dir, v);
            double[] shown = shown(s, l.line, aspect, ground);
            good -= (1 - shown[0]) + WORST * (1 - shown[1]);
            if (good <= most) continue;
            good -= CLUTTER * clutter(s, aspect, ground);
            if (behind != null && !ground.open(s.eye(), behind)) good -= 0.04;
            if (good <= most) continue;
            most = good;
            best = new Found(l.middle, l.dir, v, shown[0]);
        }
        if (best.shown >= POOR) return best;
        // No room for all of them, as in a tunnel: where the most of them can be seen from near by, on whatever ground there is.
        int near = views.count() - 1;
        for (Level l : all) {
            double shown = shown(views.at(l.middle, l.dir, near), l.line, aspect, ground)[0];
            if (shown > best.shown) best = new Found(l.middle, l.dir, near, shown);
        }
        return best;
    }

    /** How level and free the ground is under a line-up: all of it, and its worst third. */
    private static Level level(double[] middle, double[] dir, double cost, double half, Ground ground) {
        List<double[]> line = new ArrayList<>();
        int across = Math.max(6, (int) Math.ceil(half * 2));
        int[] good = new int[3], n = new int[3];
        for (double row : ROWS) for (int i = 0; i <= across; i++) {
            double[] at = CampShots.spot(middle, dir, row, (half - 0.5) * (2.0 * i / across - 1));
            at[1] = ground.floor(at);
            line.add(at);
            int third = Math.min(2, i * 3 / (across + 1));
            n[third]++;
            if (Math.abs(at[1] - middle[1]) <= STEP && ground.stands(at)) good[third]++;
        }
        double things = (1 - part(good, n)) * line.size() + taken(middle, dir, half, BEFORE, ground) * BEFORE.length * half * 4;
        return new Level(middle, dir, line, part(good, n) + WORST * worst(good, n) - cost
                - CLEAR_BEFORE * things / (things + ONE_THING) - CLEAR_BEHIND * taken(middle, dir, half, BEHIND, ground));
    }

    /** How much of the ground beside a line-up has something on it or isn't level with it, give or take a step, 0 to 1. */
    private static double taken(double[] middle, double[] dir, double half, double[] rows, Ground ground) {
        int across = Math.max(6, (int) Math.ceil(half * 4)), bad = 0;
        for (double row : rows) for (int i = 0; i <= across; i++) {
            double[] at = CampShots.spot(middle, dir, row, half * (2.0 * i / across - 1));
            at[1] = ground.floor(at);
            if (Math.abs(at[1] - middle[1]) > 1.1 || !ground.stands(at)) bad++;
        }
        return (double) bad / (rows.length * (across + 1));
    }

    /** How much of a line-up is in the picture with nothing before it: all of it, and its worst third. */
    private static double[] shown(CampShots.Shot s, List<double[]> line, double aspect, Ground ground) {
        int[] good = new int[3], n = new int[3];
        int row = line.size() / ROWS.length;
        for (int i = 0; i < line.size(); i++) for (double up : new double[]{0.5, 1.5}) {
            double[] q = line.get(i), p = {q[0], q[1] + up, q[2]}, on = CampShots.seen(s, p, aspect);
            int third = Math.min(2, i % row * 3 / row);
            n[third]++;
            if (on != null && on[0] > CLEAR[0] && on[0] < CLEAR[2] && on[1] > CLEAR[1] && on[1] < CLEAR[3] && ground.open(s.eye(), p)) good[third]++;
        }
        return new double[]{part(good, n), worst(good, n)};
    }

    private static double part(int[] good, int[] n) { return (double) (good[0] + good[1] + good[2]) / (n[0] + n[1] + n[2]); }

    private static double worst(int[] good, int[] n) { return Math.min((double) good[0] / n[0], Math.min((double) good[1] / n[1], (double) good[2] / n[2])); }

    /** How much of the picture is filled by things well before what is looked at, 0 to 1. */
    public static double clutter(CampShots.Shot s, double aspect, Ground ground) {
        double[] e = s.eye(), a = s.at();
        double far = 0.62 * Math.sqrt((a[0] - e[0]) * (a[0] - e[0]) + (a[1] - e[1]) * (a[1] - e[1]) + (a[2] - e[2]) * (a[2] - e[2]));
        int hit = 0, n = 0;
        for (double y = 0.1; y < 1; y += 0.2) for (double x = 0.07; x < 1; x += 0.143) {
            double[] to = CampShots.ray(s, x, y, aspect);
            n++;
            if (!ground.open(e, new double[]{e[0] + to[0] * far, e[1] + to[1] * far, e[2] + to[2] * far})) hit++;
        }
        return (double) hit / n;
    }
}
