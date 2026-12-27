package dev.primordia.core.civ.war;

import dev.primordia.core.civ.CastlePlan;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.vehicle.SiegeHooks;

import java.util.Optional;

/**
 * A siege on a rival city no other town holds: the assault the town sounds itself, gates with health, ladders, and the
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

    /** Ticks the camp still has to stand before the town may attack: none with an engine or ladders ready, else what is left of the minimum. */
    public static int wait(int ready, int campTicks) {
        return ready > 0 ? 0 : Math.max(0, SiegeTuning.now().onFootSeconds() * SiegeRules.SECOND - campTicks);
    }

    public static int length() {
        return SiegeTuning.now().assaultMinutes() * SiegeRules.MINUTE;
    }

    /** From here on every so many blocks between the gate and the last stand give an assault another minute: a castle's way is this long. */
    private static final int WAY = 72, A_MINUTE = 60;

    /** How long an assault may last on a place whose last stand is so far from its gate. */
    public static int length(int way) {
        return length() + (int) (Math.max(0L, way - WAY) * SiegeRules.MINUTE / A_MINUTE);
    }

    /** Ticks an assault that has gone on for {@code ticks} has left. */
    public static int left(int ticks) {
        return left(ticks, 0);
    }

    public static int left(int ticks, int way) {
        return Math.max(0, length(way) - ticks);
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

    // ---- ladders --------------------------------------------------------------------------------------------------

    /** Why a ladder can't stand somewhere. */
    public enum NoLadder { NOT_THE_WALL, GATE, TOWER, OTHER_SIDE }

    /** How far out from the wall ring a ladder's foot may be, and what its wall may measure from foot to top. */
    public static final int LADDER_OUT = 4, LADDER_LEAST = 3, LADDER_MOST = 16;
    /** Blocks either side of an avenue's middle that the gatehouse takes, and either side of a tower's middle that the tower does. */
    static final int GATEHOUSE = 6, TOWER = 3;

    /** Whether a ladder may stand at an offset from the centre of a walled city, by the plan of its wall. */
    public static Optional<NoLadder> ladderAt(int dx, int dz, int ring, boolean stone) {
        int out = Math.max(Math.abs(dx), Math.abs(dz)) - ring, along = Math.min(Math.abs(dx), Math.abs(dz));
        if (out < 1 || out > LADDER_OUT) return Optional.of(NoLadder.NOT_THE_WALL);
        if (along <= GATEHOUSE) return Optional.of(NoLadder.GATE);
        if (along >= ring - TOWER || stone && java.util.Arrays.stream(dev.primordia.core.civ.CityBuilder.midTowers(ring)).anyMatch(m -> Math.abs(along - m) <= TOWER)) return Optional.of(NoLadder.TOWER);
        return Optional.empty();
    }

    /** The same for a place of any size: a castle's wall is no square, and its towers stand where its plan has them. */
    public static Optional<NoLadder> ladderAt(CitySize size, int dx, int dz, int ring, boolean stone) {
        if (size != CitySize.CASTLE) return ladderAt(dx, dz, ring, stone);
        int out = CastlePlan.out(dx, dz);
        if (out < 1 || out > LADDER_OUT) return Optional.of(NoLadder.NOT_THE_WALL);
        if (dz > CastlePlan.RING && Math.abs(dx) <= GATEHOUSE) return Optional.of(NoLadder.GATE);
        SiegeRules.Gate side = CastlePlan.facing(dx, dz);
        for (int[] t : CastlePlan.towers()) {
            int x = Math.abs(dx - t[0]), z = Math.abs(dz - t[1]);
            if ((side.dx == 0 ? x : z) <= TOWER && (side.dx == 0 ? z : x) <= TOWER + LADDER_OUT) return Optional.of(NoLadder.TOWER);
        }
        return Optional.empty();
    }

    /** A guard's push on a ladder after {@code step} more ticks: it goes on while one is by its top and no besieger is there to stop it. */
    public static int push(int ticks, boolean guard, boolean stopped, int step) {
        return guard && !stopped ? ticks + step : 0;
    }

    public static boolean pushedOff(int ticks) {
        return ticks >= SiegeTuning.now().pushSeconds() * SiegeRules.SECOND;
    }

    // ---- the square ----------------------------------------------------------------------------------------------

    /** Three waves hold the square; then the chief. */
    public static final int WAVES = 3;
    private static final double[] MARKS = {0, 0.5, 0.75, 1};

    /** Where the siege meter stands as a wave (1 to 3) begins, and as it is beaten: the marks a held square always had. */
    public static double starts(int wave) {
        return MARKS[wave - 1];
    }

    public static double ends(int wave) {
        return MARKS[wave];
    }

    /** The wave a meter is in: 1 to 3. */
    public static int wave(double meter) {
        return meter < MARKS[1] ? 1 : meter < MARKS[2] ? 2 : 3;
    }

    /** How much of its wave a meter has done, 0 to 1. */
    public static double share(double meter, int wave) {
        return Math.max(0, Math.min(1, (meter - starts(wave)) / (ends(wave) - starts(wave))));
    }

    /** The meter with {@code beaten} of a wave's {@code of} defenders beaten, if the wave began {@code done} done. A wave of nobody is over. */
    public static double meter(int wave, double done, int beaten, int of) {
        double share = of <= 0 || beaten >= of ? 1 : done + (1 - done) * beaten / of;
        return starts(wave) + (ends(wave) - starts(wave)) * share;
    }

    /** How many of a wave's beaten defenders get up when the besiegers leave the square: half of them, and at least one. */
    public static int getUp(int beaten) {
        return beaten <= 0 ? 0 : Math.min(beaten, (int) Math.ceil(beaten * SiegeTuning.now().awayBack()));
    }

    public static boolean away(int ticks) {
        return ticks >= SiegeTuning.now().awaySeconds() * SiegeRules.SECOND;
    }

    /** A blow on a captain: a large body's counts for more. */
    public static double onCaptain(double blow, double height) {
        return height >= SiegeRules.LARGE_HEIGHT ? blow * SiegeTuning.now().largeBody() : blow;
    }
}
