package dev.primordia.core.voyage.ship;

/**
 * How a ship flies: engines push it along its nose against its mass, manoeuvring jets do the rest, and its top speed is always
 * {@link ShipStats#speed}. Run by the pilot's own game, tick by tick; the server holds it to {@link #refill}. Pure, in blocks a tick.
 */
public final class FlightRules {
    private FlightRules() {}

    /** How long the lightest and the heaviest ship take to come to top speed, in seconds. */
    public static final double QUICK = 1.2, SLOW = 4;
    /** The mass for each thrust (over what a hull has with no engine) at which a ship is as quick as any, and as slow. */
    private static final double LIGHT = 2.5, HEAVY = 9, BARE = 30;
    /** What the throttle goes back to at most, and how much a held key moves it in a tick. */
    public static final double REVERSE = -0.3, NOTCH = 0.035;
    /** Sliding sideways, and rising and sinking, as shares of top speed. */
    public static final double SLIDE = 0.35, LIFT = 0.5;
    /** Between these shares of top speed a ship turns best; flat out it turns at {@link #FLAT_OUT} of that, and standing at {@link #STANDING}. */
    public static final double BEST_FROM = 0.4, BEST_TO = 0.7, FLAT_OUT = 0.6, STANDING = 0.85;

    /** A boost pushes this much harder, to this much over top speed. */
    public static final double BOOST_PUSH = 1.6, BOOST_TOP = 1.35;
    /** How long a boost lasts, in ticks, how long with an afterburner, and the wait after it. */
    public static final int BOOST = 60, BOOST_LONG = 90, BOOST_WAIT = 160;
    /** What a boost costs, in hundredths of a unit of energy. */
    public static final int BOOST_COST = 10;

    /** Under this many blocks over the ground a ship is coming down: its gear is out and it levels itself. */
    public static final double LOW = 8;
    /** How fast its jets let it touch down, how much faster for each block still to go, and what is a rough landing. */
    public static final double TOUCH = 0.1, TOUCH_A_BLOCK = 0.035, ROUGH = 0.35;

    /**
     * What a ship can do.
     *
     * @param top   top speed
     * @param push  the share of what is missing to its speed along the nose that its engines make up in a tick
     * @param hold  the same for its jets: sliding, rising, stopping, and coming round after its nose
     * @param swing how many ticks it takes to come to its full turning rate
     */
    public record Craft(double top, double push, double hold, double swing) {}

    /**
     * @param top top speed as it is now, with the power it has
     * @param air whether there is air round it, which helps it hold its way; in the Deep a ship drifts
     */
    public static Craft craft(ShipStats s, double top, boolean air) {
        // It is drawn to its speed by a share a tick, and three times that share's time brings it there but for a twentieth.
        double push = 3 / (seconds(s) * 20), agile = share(s.turn(), ShipStats.MIN_TURN, ShipStats.MAX_TURN);
        return new Craft(top, push, air ? 0.07 + 0.07 * agile : 0.035 + 0.055 * agile, swing(s.turn()));
    }

    /** The seconds a ship takes to come to top speed. */
    public static double seconds(ShipStats s) {
        return QUICK + (SLOW - QUICK) * share(s.mass() / (BARE + Math.max(0, s.thrust())), LIGHT, HEAVY);
    }

    /** The ticks a ship takes to come to its full turning rate: 14 for the 80 degrees a second most have, longer for a hauler. */
    public static double swing(int turn) {
        return Math.max(8, Math.min(24, SteerRules.SWING * 80 / Math.max(1, turn)));
    }

    /**
     * What the pilot asks for.
     *
     * @param throttle {@link #REVERSE} to 1, of top speed along the nose
     * @param side     -1 to 1, to the ship's right
     * @param lift     -1 to 1, up
     * @param yaw      the ship's heading, in the game's degrees (0 is south)
     * @param pitch    how far down it points, in degrees
     */
    public record Stick(double throttle, double side, double lift, double yaw, double pitch) {}

    /** One tick of flight: the velocity after this one. */
    public static double[] fly(double[] now, Stick k, Craft c, boolean boost) {
        double yaw = Math.toRadians(k.yaw()), pitch = k.throttle() < 0 ? 0 : Math.toRadians(k.pitch()), flat = Math.cos(pitch);
        double[] nose = {-Math.sin(yaw) * flat, -Math.sin(pitch), Math.cos(yaw) * flat}, right = {-Math.cos(yaw), 0, -Math.sin(yaw)};
        double top = boost ? c.top() * BOOST_TOP : c.top(), along = boost ? 1 : k.throttle();
        double[] want = new double[3];
        double far = 0;
        for (int i = 0; i < 3; i++) {
            want[i] = top * (nose[i] * along + right[i] * k.side() * SLIDE + (i == 1 ? k.lift() * LIFT : 0));
            far += want[i] * want[i];
        }
        // Keys held together never add up to more than top speed.
        double most = Math.min(1, top / Math.max(1e-9, Math.sqrt(far))), ahead = 0;
        double[] off = new double[3], next = new double[3];
        for (int i = 0; i < 3; i++) {
            off[i] = want[i] * most - now[i];
            ahead += off[i] * nose[i];
        }
        // The engines only push on; the jets hold it back.
        double push = ahead > 0 && along > 0 ? c.push() * (boost ? BOOST_PUSH : 1) : c.hold();
        for (int i = 0; i < 3; i++) next[i] = now[i] + nose[i] * ahead * push + (off[i] - nose[i] * ahead) * c.hold();
        return next;
    }

    /** Where the throttle is a tick later, with a key held one way (-1 to 1). It stops at nothing on its way back. */
    public static double throttle(double at, double key) {
        double to = Math.max(REVERSE, Math.min(1, at + key * NOTCH));
        return at > 0 && to < 0 || at < 0 && to > 0 ? 0 : to;
    }

    /** How well a ship turns at a share of its top speed: best at a middling one, so that slowing for a turn pays. */
    public static double turning(double pace) {
        double p = Math.max(0, Math.min(1, Math.abs(pace)));
        if (p < BEST_FROM) return STANDING + (1 - STANDING) * p / BEST_FROM;
        return p <= BEST_TO ? 1 : 1 - (1 - FLAT_OUT) * (p - BEST_TO) / (1 - BEST_TO);
    }

    /** The fastest a ship sinks by itself this high over the ground. Only its engines take it down faster. */
    public static double sink(double over) {
        return TOUCH + TOUCH_A_BLOCK * Math.max(0, over);
    }

    /** What a landing at this speed costs, as a share of the whole hull: nothing for a soft one, and never more than a twentieth. */
    public static double rough(double down) {
        return down <= ROUGH ? 0 : Math.min(0.05, 0.01 + (down - ROUGH) * 0.1);
    }

    /** How much faster than it can fly a ship may go by its pilot's messages, and for how many ticks it saves that up. */
    static final double SPARE = 1.2;
    static final int BANK = 40;

    /** How far a ship's pilot may still take it, in blocks, a tick later. */
    public static double refill(double left, double top) {
        return Math.min(Math.max(0, left) + top * SPARE, top * SPARE * BANK);
    }

    private static double share(double v, double from, double to) {
        return Math.max(0, Math.min(1, (v - from) / (to - from)));
    }
}
