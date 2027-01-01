package dev.primordia.core.civ.war;

import dev.primordia.core.civ.CastlePlan;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.vehicle.SiegeHooks;

import java.util.Optional;

/**
 * A siege on a rival city no other town holds: the assault the town sounds itself, gates with health, climbs, and the
 * three waves in the square. Times are in ticks. Pure; the numbers are {@link SiegeTuning}'s. A raid on a town and a war
 * between towns keep {@link SiegeRules}' night, gate meter and hold.
 */
public final class AssaultRules {
    private AssaultRules() {}

    /** Whether a siege follows these rules: not one begun in a war between towns, nor on a city another town holds. */
    public static boolean applies(boolean war, boolean heldByAnother) {
        return !war && !heldByAnother;
    }

    // ---- the signal -----------------------------------------------------------------------------------------------

    /** Places in the camp, each for one engine: ordered here, assembled from a blueprint, or brought. */
    public static final int PLOTS = 4;

    /** Ticks the camp still has to stand before the town may attack: none with an engine ready, else what is left of the minimum. */
    public static int wait(int ready, int campTicks) {
        return wait(ready, false, campTicks);
    }

    /** The same for a party: one with enough who climb or ram has its way in with it, and waits for less. */
    public static int wait(int ready, boolean bodies, int campTicks) {
        return ready > 0 ? 0 : Math.max(0, (bodies ? SiegeTuning.now().bodiesSeconds() : SiegeTuning.now().onFootSeconds()) * SiegeRules.SECOND - campTicks);
    }

    // ---- the camp's work ------------------------------------------------------------------------------------------

    /** When a build struck by one of the city's engines will be done: a share of its whole time later, but never more than the whole of it. */
    public static long struck(long done, long now, int whole) {
        return Math.min(now + whole, done + Math.round(whole * SiegeTuning.now().hitLoses()));
    }

    /** How far a build is, 0 to 1. */
    public static double built(long done, long now, int whole) {
        return whole <= 0 ? 1 : Math.max(0, Math.min(1, 1 - (double) (done - now) / whole));
    }

    /** Troops who build an engine in the time {@link CampWork} says, and the least pace of a camp: that of one alone would be a third. */
    static final int HANDS = 40;
    static final double SLOWEST = 0.5;

    /** How fast a camp works with so many at hand who are fit: four times the hands build twice as fast. */
    public static double pace(int hands) {
        return Math.max(SLOWEST, Math.sqrt(Math.max(0, hands) / (double) HANDS));
    }

    // ---- the breach -----------------------------------------------------------------------------------------------

    /** How far from the middle of its gate a breach lies, clear of the gatehouse and of any tower, and how far it reaches either side of its own middle. */
    public static final int BREACH = 12, BREACH_HALF = 2;

    /** The middle of a breach on the wall ring, as an offset from the city's centre: {@code side} is -1 or 1, for one side of the gate or the other. */
    public static int[] breach(SiegeRules.Gate gate, int ring, int side) {
        int[] o = gate.face(ring, 0);
        return new int[]{o[0] + (gate.dx == 0 ? side * BREACH : 0), o[1] + (gate.dz == 0 ? side * BREACH : 0)};
    }

    /** The same at a castle: in the long plain stretch between the tower beside its gatehouse and the one at the corner. */
    public static final int CASTLE_BREACH = (CastlePlan.GATE_TOWERS + CastlePlan.FRONT) / 2;

    public static int[] breach(CitySize size, SiegeRules.Gate gate, int ring, int side) {
        return size == CitySize.CASTLE ? new int[]{side * CASTLE_BREACH, CastlePlan.RING} : breach(gate, ring, side);
    }

    /** The ground before the wall that a Martial city digs a ditch in: so far out the heap in a breach is level. */
    private static final int DITCH = 4;

    /** How high above the city's ground the rubble in a breach lies, {@code out} blocks out from the wall ring and {@code along} from its middle: a heap that anybody can walk over. */
    public static int rubble(int out, int along) {
        return Math.abs(along) == BREACH_HALF && out >= 0 && out <= 1 ? 1 : out <= DITCH ? 0 : DITCH - out;
    }

    // ---- the gate -------------------------------------------------------------------------------------------------

    public static double gateHealth(boolean stone) {
        return stone ? SiegeTuning.now().gateStone() : SiegeTuning.now().gatePalisade();
    }

    /** A gate after a blow, as the share of its health it has lost: 1 is down. */
    public static double struckGate(double lost, boolean stone, double blow) {
        double now = lost + Math.max(0, blow) / gateHealth(stone);
        return now > 1 - 1e-9 ? 1 : now;
    }

