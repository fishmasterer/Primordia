package dev.primordia.core.voyage;

import dev.primordia.core.galaxy.Site;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

/**
 * What a captain does at the twelve finds that used to be walked up to and emptied (docs/generated-planets.md, "Small
 * tasks"). Eight keep their chest shut until something short has been done, in the ways an adventure's goals are; the
 * other four are hard enough to reach, and give something besides. A task is done once by each player, along with
 * whoever of their team is by. Pure; the game side is {@code neoforge.voyage.FindWork}.
 */
public final class FindTasks {
    private FindTasks() {}

    public enum Task {
        /** The chest is open: getting to it is the task. */
        NONE,
        /** Stand by it for a while, with hunters coming. */
        HOLD,
        /** Beat what sleeps there. */
        BEAST,
        /** Come upon a few things lying near by. */
        PIECES,
        /** From one end to the other before the time is up. */
        RUN,
        /** Take its load to a ship, a Landing Beacon or a landing pad. */
        CARRY,
        /** Take its load up into the open. */
        HAUL
    }

    public static Task of(Site.Kind kind) {
        return switch (kind) {
            case STONES -> Task.HOLD;
            case HALL -> Task.BEAST;
            case WRECK, VAULT, BONES -> Task.PIECES;
            case CAUSEWAY -> Task.RUN;
            case PROBE -> Task.CARRY;
            case MINE -> Task.HAUL;
            default -> Task.NONE;
        };
    }

    /** A player has done a find's task: this followed by the find's number. Kept with their firsts. */
    public static final String DONE = "task:";
    /** What doing one pays each player, once. */
    public static final int DNA = 30;

    /** How near a player must be to have a hand in it when their team does it, in blocks. */
    public static final int WITH = 64;
    /** How near is at a piece, or at the place a load goes; and how far up or down. */
    public static final double AT = 2.5, HOME = 12, HIGH = 6;
    /** How long to stand by the stones and how near, when the hunters come, and how many each time. In seconds and blocks. */
    public static final int HOLD = 30, HOLD_WITHIN = 10, WAVE = 2;
    private static final int[] WAVES = {4, 16};
    /** How long a run may take, in seconds: a sprint along the causeway takes about twenty. */
    public static final int RUN = 34;
    /** Seconds with nobody of the team by before it is all put back as it was. */
    public static final int PATIENCE = 30;
    /** How far a haul's load must be from the find's foot, up. */
    private static final int OUT = 11;

    public static boolean wave(int second) {
        for (int w : WAVES) if (w == second) return true;
        return false;
    }

    /** How many pieces a find has. */
    public static int pieces(Site.Kind kind) {
        return switch (kind) {
            case VAULT -> 2;
            case WRECK, BONES -> 3;
            default -> 0;
        };
    }

    /**
     * Where a find's pieces lie, as {x, z} on the planet: thrown clear of a wreck, set out round a vault, and on the
     * bones themselves. The same for the same find.
     */
    public static List<int[]> spots(Site site) {
        List<int[]> out = new ArrayList<>();
        int n = pieces(site.kind());
        if (site.kind() == Site.Kind.BONES) {
            for (int[] at : new int[][]{{-19, 5}, {1, 0}, {17, 5}}) out.add(on(site, at[0], at[1])); // by the skull, under the ribs, at the tail
            return out;
        }
        SplittableRandom r = new SplittableRandom(site.seed() ^ 0x5461736B73L);
        double from = r.nextDouble() * Math.PI * 2;
        for (int i = 0; i < n; i++) {
            double a = from + Math.PI * 2 * i / n + (r.nextDouble() - 0.5) * 0.8, far = site.kind().radius + 12 + r.nextInt(18);
            out.add(new int[]{site.x() + (int) Math.round(StrictMath.cos(a) * far), site.z() + (int) Math.round(StrictMath.sin(a) * far)});
        }
        return out;
    }

    /** Where a run starts: the foot of the ramp, at the end away from the find. */
    public static int[] start(Site site) {
        return on(site, -62, 0);
    }

    /** Where a mine's load is out: under its head frame's front, in the open. */
    public static int[] out(Site site) {
        return on(site, OUT, 0);
    }

    /** A place on a site as it is built, turned as the site is, on the planet. */
    private static int[] on(Site s, int x, int z) {
        int[] at = switch (s.turn()) {
            case 0 -> new int[]{x, z};
            case 1 -> new int[]{-z, x};
            case 2 -> new int[]{-x, -z};
            default -> new int[]{z, -x};
        };
        return new int[]{s.x() + at[0], s.z() + at[1]};
    }
}
