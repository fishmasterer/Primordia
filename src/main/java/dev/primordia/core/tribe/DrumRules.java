package dev.primordia.core.tribe;

/**
 * Drum posts (docs/drum-posts.md): a redstone signal, or a blow, at an Alarm Drum calls a tribe to that drum. Where the line
 * stands, when it is called back and how long nobody heeds a drum that called for nothing. It adds no strength to anyone: a wire
 * warns and steers, and the people win the fight.
 */
public final class DrumRules {
    private DrumRules() {}

    /** A drum this near the Totem calls everyone before the Totem, as the alarm always did. */
    public static final double INNER = 6;
    /** The line stands this far outside its drum, and never further from the Totem than {@link #FAR}: raiders come from 24 to 32 blocks. */
    public static final double BEFORE = 2, FAR = 14, NEAR = 5;
    /** With no raider this near the drum the line goes back before the Totem. */
    public static final double SEES = 24;
    /** Nobody leaves a foe this near for another drum; a raider this near hasn't got past. */
    public static final double STAYS = 8;
    /** With no raid on, those within this many blocks of the drum come, and guards from anywhere on the land. */
    public static final double HEARS = 32;
    /** With no raid on, a foe within this many blocks of the drum keeps them there. */
    public static final double MEETS = 12;
    /** With no raid on, they look for this long, and while a foe is about for no longer than {@link #MOST} ticks. */
    public static final int LOOKS = 15 * 20, MOST = 60 * 20;
    /** A drum that called for nothing isn't heeded for this long, twice as long each time up to {@link #DEAF_MOST}. */
    public static final int DEAF = 30 * 20, DEAF_MOST = 240 * 20;
    /** A raid that holds a line forms it this far beyond the tribe's, and no further from the Totem than {@link #RAIDERS_MOST}. */
    public static final double RAIDERS_BEYOND = 8, RAIDERS_MOST = 22;

    /** How many a drum calls, by its setting: 0 is everyone. */
    private static final int[] CREWS = {0, 3, 5, 8};
    public static final int SETTINGS = CREWS.length;

    /** How many a drum with this setting calls; 0 for everyone. */
    public static int crew(int setting) {
        return CREWS[Math.floorMod(setting, SETTINGS)];
    }

    /** How far from the Totem the line stands for a drum {@code off} blocks from it. */
    public static double out(double off) {
        return off <= INNER ? NEAR : Math.min(FAR, off + BEFORE);
    }

    /**
     * Whether a raid has left the post behind: no raider is near it, or one of them is nearer the Totem than the line is and out of
     * its reach.
     *
     * @param toTotem how far each raider is from the Totem
     * @param toPost  how far each is from the line
     * @param out     how far the line is from the Totem
     */
    public static boolean slipped(double[] toTotem, double[] toPost, double out) {
        if (toTotem.length == 0) return false; // they have all fallen: the post held
        boolean near = false;
        for (int i = 0; i < toTotem.length; i++) {
            if (toTotem[i] < out && toPost[i] > STAYS) return true;
            near |= toPost[i] <= SEES;
        }
        return !near;
    }

    /** How far before the Totem a raid's line stands when the tribe's own is {@code out} from it on that side. */
    public static double raidLine(double out) {
        return Math.max(TribeTactics.RAID_LINE, Math.min(RAIDERS_MOST, out + RAIDERS_BEYOND));
    }

    /** Whether a call with no raid on is over, {@code since} ticks after it began and {@code seen} after a foe was last there (or it began). */
    public static boolean over(long since, long seen) {
        return since >= MOST || seen >= LOOKS;
    }

    /** How long a drum isn't heeded after its {@code falses}-th call for nothing in a row. */
    public static int deaf(int falses) {
        return falses <= 0 ? 0 : Math.min(DEAF_MOST, DEAF << Math.min(falses - 1, 3));
    }
}
