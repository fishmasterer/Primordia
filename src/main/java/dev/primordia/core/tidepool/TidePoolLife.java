package dev.primordia.core.tidepool;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.tidepool.MicroSwimmers.Fear;
import dev.primordia.core.tidepool.MicroSwimmers.Kind;

import java.util.ArrayList;
import java.util.List;

/**
 * The rules of the Tide Pool's newer life (brief O, after the cell minds of the Spore decomp; the numbers are ours):
 * what hunters fear, the Ringfin's orbit, the Leechling's latch, the Spitfry's spines, the Bloatfin's puff, and the
 * three parts they leave: the spark gland (zap), the ink sac (poison cloud) and the sucker mouth (drain). All numbers
 * are starting values for a playtest to move.
 */
public final class TidePoolLife {
    private TidePoolLife() {}

    // ---- fears -------------------------------------------------------------------------------------------------

    /** Ticks a hunter keeps away from a Spawnling that shows what it fears (4 seconds), and how close it notices. */
    public static final int FEAR_TICKS = 80;
    public static final double FEAR_RANGE = 3.0;

    /** Whether this body shows the thing: a spark gland, quills or an ink sac, a cracking mouth, back spikes. */
    public static boolean shows(Genome g, Fear f) {
        if (g == null) return false;
        return switch (f) {
            case ZAP -> has(g, SwimParts.SPARK);
            case POISON -> has(g, "primordia:detail_quills") || has(g, SwimParts.INK);
            case MOUTHS -> SwimHunting.cracksShells(g);
            case SPIKES -> has(g, "primordia:spikes_back");
        };
    }

    /** Whether a swimmer of this kind breaks off from this body: it shows one of the kind's fears. */
    public static boolean breaksOff(Kind k, Genome g) {
        for (Fear f : k.fears) if (shows(g, f)) return true;
        return false;
    }

    public static boolean has(Genome g, String part) {
        for (PartPlacement p : g.parts()) if (p.partId().equals(part)) return true;
        return false;
    }

    // ---- the Ringfin (orbiter) -----------------------------------------------------------------------------------

    /** The first lap's radius, how much each lap closes, the tightest lap, and the laps before it darts through. */
    public static final double ORBIT_RADIUS = 2.0, ORBIT_CLOSE = 0.4, ORBIT_MIN = 0.8;
    public static final int ORBIT_LAPS = 3;
    /** Radians it goes round each tick (a lap in about 2.6 seconds), and the ticks it swims off after a dart. */
    public static final double ORBIT_TURN = 0.12;
    public static final int ORBIT_RETREAT_TICKS = 40;

    /** The radius of a lap after this many full laps. */
    public static double orbitRadius(int laps) {
        return Math.max(ORBIT_MIN, ORBIT_RADIUS - Math.max(0, laps) * ORBIT_CLOSE);
    }

    /** Whether it has closed in enough to dart through. */
    public static boolean dartsThrough(int laps) {
        return laps >= ORBIT_LAPS;
    }

    // ---- the Leechling (parasite) --------------------------------------------------------------------------------

    /** Ticks between drains (2 seconds) and the growth each drain takes. */
    public static final int LEECH_TICKS = 40, LEECH_DRAIN = 1;
    /** Ticks a shaken-off Leechling is stunned (3 seconds), and the growth eating one gives back. */
    public static final int LEECH_STUN_TICKS = 60, LEECH_GROWTH_BACK = 3;
    /** A Spawnling holding still this long (30 seconds) is left alone: an idle or away player is never drained. */
    public static final int STILL_TICKS = 600;
    /** Speeds in blocks a tick: a sprint-swim this fast is a dash, and brushing a block or weeds this fast scrapes it off. */
    public static final double DASH_SPEED = 0.2, BRUSH_SPEED = 0.1;

    /** Growth after one drain: never below the start of the current step (and never health). */
    public static int leechDrain(int growth) {
        int floor = TidePoolRules.growthFor(TidePoolRules.step(growth));
        return Math.max(floor, growth - LEECH_DRAIN);
    }

    /**
     * Whether a Leechling may latch on: never onto a Spawnling in the Swim Editor, one that has stood still
     * {@link #STILL_TICKS}, one that already carries one (at most one on you), or one with back spikes.
     */
    public static boolean canLatch(boolean editing, int stillTicks, boolean carrying, Genome body) {
        return !editing && stillTicks < STILL_TICKS && !carrying && !breaksOff(Kind.LEECHLING, body);
    }

