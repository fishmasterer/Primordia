package dev.primordia.core.civ.war;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * How both sides of an assault use the ways into a city (docs/sieges.md, "How both sides fight"), as in Bannerlord. Its counts of 15, 30
 * and 100 are for hundreds of soldiers at once; with 40 of ours they are 4, 8 and 25. Pure.
 */
public final class AssaultLanes {
    private AssaultLanes() {}

    /** What a way in is worth to both sides: one that is open to walk through, and else each thing that is there to open it. */
    public static final int OPEN = 60, RAM = 25, TOWER = 20, CLIMB = 8;
    /** So many attackers at an open way in with fewer defenders than that there have taken it. */
    public static final int TAKEN = 4;
    /** So many attackers on its side make it one that the defenders hold in force. */
    public static final int FORCE = 8;
    /** A party that began with no more than this goes in by one way only, and a larger one by no more than so many. */
    public static final int ONE_WAY = 25, MOST = 3;
    /** Nobody is moved between two ways in before one has too many and the other too few by this share of all. */
    static final double SLACK = 0.2;

    /**
     * One way in.
     *
     * @param open   whether somebody can get in there now: an open gate, a breach, a place where climbers are at the wall, a tower that has docked
     * @param coming whether those who ram or a tower are still on their way there
     * @param breach whether it is a gap in the wall
     */
    public record Lane(String id, int worth, boolean open, boolean coming, boolean breach) {
        /** Whether it is of any use to the attackers. */
        public boolean usable() {
            return open || worth > 0;
        }
    }

    // ---- the attackers ---------------------------------------------------------------------------------------------

    /**
     * The ways in that a party takes, the best first: all it can use, though none by climbing alone where the wall is broken, nothing but the gaps where it
     * is broken twice, and only the best if it is small. A small one doesn't wait for a ram at a shut gate while others climb: the best is then
     * the best of those that are open. Empty if there is none.
     *
     * @param began how many it was as the assault began: it doesn't change its mind as they fall
     */
    public static List<Lane> taken(List<Lane> lanes, int began) {
        long gaps = lanes.stream().filter(Lane::breach).count();
        Comparator<Lane> best = Comparator.comparingInt(Lane::worth).reversed();
        if (began <= ONE_WAY) best = Comparator.comparing(Lane::open).reversed().thenComparing(best);
        return lanes.stream().filter(l -> l.usable() && (gaps == 0 || l.breach || gaps == 1 && l.worth >= TOWER && !l.id.startsWith("climb"))).sorted(best).limit(began > ONE_WAY ? MOST : 1).toList();
    }

    /**
     * Whether the waiting is over, everywhere at once: the first who ram are at their gate or a tower has come up, enough of them climb or a gate is open, or nothing is
     * on its way. A breach alone doesn't end it while those who ram are still coming.
     */
    public static boolean goIn(boolean arrived, boolean opened, boolean coming) {
        return arrived || opened || !coming;
    }

    /** The way in with the fewest, for the next who comes: the first of those. */
    public static int fewest(int[] at) {
        int best = 0;
        for (int i = 1; i < at.length; i++) if (at[i] < at[best]) best = i;
        return best;
    }

    /**
     * Whether the attackers' troops give up. They hold on longer the more ways are open and the more of their groups are inside, and never run
     * once there is one for each.
     *
     * @param first the strength of the attackers against the defenders' as the assault began, and {@code now} what it is now
     * @param lanes how many ways in they had at the most: one they have lost since makes them give up sooner
     */
    public static boolean flee(double now, double first, int inside, int open, int lanes) {
        if (lanes <= 0 || first <= 0) return false;
        int in = Math.min(inside, lanes), way = Math.max(0, Math.min(open, lanes) - in);
        return now / first < 1 - (in + 0.7 * way + 0.4 * (lanes - in - way)) / lanes - 1e-9;
    }

    // ---- the defenders ---------------------------------------------------------------------------------------------

