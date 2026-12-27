package dev.primordia.core.tribe;

import dev.primordia.core.dwell.Dwelling;

import java.util.List;
import java.util.Random;

/**
 * The tribes of the sea floor and the caves (docs/low-tribes.md): how many a world starts with, where they are looked
 * for, and the ground their camps need. Places count from the camp's hearth, with its gate to the south, as the
 * camp's plan does ({@link LowCamp}).
 */
public final class LowTribeRules {
    private LowTribeRules() {}

    /** One tribe of each, in the order they are placed. */
    public static final List<Dwelling> HOMES = List.of(Dwelling.WATER, Dwelling.UNDERGROUND);
    /** How many members each has. */
    public static final int SIZE = 6;
    /** How far from the world's spawn they are looked for, blocks. */
    public static final int FROM = 200, TO = 900, FAR = 3000;

    /** Places tried in the near ring, and then as many further out. Most of a world is no deep sea, and that is quick to tell; rock takes long to judge, and most of it will do. */
    public static int tries(Dwelling home) { return home == Dwelling.WATER ? 200 : 32; }

    /** Nothing is placed this near a Hall, Totem or Nest: far less than on land, for they are in nobody's way. */
    public static final int KEEP_AWAY = 160;
    /** A camp that can't stand where it was put tries all of them again from the start, this many at a time, and then waits a day. */
    public static int movesAtOnce(Dwelling home) { return home == Dwelling.WATER ? 20 : 2; }

    /** The {@code n}-th place to try for a tribe of this home: {@link #tries} near spawn, the rest further out. The same seed gives the same places. */
    public static RivalRules.Spot spot(long seed, Dwelling home, int n, int spawnX, int spawnZ) {
        Random rng = new Random(seed * 31 + home.ordinal() * 7_000_003L + n * 0x9E3779B97F4A7C15L);
        boolean near = n < tries(home);
        double angle = rng.nextDouble() * Math.PI * 2, d = (near ? FROM : TO) + 1 + rng.nextDouble() * ((near ? TO - FROM : FAR - TO) - 2);
        return new RivalRules.Spot(spawnX + (int) Math.round(Math.cos(angle) * d), spawnZ + (int) Math.round(Math.sin(angle) * d));
    }

    // ---- as rivals of a player's tribe below ------------------------------------------------------------------------

    /** How many places are tried at once for a rival of a tribe below. None fits: it settles on land. */
    public static int rivalTries(Dwelling home) { return home == Dwelling.WATER ? 160 : 10; }

    /** The {@code n}-th place to try for a rival's camp: in the ring rivals keep, and from half the tries on up to twice as far out. */
    public static RivalRules.Spot rivalSpot(RivalsConfig ring, long seed, int n, int tries, int totemX, int totemZ) {
        Random rng = new Random(seed * 31 + n * 0x9E3779B97F4A7C15L);
        boolean near = n < tries / 2;
        double from = near ? ring.minDistance() : ring.maxDistance(), to = near ? ring.maxDistance() : 2 * ring.maxDistance();
        double angle = rng.nextDouble() * Math.PI * 2, d = from + 1 + rng.nextDouble() * Math.max(0, to - from - 2);
        return new RivalRules.Spot(totemX + (int) Math.round(Math.cos(angle) * d), totemZ + (int) Math.round(Math.sin(angle) * d));
    }

    /** Whether people of these two layers can get at each other: only who lives in the sea fights there, and they don't come ashore. */
    public static boolean meet(Dwelling a, Dwelling b) { return (a == Dwelling.WATER) == (b == Dwelling.WATER); }

    /** How long a tunnel raiders dig into a closed camp is, and how far from the Totem it may come out. */
    public static final int BREACH = 14, BREACH_NEAR = 16;
    /** Raiders of the sea come in this much higher than the ground, at most. */
    public static final int SWIM_IN = 8;

    /** Whoever passes this near over a camp nobody can see hears its drums, once until they come back to the game. From {@link #SEEN} on they see it. */
    public static final int HEARD = 72, SEEN = 24;

    // ---- the ground -------------------------------------------------------------------------------------------------

    /** The level floor of a camp, and how much further the seabed round one is graded into it. */
    public static final double FLOOR = 14.5;
    public static final int TAPER = 6;
    /** Water cleared over a camp on the sea floor. */
    public static final int OPEN_WATER = 14;

    /** Whether the cave's own rock stands here: the camp's back wall and its east wall, which its rooms are cut in. */
    public static boolean wall(int x, int z) {
        return z <= LowCamp.ROCK_Z && z >= LowCamp.ROCK_Z - 6 && Math.abs(x) <= 12 || x >= 12 && x <= 17 && z >= LowCamp.ROCK_Z && z <= 7;
    }

    /** How high the hall is dug here, 0 where it isn't. */
    public static int hall(int x, int z) {
        double d = Math.hypot(x, z);
        if (wall(x, z) || d > FLOOR) return 0;
        return (int) Math.round(LowCamp.HALL - Math.max(0, d - 11.5) * 2);
    }

    /** Where the way out of a cave camp starts, a step past its gate. */
    public static final CampPlan.Pos WAY_OUT = new CampPlan.Pos(0, 1, (int) FLOOR);
    /** How far a way is dug to the nearest cave, and how much higher or lower that may be. */
    public static final int WAY_REACH = 36, WAY_RISE = 14;
}
