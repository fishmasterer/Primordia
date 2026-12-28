package dev.primordia.core.companion;

/**
 * How a winged body flies: it trades height for speed and speed for height, banks round its turns, and has {@link #FLAPS}
 * wingbeats between two landings, as in Spore. Only a wingbeat (or heat, or a push) adds anything: everything else spends what
 * height and speed there is, so a glide always comes down. Pure rules, in blocks and ticks; the player's own game runs them
 * ({@code neoforge.client.WingsClient}).
 */
public final class WingRules {
    private WingRules() {}

    /** Wingbeats between two landings, whatever the wings. */
    public static final int FLAPS = 3;
    /** Ticks on the ground that bring one back, so that a touch of the ground isn't a new set. */
    public static final int REST_TICKS = 5;
    /** Ticks between two wingbeats, and how long one carries the body before the glide takes over again. */
    public static final int FLAP_GAP = 7, LOFT_TICKS = 8;
    /** Falling this far below where the feet left the ground opens the wings by itself: a hop or a stair doesn't. */
    public static final double OPENS_BELOW = 1.5;
    /** Ticks off the ground before a press of Jump is a wingbeat: the press that jumped isn't. */
    public static final int AIR_TICKS = 3;

    /** The pull on spread wings, blocks a tick²: a bit over half of Minecraft's, which makes the swoops long and soft. */
    static final double PULL = 0.05;
    /** Steepest path up and down, and how far the path tips in a tick, radians. */
    static final double STEEPEST_UP = Math.toRadians(50), STEEPEST_DOWN = Math.toRadians(68), TIP = Math.toRadians(9);
    /** The path without any speed, and how much over cruising speed (as a share of it) the steepest climb takes. */
    static final double STALL = Math.toRadians(-50), CLIMB_AT = 0.45;
    /** Most degrees turned in a tick, the share of the way to the view turned in one, and the share of speed a full turn costs. */
    static final double TURN = 6.5, TURN_SHARE = 0.22, TURN_COST = 0.012;
    /** Braking: the share of speed kept each tick, down to this speed. */
    static final double BRAKE = 0.93, BRAKED = 0.2;
    /** The share of speed kept each tick against a ceiling. */
    static final double SCRAPED = 0.8;
    /** Never faster than this, blocks a tick. */
    public static final double FASTEST = 1.4;

    /** What wings of a level (1 to 4, the part's tier) do. {@code sinkCut}: how much of the sinking hollow bones save, 0 to 1. */
    public record Wings(int level, double sinkCut) {
        public Wings {
            level = Math.max(1, Math.min(4, level));
        }

        /** The speed of a level glide, blocks a tick. */
        public double cruise() { return 0.46 + 0.04 * level; }

        /** Blocks forward for each block down in a level glide. */
        public double ratio() { return (3.5 + level) / (1 - sinkCut); }

        /** How fast a wingbeat sends the body up, blocks a tick. */
        public double beat() { return 0.40 + 0.03 * level; }

        /** What it adds forward. */
        double shove() { return 0.09 + 0.015 * level; }

        /** The path of a level glide, radians (down is negative). */
        double path() { return -Math.atan(1 / ratio()); }
    }

    /**
     * A body on its wings.
     *
     * @param yaw  the way it goes, Minecraft degrees
     * @param fore speed along that, blocks a tick
     * @param up   speed upwards
     * @param loft ticks a wingbeat (or a push from below) still carries it
     */
    public record Flight(double yaw, double fore, double up, int loft) {
        /** Spreading the wings with this speed: whatever of it doesn't go the way the body faces is lost. */
        public static Flight open(double yaw, double dx, double dy, double dz) {
            double r = Math.toRadians(yaw), flat = Math.hypot(dx, dz);
            if (flat > 0.15) return new Flight(Math.toDegrees(Math.atan2(-dx, dz)), flat, dy, 0);
            return new Flight(yaw, Math.max(0, -Math.sin(r) * dx + Math.cos(r) * dz), dy, 0);
        }

        public double speed() { return Math.hypot(fore, up); }

        public double dx() { return -Math.sin(Math.toRadians(yaw)) * fore; }

        public double dz() { return Math.cos(Math.toRadians(yaw)) * fore; }

        /** Pushed by something else: a blow, a wind, heat from below. */
        public Flight pushed(double dx, double dy, double dz) {
            double x = dx() + dx, z = dz() + dz, flat = Math.hypot(x, z);
            return new Flight(flat > 0.05 ? Math.toDegrees(Math.atan2(-x, z)) : yaw, flat, up + dy, dy > 0.02 ? Math.max(loft, 4) : loft);
        }