    /** Whether the Spawnling shakes its Leechling off this tick: a dash, brushing a block or weeds at speed, or a zap. */
    public static boolean shakesOff(double speed, boolean sprinting, boolean brushing, boolean zapped) {
        return zapped || sprinting && speed >= DASH_SPEED || brushing && speed >= BRUSH_SPEED;
    }

    // ---- the Spitfry (shooter) -----------------------------------------------------------------------------------

    /** The band it keeps, in blocks, and how close you may come before it flees. */
    public static final double SHOOT_MIN = 5, SHOOT_MAX = 7, SHOOT_FLEE = 3.5;
    /** Ticks between spines (3 seconds), a spine's speed in blocks a tick (slow: it can be dodged), its life and hit. */
    public static final int SHOOT_TICKS = 60, SPINE_LIFE = 80;
    public static final double SPINE_SPEED = 0.22;
    public static final float SPINE_DAMAGE = 1f;

    /** What a Spitfry does at this distance from its quarry. */
    public enum Keep { FLEE, BACK_OFF, HOLD, CLOSE_IN }

    public static Keep keep(double distance) {
        if (distance < SHOOT_FLEE) return Keep.FLEE;
        if (distance < SHOOT_MIN) return Keep.BACK_OFF;
        if (distance > SHOOT_MAX) return Keep.CLOSE_IN;
        return Keep.HOLD;
    }

    /** Whether it fires now: in range, not fleeing, and its spine has grown back. */
    public static boolean shoots(double distance, int ticksSinceShot) {
        return distance >= SHOOT_FLEE && distance <= SHOOT_MAX + 1 && ticksSinceShot >= SHOOT_TICKS;
    }

    // ---- the Bloatfin (puffer) -----------------------------------------------------------------------------------

    /** Ticks it stays swollen (4 seconds), its size when swollen, how far it pushes, and its rest before it can swell again. */
    public static final int PUFF_TICKS = 80, PUFF_REST = 100;
    public static final double PUFF_SCALE = 2.0, PUFF_PUSH = 2.0;
    /** It counts as crowded with this many other swimmers or Spawnlings within {@link #CROWD_RANGE} blocks. */
    public static final int CROWD = 3;
    public static final double CROWD_RANGE = 1.2;

    /** Whether it swells now: hurt or crowded, and rested since the last time. */
    public static boolean puffs(boolean hurt, int crowd, int ticksSinceDeflated) {
        return (hurt || crowd >= CROWD) && ticksSinceDeflated >= PUFF_REST;
    }

    // ---- the three parts -----------------------------------------------------------------------------------------

    /** Spark gland in water: a burst this many blocks round you, its damage in half-hearts, its stun and recharge in ticks. */
    public static final double SPARK_RANGE = 1.5;
    public static final float SPARK_DAMAGE = 2f;
    public static final int SPARK_STUN = 40, SPARK_RECHARGE = 160;
    /** Spark gland on land: the next bite stuns this long, and it recharges in this long. */
    public static final int SHOCK_STUN = 20, SHOCK_RECHARGE = 240;

    /** Ink sac in water: a cloud this wide, lasting this long; half a heart a second inside; recharge. */
    public static final double INK_RADIUS = 1.0;
    public static final int INK_TICKS = 100, INK_RECHARGE = 240;
    public static final float INK_DAMAGE = 1f;
    /** Ink sac on land: a puff behind you when hurt, at most this often, and chasers lose you this long. */
    public static final int PUFF_LAND_RECHARGE = 400, PUFF_LAND_LOST = 60;

    /** Sucker mouth in water: growth a second while riding, the longest ride, and the rest before the next one. */
    public static final int SUCK_GROWTH = 2, SUCK_TICKS = 100, SUCK_REST = 100;
    /** Health a ridden swimmer or fish loses with each gain (half a heart): a sucker eats its host, it doesn't graze it. */
    public static final float SUCK_HARM = 1f;
    /** Sucker mouth on land: a bite heals this share of its damage. */
    public static final float DRAIN_SHARE = 0.25f;

    /** Whether a sucker can latch onto something this tall: only something bigger than you, never a weak spot. */
    public static boolean canSuck(double hostHeight, double ownHeight, boolean weakSpot) {
        return hostHeight > ownHeight && !weakSpot;
    }

    /** Growth gained on this tick of a ride ({@link #SUCK_GROWTH} at each full second, nothing after the longest ride). */
    public static int suckGain(int tickOfRide) {
        return tickOfRide > 0 && tickOfRide <= SUCK_TICKS && tickOfRide % 20 == 0 ? SUCK_GROWTH : 0;
    }

