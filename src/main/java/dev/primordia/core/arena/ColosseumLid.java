package dev.primordia.core.arena;

/**
 * Keeps a fight where everybody can join in: whatever stands higher on the sand than a fighter could follow to, and the seats, are closed off by
 * barriers, which nobody sees. So nobody has to be brought down from anywhere, and what is on the sand can still be fought round and walked under.
 */
final class ColosseumLid {
    private static final String BARRIER = "barrier", WET = "barrier[waterlogged=true]";
    /** How high over the ground a top may be that a fighter can step onto, and one that is narrow enough to be struck at from beside it. */
    private static final int STEP = 1, REACH = 2;
    /** How high over the sand somebody can swim. */
    static final int SURFACE = 12;

    private ColosseumLid() {}

    static void close(ArenaCanvas c, ColosseumBowl bowl) {
        int wide = (int) ColosseumBowl.LONG + 2;
        for (int x = -wide; x <= wide; x++) for (int z = -wide; z <= wide; z++) {
            double out = ColosseumBowl.out(x, z);
            if (out > 1) continue;
            int from = out > 0 ? rim(c, x, z) : c.drowned ? SURFACE : top(c, bowl, x, z);
            for (int y = from; y <= ArenaPlan.HIGH; y++) {
                if (c.free(x, y, z)) c.set(x, y, z, BARRIER);
                else if (c.get(x, y, z).equals("water")) c.set(x, y, z, WET);
            }
        }
    }

    /** The first height over the wall round the sand; over the bars of a gate, over its arch. */
    private static int rim(ArenaCanvas c, int x, int z) {
        for (int y = STEP; y < ArenaPlan.HIGH; y++) if (bears(c.get(x, y, z)) && !bears(c.get(x, y + 1, z))) return y + 1;
        return STEP;
    }

    /** The lowest height on this column of the sand where somebody would be out of the others' reach; over the top of everything if there is none. */
    private static int top(ArenaCanvas c, ColosseumBowl bowl, int x, int z) {
        int floor = bowl.floor(x, z);
        for (int y = floor; y < ArenaPlan.HIGH; y++) {
            if (!bears(c.get(x, y, z)) || bears(c.get(x, y + 1, z))) continue;
            int over = y + 1 - floor;
            if (over <= STEP || over == REACH && beside(c, bowl, x, z)) continue;
            return y + 1;
        }
        return ArenaPlan.HIGH + 1;
    }

    /** Whether a fighter can stand right beside this column. */
    private static boolean beside(ArenaCanvas c, ColosseumBowl bowl, int x, int z) {
        for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) {
            int y = bowl.floor(x + a, z + b);
            if (ColosseumPlan.onSand(x + a, z + b, 1) && !bears(c.get(x + a, y, z + b)) && !bears(c.get(x + a, y + 1, z + b))) return true;
        }
        return false;
    }

    /** Whether feet find a hold on a block. Leaves and the like, which no arena counts as ground, do hold them. */
    static boolean bears(String block) {
        return ArenaCanvas.solid(block) || block.contains("_leaves") || block.startsWith("chain") || block.startsWith("pointed_dripstone") || block.startsWith("lily_pad");
    }
}
