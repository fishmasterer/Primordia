package dev.primordia.core.civ.sheet;

import dev.primordia.core.civ.TownScale;

/**
 * How safe a town is, 0 to 100 (docs/town-sheet.md): guards on their posts against how many people there are to look after.
 * It only ever helps. At 0 a lost raid and the robbers on the roads take what they always took; at 100 half as much.
 */
public final class Security {
    private Security() {}

    /** Citizens one guard looks after, and the fewest guards any town needs. */
    public static final int CITIZENS_A_GUARD = 6, FEWEST = 2;
    /** What a guard without a post is worth beside one who has it. */
    public static final double NO_POST = 0.25;
    /** How much of the way to where it is heading it moves at each dawn. */
    public static final double APPROACH = 0.2;
    /** How much of a loss full security keeps in the town. */
    public static final double SAVES = 0.5;

    /** Guards on their posts that would make so many citizens fully safe. Past forty citizens each counts half, as everywhere in a town. */
    public static int needed(int citizens) {
        return Math.max(FEWEST, (int) Math.ceil(TownScale.counted(Math.max(0, citizens)) / (double) CITIZENS_A_GUARD));
    }

    /**
     * Where it is heading.
     *
     * @param posted guards at home who have a post on the town's land
     * @param others the rest of those at home who can fight
     */
    public static double target(int posted, int others, int citizens) {
        return clamp(100 * (Math.max(0, posted) + NO_POST * Math.max(0, others)) / needed(citizens));
    }

    /** What it is after one more dawn. */
    public static double dawn(double now, double target) {
        return clamp(now + (target - now) * APPROACH);
    }

    /** The share of a loss that still happens: 1 with no security, half with all of it. */
    public static double losses(double security) {
        return 1 - SAVES * clamp(security) / 100;
    }

    static double clamp(double v) {
        return Double.isFinite(v) ? Math.max(0, Math.min(100, v)) : 0;
    }
}
