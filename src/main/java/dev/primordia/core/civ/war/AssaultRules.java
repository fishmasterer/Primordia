package dev.primordia.core.civ.war;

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

    /** Ticks an assault that has gone on for {@code ticks} has left. */
    public static int left(int ticks) {
        return Math.max(0, length() - ticks);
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
    public enum NoLadder { NOT_THE_WALL, GATE, TOWER }

    /** How far out from the wall ring a ladder's foot may be, and what its wall may measure from foot to top. */
    public static final int LADDER_OUT = 4, LADDER_LEAST = 3, LADDER_MOST = 16;
    /** Blocks either side of an avenue's middle that the gatehouse takes, and either side of a tower's middle that the tower does. */
    static final int GATEHOUSE = 6, TOWER = 3;

    /** Whether a ladder may stand at an offset from the centre of a walled city, by the plan of its wall. */
    public static Optional<NoLadder> ladderAt(int dx, int dz, int ring, boolean stone) {
        int out = Math.max(Math.abs(dx), Math.abs(dz)) - ring, along = Math.min(Math.abs(dx), Math.abs(dz));
        if (out < 1 || out > LADDER_OUT) return Optional.of(NoLadder.NOT_THE_WALL);
        if (along <= GATEHOUSE) return Optional.of(NoLadder.GATE);
        if (along >= ring - TOWER || stone && Math.abs(along - SiegeHooks.MID_TOWER) <= TOWER) return Optional.of(NoLadder.TOWER);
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

    /** Guards of the square's {@code share} still laid up from an assault that failed with this much of the first wave beaten. */
    public static int laidUp(int share, double done) {
        return (int) Math.floor(share * done + 1e-9);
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
