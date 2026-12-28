package dev.primordia.core.skill;

/**
 * How far a party sees and what it reads from tracks (docs/scouting.md): Bannerlord's rules, with one of its map's units as 8 blocks and an hour
 * as a thousand ticks. What a reading tells is ours where it speaks of horses, which nobody here has. Pure. None of it is playtested.
 */
public final class ScoutRules {
    private ScoutRules() {}

    public static final int HOUR = 1_000;

    // ---- sight ------------------------------------------------------------------------------------------------------

    private static final double DAY = 96, NIGHT = 48, POINT = 0.48, MOST = 480;

    /** How far a party looks, in blocks, with the best scout there; {@code more} is what talents add. */
    public static double sight(double scouting, boolean night, double more) {
        return Math.min(MOST, (night ? NIGHT : DAY) + POINT * scouting + more);
    }

    /** What each point adds to that. */
    public static double further(double scouting) { return POINT * scouting; }

    /** How far off so many are seen by somebody with this sight: a few stay hidden longer, and the woods hide everyone. */
    public static double shows(double sight, int size, boolean woods) {
        return sight * Math.min(1, 1.1 - 0.5 * Math.exp(-size / 200.0)) * (woods ? 0.7 : 1);
    }

    /** How far off a robbers' hideout may be spotted, and the odds of it in an hour. */
    public static double hideout(double sight, double far) {
        double reach = 1.2 * sight;
        return far >= reach ? 0 : 1 - (far / reach) * (far / reach);
    }

    // ---- tracks -----------------------------------------------------------------------------------------------------

    /** The longest a track lasts. */
    public static final int LONGEST = 28 * HOUR;

    /** How often tracks are looked for: four times an hour. */
    public static final int LOOK = HOUR / 4;

    /** The odds that a party on the road leaves none this hour. */
    public static double leavesNone(int size) { return 0.5 - 0.01 * size; }

    /** How long a track lasts, in ticks: longer after many, half as long in snow. {@code luck} is from 0 to 1. */
    public static int lasts(int size, double luck, boolean snow) {
        return (int) (LONGEST * Math.min(1, (0.5 + 0.5 * luck + 0.007 * size) / 2) * (snow ? 0.5 : 1));
    }

    /** How far off tracks are found, in blocks: nobody finds any without the skill. */
    public static double reach(double scouting) { return 0.8 * scouting; }

    /** Whether somebody finds a track of so many, this old and this far off. */
    public static boolean finds(double scouting, long age, double far, int size, boolean night) { return finds(scouting, 0, age, far, size, night); }

    /** The same for somebody whose talents let them look so much further. */
    public static boolean finds(double scouting, double further, long age, double far, int size, boolean night) {
        double reach = reach(scouting) * (1 + further);
        return reach > 0 && far <= reach && scouting > -75 + 100.0 * age / LONGEST + 100 * far / reach + Math.max(0, 100 - size) * (night ? 10 : 1);
    }

    /** What a track tells, one thing more for each 25 points. */
    public enum Fact { SIZE, AGE, SPEED, SKILL, KIND, FOOD, LADEN, ENEMY, PEOPLE, NAME }

    public static boolean tells(double scouting, Fact f) { return scouting >= 25 * (f.ordinal() + 1); }

    /** A number as the track gives it, from and to: ten wide at first, a tenth less for each 30 points, and exact at the top. */
    public static int[] about(double scouting, int n, long seed) {
        int wide = (int) Math.round(10 - Math.floor(Math.min(Skill.TOP, scouting) / 30));
        if (wide <= 0) return new int[]{n, n};
        int from = Math.max(0, n - (int) Math.floorMod(seed, wide + 1L));
        return new int[]{from, from + wide};
    }

    // ---- what teaches -----------------------------------------------------------------------------------------------

    /** A hideout spotted. */
    public static final int HIDEOUT = 500;
    /** What Bannerlord's experience for a track is times here: there are far fewer parties. */
    private static final int TRACK = 20;
    public static final double LORD = 10, ROBBERS = 4, CARAVAN = 3;

    /** A track found: more for an old one and for a few. {@code whose} is one of the three for an enemy, or 1 for anybody else's. */
    public static double found(long age, int size, double whose) {
        return TRACK * 0.2 * (1 + (double) age / HOUR) * (1 + 0.02 * Math.max(0, 100 - size)) * whose;
    }

    /** An hour on the road at this many blocks a second with so many: rough land teaches more. Nothing for hardly moving. */
    public static double travelled(double pace, int men, boolean rough) {
        double n = pace * (1 + Math.pow(Math.max(0, men), 0.66)) * (rough ? 0.25 : 0.15);
        return n < 5 ? 0 : 5 * n;
    }

    /** A city, castle or town met; a stretch of land nobody has lived near; a structure on it; and a map begun. */
    public static final int MET = 400, LAND = 10, STRUCTURE = 100, MAP = 50;
    /** Land that nobody has been near for longer than this many ticks in all is new. */
    public static final int NEW = 60 * 20;
}