    /** The health a gate has left, never shown as 0 while it stands. */
    public static int gateLeft(double lost, boolean stone) {
        return lost >= 1 ? 0 : Math.max(1, (int) Math.round((1 - lost) * gateHealth(stone)));
    }

    /** What a besieger's own blow takes from a gate. */
    public static double onGate(double blow) {
        return blow * SiegeTuning.now().blowShare();
    }

    /** How many times a ram strikes as its time at the gate goes from {@code before} to {@code after} ticks. */
    public static int ramBlows(int before, int after) {
        int every = SiegeTuning.now().ramEvery() * SiegeRules.SECOND;
        return after / every - before / every;
    }

    /** What one charge takes from a gate, by the level of what a body rams with (docs/sieges.md, "Climbers and rammers"). */
    public static double charge(int level, boolean both) {
        return level <= 0 ? 0 : SiegeTuning.now().ramBodyBlow() * dev.primordia.core.part.PartTiers.power(level) * (both ? SiegeTuning.now().ramBoth() : 1);
    }

    // ---- climbing --------------------------------------------------------------------------------------------------

    /** Blocks a second a body climbs. */
    public static double climbs(int level, boolean heavy) {
        return level <= 0 ? 0 : (SiegeTuning.now().climbSpeed() + SiegeTuning.now().climbLevel() * (level - 1)) * (heavy ? SiegeTuning.now().climbHeavy() : 1);
    }

    /** At how many places troops climb, with so many of them who can. */
    public static int climbs(int climbers) {
        return climbers <= 0 ? 0 : Math.min(SiegeTuning.now().climbsMost(), 1 + climbers / SiegeTuning.now().climbsPer());
    }

    /** Why nobody can climb somewhere. */
    public enum NoClimb { NOT_THE_WALL, GATE, TOWER, OTHER_SIDE }

    /** How far out from the wall ring a climb may begin, and what its wall may measure from foot to top. */
    public static final int CLIMB_OUT = 4, CLIMB_LEAST = 3, CLIMB_MOST = 16;
    /** Blocks either side of an avenue's middle that the gatehouse takes, and either side of a tower's middle that the tower does. */
    static final int GATEHOUSE = 6, TOWER = 3;

    /** Whether the wall can be climbed at an offset from the centre of a walled city, by the plan of its wall. */
    public static Optional<NoClimb> climbAt(int dx, int dz, int ring, boolean stone) {
        int out = Math.max(Math.abs(dx), Math.abs(dz)) - ring, along = Math.min(Math.abs(dx), Math.abs(dz));
        if (out < 1 || out > CLIMB_OUT) return Optional.of(NoClimb.NOT_THE_WALL);
        if (along <= GATEHOUSE) return Optional.of(NoClimb.GATE);
        if (along >= ring - TOWER || stone && java.util.Arrays.stream(dev.primordia.core.civ.CityBuilder.midTowers(ring)).anyMatch(m -> Math.abs(along - m) <= TOWER)) return Optional.of(NoClimb.TOWER);
        return Optional.empty();
    }

    /** The same for a place of any size: a castle's wall is no square, and its towers stand where its plan has them. */
    public static Optional<NoClimb> climbAt(CitySize size, int dx, int dz, int ring, boolean stone) {
        if (size != CitySize.CASTLE) return climbAt(dx, dz, ring, stone);
        int out = CastlePlan.out(dx, dz);
        if (out < 1 || out > CLIMB_OUT) return Optional.of(NoClimb.NOT_THE_WALL);
        if (dz > CastlePlan.RING && Math.abs(dx) <= GATEHOUSE) return Optional.of(NoClimb.GATE);
        SiegeRules.Gate side = CastlePlan.facing(dx, dz);
        for (int[] t : CastlePlan.towers()) {
            int x = Math.abs(dx - t[0]), z = Math.abs(dz - t[1]);
            if ((side.dx == 0 ? x : z) <= TOWER && (side.dx == 0 ? z : x) <= TOWER + CLIMB_OUT) return Optional.of(NoClimb.TOWER);
        }
        return Optional.empty();
    }

    /** How far a guard at the top of a climb is with throwing its climbers down after {@code step} more ticks: it goes on while one is by its top and no besieger is there to stop it. */
    public static int push(int ticks, boolean guard, boolean stopped, int step) {
        return guard && !stopped ? ticks + step : 0;
    }

    public static boolean pushedOff(int ticks) {
        return ticks >= SiegeTuning.now().pushSeconds() * SiegeRules.SECOND;
    }

    /** A blow on a captain: a large body's counts for more. */
    public static double onCaptain(double blow, double height) {
        return height >= SiegeRules.LARGE_HEIGHT ? blow * SiegeTuning.now().largeBody() : blow;
    }
}