    /** Whether a sucker's gain logs a meat in the food log: once per meat morsel's worth of growth, so a drain is meat. */
    public static boolean logsMeat(int growthBefore, int growthAfter) {
        return growthAfter / TidePoolRules.MEAT_GROWTH > growthBefore / TidePoolRules.MEAT_GROWTH;
    }

    /** Whether zap, ink or a sucker touches another player: only with the server's creature fighting on. */
    public static boolean touchesPlayers(boolean creaturePvp) {
        return creaturePvp;
    }

    /** A drain on another player (a sucker with creature fighting on): never below the start of their step. */
    public static int drainPlayer(int growth, int amount) {
        int floor = TidePoolRules.growthFor(TidePoolRules.step(growth));
        return Math.max(floor, growth - Math.max(0, amount));
    }

    // ---- Spore's full roster (part 2) -----------------------------------------------------------------------------

    /** Seepling: ticks it leaks after a bite (a meat bit every half second), and how long each bit lasts. */
    public static final int LEAK_TICKS = 80, LEAK_MORSEL_LIFE = 300;
    /** Nipper: ticks it flees after its one bite (6 seconds) before coming back. */
    public static final int NIP_FLEE_TICKS = 120;
    /** Pebbleshell: how fast a knock sends it, how long it flies, and what it hits for (half a heart). */
    public static final double PEBBLE_SPEED = 0.45;
    public static final int PEBBLE_FLY_TICKS = 20;
    public static final float PEBBLE_DAMAGE = 1f;
    /** Popbladder: plant bits it bursts into, and how far its burst shoves. */
    public static final int POP_MORSELS = 3;
    public static final double POP_PUSH = 2.0;
    /** Linkworm: segments in a chain, and how much faster it swims for each one bitten off. */
    public static final int LINK_MIN = 4, LINK_MAX = 6;
    public static final double LINK_SPEED_PER_SEGMENT = 0.15;
    /** Parts-based minds: a wild swimmer's spikes prick a biting Spawnling, and its spark gland zaps one it is on. */
    public static final float WILD_SPIKE = 1f, WILD_ZAP = 1f;
    public static final int WILD_ZAP_STUN = 20;

    /**
     * Whether a biter is pricked by a wild swimmer's back spikes. Spikes are on its back, as Spore's are: only a bite
     * that comes from above its middle is pricked, so a bite from below or from the front is clean ({@code biterY} and
     * {@code middleY} are the biter's and the swimmer's middle heights).
     */
    public static boolean spikesPrick(double biterY, double middleY) {
        return biterY > middleY;
    }

    /** Linkworm segments that fit in {@code room} places, between {@link #LINK_MIN} and the rolled count; 0 if fewer than the minimum fit. */
    public static int linkSegments(int rolled, int room) {
        int n = Math.min(rolled, room);
        return n < LINK_MIN ? 0 : n;
    }

    /** A Linkworm's speed, as a multiple of its kind's, with this many segments lost. */
    public static double linkSpeed(int lost) {
        return 1 + LINK_SPEED_PER_SEGMENT * Math.max(0, lost);
    }

    /** Whether a bite on a Linkworm piece lands: only on the last piece of the chain. */
    public static boolean linkBitable(boolean hasFollower) {
        return !hasFollower;
    }

    /** A Seepling's health after a Spawnling's bite: it always survives with at least 1. */
    public static float seepAfterBite(float health, float bite) {
        return health <= 1 ? health - bite : Math.max(1, health - bite);
    }

    // ---- keys in the water ---------------------------------------------------------------------------------------

    /** The parts with a key in the water, in key order: the spark gland on the first key, the ink sac on the second. */
    public enum Power {
        SPARK(SwimParts.SPARK, 0, SPARK_RECHARGE),
        INK(SwimParts.INK, 1, INK_RECHARGE);

        public final String part;
        public final int key, recharge;

        Power(String part, int key, int recharge) {
            this.part = part;
            this.key = key;
            this.recharge = recharge;
        }

        /** The power on a key, if any. */
        public static Power onKey(int key) {
            for (Power p : values()) if (p.key == key) return p;
            return null;
        }
    }

    /** The most parts with a key in the water. */
    public static final int MAX_KEYS = 2;

    /** The water keys this body has, at most {@link #MAX_KEYS}. */
    public static List<Power> powers(Genome g) {
        List<Power> out = new ArrayList<>();
        if (g == null) return out;
        for (Power p : Power.values()) if (has(g, p.part) && out.size() < MAX_KEYS) out.add(p);
        return out;
    }

    /** Ticks left before a power used at {@code usedAt} is ready again. */
    public static int rechargeLeft(Power p, long usedAt, long now) {
        return (int) Math.max(0, usedAt + p.recharge - now);
    }
}