    /** How a way in stands for the defenders: nobody comes there, somebody may, it has to be held in force, or it is lost and has to be taken back. */
    public enum Stand { UNUSED, TOKEN, FULL, LOST }

    /**
     * @param used   whether it is open or somebody is at work on it
     * @param behind attackers on that side of the city, {@code at} those of them at the spot, and {@code held} the defenders there
     * @param lost   whether it was lost before: it stays so until enough defenders stand there again
     */
    public static Stand stand(boolean open, boolean used, int behind, int at, int held, boolean lost) {
        if (open && held < TAKEN && (lost || behind >= FORCE && at >= TAKEN)) return Stand.LOST;
        return !used && !open ? Stand.UNUSED : behind >= FORCE || at >= TAKEN ? Stand.FULL : Stand.TOKEN;
    }

    /**
     * How many of the defenders on foot each way in should have. A few are set aside for each that is quiet, unless too few would be left
     * for the others, and the rest go by worth.
     */
    public static int[] share(int foot, List<Lane> lanes, List<Stand> stands) {
        int n = lanes.size(), quiet = 0;
        double[] weight = new double[n];
        double full = 0, least = Double.MAX_VALUE;
        for (int i = 0; i < n; i++) {
            if (stands.get(i) == Stand.TOKEN) quiet++;
            else if (stands.get(i) != Stand.UNUSED) {
                double w = Math.max(CLIMB, lanes.get(i).worth);
                full += w;
                least = Math.min(least, w);
            }
        }
        double[] want = new double[n];
        double aside = full == 0 ? foot : TAKEN * quiet;
        if (full == 0 && quiet > 0) { // nobody presses anywhere: a few where somebody may come, and the rest over all of them, never all behind one
            aside = Math.min(foot, TAKEN * quiet);
            for (int i = 0; i < n; i++) want[i] = (stands.get(i) == Stand.TOKEN ? aside / quiet : 0) + (foot - aside) / n;
            return whole(want, foot);
        }
        if (full > 0 && (foot - aside) * least / full <= TAKEN) aside = Math.min(foot, quiet * foot * 0.1);
        for (int i = 0; i < n; i++) want[i] = stands.get(i) == Stand.UNUSED ? 0
                : stands.get(i) == Stand.TOKEN ? aside / quiet : (foot - aside) * Math.max(CLIMB, lanes.get(i).worth) / full;
        return whole(want, foot);
    }

    /** Whole numbers with the same sum, the largest rests rounded up first. */
    private static int[] whole(double[] want, int sum) {
        int[] out = new int[want.length];
        int left = sum;
        for (int i = 0; i < want.length; i++) left -= out[i] = (int) Math.floor(want[i] + 1e-9);
        List<Integer> by = new ArrayList<>();
        for (int i = 0; i < want.length; i++) if (want[i] > 0) by.add(i);
        by.sort(Comparator.comparingDouble(i -> out[i] - want[i]));
        for (int i = 0; i < by.size() && left > 0; i++, left--) out[by.get(i)]++;
        return out;
    }

    /** From which way in to which one defender moves, if one has too many and another too few by more than a fifth of all of them: one change at a time. */
    public static Optional<int[]> move(int[] now, int[] aim) {
        int foot = Arrays.stream(now).sum(), from = -1, to = -1;
        for (int i = 0; i < now.length; i++) {
            if (now[i] - aim[i] > SLACK * foot && (from < 0 || now[i] - aim[i] > now[from] - aim[from])) from = i;
            if (aim[i] - now[i] > SLACK * foot && (to < 0 || aim[i] - now[i] > aim[to] - now[to])) to = i;
        }
        return from < 0 || to < 0 ? Optional.empty() : Optional.of(new int[]{from, to});
    }

    /** Whether those who shoot from the walls come down to fight: once those on foot are under a third of both. It is never undone. */
    public static boolean comeDown(int foot, int shooters) {
        return shooters > 0 && foot * 3 < foot + shooters;
    }
}