        /**
         * Held back by a wall, a ceiling or the ground: no faster than it really went. A ceiling also scrapes speed off, or one who looks
         * up would skim along under it for seconds.
         */
        public Flight stopped(double fore, boolean ceiling) {
            double kept = Math.min(this.fore, fore);
            return new Flight(yaw, ceiling ? kept * SCRAPED : kept, ceiling ? Math.min(0, up) : up, ceiling ? 0 : loft);
        }

        /** A wingbeat: up at once, whatever it was doing, and a little forward. */
        public Flight flap(Wings w) {
            return new Flight(yaw, Math.max(fore, Math.min(fore + w.shove(), w.cruise() * 1.35)), Math.max(w.beat(), up + w.beat() * 0.5), LOFT_TICKS);
        }
    }

    /**
     * One tick of flight.
     *
     * @param yaw   where the player looks, Minecraft degrees
     * @param pitch and how far up, degrees (Minecraft's is the other way round)
     * @param brake spreads the wings against the air, to come down on a spot
     */
    public static Flight step(Flight f, double yaw, double pitch, boolean brake, Wings w) {
        double off = wrap(yaw - f.yaw), turn = clamp(off * TURN_SHARE, -TURN, TURN);
        double speed = f.speed(), cruise = w.cruise(), level = w.path();
        double fore, up;
        if (f.loft > 0) {
            fore = f.fore * 0.99;
            up = f.up - PULL;
        } else {
            double path = speed < 1e-4 ? STALL : Math.atan2(f.up, f.fore);
            // Going down gives speed and going up takes it; the drag is what a level glide at cruising speed makes up for.
            double drag = -PULL * Math.sin(level) * Math.pow(speed / cruise, speed > cruise ? 1.2 : 2);
            speed = Math.max(0, speed - PULL * Math.sin(path) - drag);
            double most = speed >= cruise ? level + (STEEPEST_UP - level) * Math.min(1, (speed / cruise - 1) / CLIMB_AT)
                    : STALL + (level - STALL) * speed / cruise;
            double wish = clamp(Math.toRadians(pitch) + level, -STEEPEST_DOWN, most);
            path += clamp((wish - path) * 0.3, -TIP, TIP);
            fore = speed * Math.cos(path);
            up = speed * Math.sin(path);
        }
        fore *= 1 - TURN_COST * Math.abs(turn) / TURN;
        if (brake) {
            if (fore > BRAKED) fore *= BRAKE;
            if (up < -0.2) up = Math.min(-0.2, up * 0.85);
        }
        double all = Math.hypot(fore, up);
        if (all > FASTEST) {
            fore *= FASTEST / all;
            up *= FASTEST / all;
        }
        return new Flight(f.yaw + turn, Math.max(0, fore), up, Math.max(0, f.loft - 1));
    }

    /**
     * Whether a press of Jump is the second of two that switch creative flying on or off, and so no wingbeat. On spread wings it never is:
     * wingbeats come in quick succession, and creative flying hovers, so a glider would hang in the air where it is.
     *
     * @param mayFly   the player may fly as in creative
     * @param gliding  the wings are out
     * @param sinceOne ticks left in which a second press counts, 0 for none
     */
    public static boolean switchesFlying(boolean mayFly, boolean gliding, int sinceOne) { return mayFly && !gliding && sinceOne > 0; }

    /** How fast it feels, 0 at cruising speed to 1 at the fastest: the wind and the view go by it. */
    public static double rush(double speed) {
        return clamp((speed - 0.5) / (FASTEST - 0.5), 0, 1);
    }

    /** Where a companion with wings flies: beside and a little behind, on its own side; blocks from its owner as {x, y, z}. */
    public static double[] beside(double yaw, int place) {
        double side = (place % 2 == 0 ? 1 : -1) * (2.6 + 1.4 * (place / 2)), back = 1.8 + 1.2 * (place / 2), r = Math.toRadians(yaw);
        return new double[]{-Math.cos(r) * side + Math.sin(r) * back, -0.3, -Math.sin(r) * side - Math.cos(r) * back};
    }

    private static double wrap(double deg) {
        double d = deg % 360;
        return d >= 180 ? d - 360 : d < -180 ? d + 360 : d;
    }

    private static double clamp(double v, double lo, double hi) { return Math.max(lo, Math.min(hi, v)); }
}
