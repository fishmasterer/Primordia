package dev.primordia.core.companion;

/**
 * Numbers for companion abilities, co-op and befriending, kept free of Minecraft so they are tested and tuned
 * in one place.
 */
public final class CompanionRules {
    /** Out of a fight, a companion this far behind its owner (blocks) runs until it has caught up. */
    public static final double CATCH_UP_FROM = 6;
    /** How fast it runs then, blocks a second: a little over a player's sprint. */
    private static final double CATCH_UP_SPEED = 6.4;

    /**
     * Times its own walking speed a companion runs to catch up, never less than 1. A walking mob covers about 44 times
     * the square of its speed attribute in blocks a second.
     */
    public static double catchUp(double speedAttribute) {
        return Math.max(1, Math.sqrt(CATCH_UP_SPEED / 44) / Math.max(0.05, speedAttribute));
    }

    /** It keeps out of the owner's way while they work: within this many blocks in front of them, and for how long after (ticks). */
    public static final double WAY_REACH = 4.5;
    public static final int WAY_TICKS = 60;

    /** Whether ({@code dx}, {@code dz}) from the owner is in front of one looking along {@code yawDeg}, close enough to be in the way. */
    public static boolean inTheWay(double yawDeg, double dx, double dz) {
        double d = Math.hypot(dx, dz), yaw = Math.toRadians(yawDeg);
        return d < WAY_REACH && (d < 0.8 || (-Math.sin(yaw) * dx + Math.cos(yaw) * dz) / d > 0.5);
    }

    /** An owner who only stands there has the view cleared too: after this long, and after the second from one they look straight at, who may be about to be stroked (ticks). */
    public static final int ROOM_AFTER = 30, ROOM_AFTER_LOOKED_AT = 80;

    /** How long one at ({@code dx}, {@code dz}) from an owner who stands still waits before it steps aside. */
    public static int givesRoomAfter(double yawDeg, double dx, double dz) {
        double d = Math.hypot(dx, dz), yaw = Math.toRadians(yawDeg);
        return d > 0.8 && (-Math.sin(yaw) * dx + Math.cos(yaw) * dz) / d > 0.97 ? ROOM_AFTER_LOOKED_AT : ROOM_AFTER;
    }

    /**
     * Whether a walk along {@code way} (x, z, x, z and so on, relative to the owner, from where it stands) goes through
     * their view or ends there. One that is in it may walk out.
     */
    public static boolean crossesView(double yawDeg, double... way) {
        boolean in = inTheWay(yawDeg, way[0], way[1]), out = !in;
        for (int k = 2; k + 1 < way.length; k += 2) {
            double x = way[k - 2], z = way[k - 1], tx = way[k], tz = way[k + 1];
            int n = Math.max(1, (int) Math.ceil(Math.hypot(tx - x, tz - z) * 2));
            for (int i = 1; i <= n; i++) {
                in = inTheWay(yawDeg, x + (tx - x) * i / n, z + (tz - z) * i / n);
                if (in && out) return true;
                out |= !in;
            }
        }
        return in;
    }

    /**
     * A place beside or behind an owner looking along {@code yawDeg}, out of their way, relative to them. A pack spreads
     * over the {@code spot}s, on the side each is already on.
     */
    public static double[] aside(double yawDeg, boolean left, int spot) {
        double a = Math.toRadians(yawDeg + (left ? -1 : 1) * (110 + 25 * Math.floorMod(spot, 3))), r = 2.6 + 0.5 * Math.floorMod(spot, 2);
        return new double[] {-Math.sin(a) * r, Math.cos(a) * r};
    }

    /**
     * A companion that travels with its owner has lost them once it is this far off in the same world (blocks): they
     * went faster than it could follow (a flight, a mount, a ship) and it found no ground beside them to catch up on.
     */
    public static final double LOST_FROM = 64;
    /** How long it stays lost before it goes home to the Nest, ticks. */
    public static final int LOST_TICKS = 5 * 20;

    /**
     * Whether a companion {@code distance} blocks from its owner, lost for {@code lostTicks} so far, gives up and goes
     * home. At once if its chunk no longer ticks ({@code ticking} false): the owner is so far ahead that it is about
     * to be unloaded and left there.
     */
    public static boolean goesHome(double distance, int lostTicks, boolean ticking) {
        return distance > LOST_FROM && (!ticking || lostTicks >= LOST_TICKS);
    }

    /** Further than this from an owner who glides or crosses water, blocks, a companion has fallen behind. */
    public static final double BEHIND = 20;
    /** Seconds an owner has their feet down, or swims or sails, after a trip before the ones left behind join them: a touch of the ground isn't a landing. */
    public static final int SETTLED = 2;
    /** Seconds after which one takes any spot it fits in, and after which it gives up and goes home to the Nest. */
    public static final int ANY_SPOT = 10, GIVES_UP = 60;
    /** An owner who swims off along the top of the water this far from where a companion can stay is crossing, blocks: it comes along and doesn't turn back. */
    public static final double CROSSING_FROM = 24;

    private CompanionRules() {}

    // ---- abilities --------------------------------------------------------------------------------------

    /** primordia:bite: extra damage on a hit into an opening or from behind (see {@link MoveRules#biteMultiplier}). */
    public static final double BITE_MULTIPLIER = 1.5;
    /** primordia:sprint: speed multiplier while chasing a target. */
    public static final double SPRINT_MULTIPLIER = 1.35;
    /** primordia:swim: speed multiplier in water (it can also breathe there). */
    public static final double SWIM_MULTIPLIER = 1.6;
    /** primordia:glide: the fastest it falls, in blocks per tick (no fall damage). */
    public static final double GLIDE_MAX_FALL = 0.12;
    /** primordia:glide: horizontal speed a glider builds toward along its look direction, and the push per tick. */
    public static final double GLIDE_SPEED = 0.45, GLIDE_PUSH = 0.03;
    /** primordia:intimidate: radius and how often hostile mobs nearby are weakened. */
    public static final double INTIMIDATE_RADIUS = 6;
    public static final int INTIMIDATE_INTERVAL_TICKS = 40;

    // ---- one hook per part (0.12.0): each visible part tells you one thing it does ---------------------

    /** primordia:thorns: damage back to whoever lands a melee hit. */
    public static final float THORNS_DAMAGE = 2;
    /** primordia:tail_swipe: damage, knockback and cooldown when hit from behind. */
    public static final float TAIL_SWIPE_DAMAGE = 3;
    public static final double TAIL_SWIPE_KNOCKBACK = 1.2;
    public static final int TAIL_SWIPE_COOLDOWN_TICKS = 60;
    /** primordia:pounce: range (blocks), crouch before the leap (a readable tell) and cooldown. */
    public static final double POUNCE_MIN = 4, POUNCE_MAX = 9;
    public static final int POUNCE_CROUCH_TICKS = 10, POUNCE_COOLDOWN_TICKS = 100;
    /** Upward speed of a pounce, in blocks per tick. */
    public static final double POUNCE_UP = 0.45;
    /** primordia:night_eyes: how much further it notices you at night. */
    public static final double NIGHT_EYES_RANGE = 1.5;

    /**
     * True if a point {@code (dx, dz)} away from a body facing {@code yawDeg} (Minecraft yaw: 0 = +z, 90 = -x)
     * is behind it: more than about 110 degrees off its facing.
     */
    public static boolean isBehind(double yawDeg, double dx, double dz) {
        double len = Math.hypot(dx, dz);
        if (len < 1e-6) return false;
        double fx = -Math.sin(Math.toRadians(yawDeg)), fz = Math.cos(Math.toRadians(yawDeg));
        return (fx * dx + fz * dz) / len < -0.35;
    }

    /**
     * Horizontal speed (blocks per tick) for a pounce to land about {@code distance} blocks away. Mobs lose 9% of
     * horizontal speed a tick in the air and fall 0.08 a tick², so this solves for the flight of a
     * {@link #POUNCE_UP} jump.
     */
    public static double pounceSpeed(double distance) {
        int ticks = flightTicks();
        double sum = 0, k = 1;
        for (int i = 0; i < ticks; i++) { sum += k; k *= 0.91; }
        return Math.min(1.6, distance / sum);
    }

    /** Ticks a pounce stays airborne before landing back at its take-off height. */
    public static int flightTicks() {
        double y = 0, vy = POUNCE_UP;
        int t = 0;
        do { y += vy; vy = (vy - 0.08) * 0.98; t++; } while (y > 0 && t < 200);
        return t;
    }

    // ---- jumping ---------------------------------------------------------------------------------------

    /** A player's jump strength, which clears one block. */
    public static final double PLAYER_JUMP = 0.42;
    /**
     * The strongest jump a creature takes, whatever its parts add up to: just over two blocks. A mob jumps at full
     * strength for every one-block step, so without a limit good legs threw it many blocks up, and it was hurt landing.
     */
    public static final double MAX_CREATURE_JUMP = 0.6;
    /** The game's own gravity, in blocks per tick². */
    public static final double GRAVITY = 0.08;

    /** The jump strength a creature uses, from its parts'. */
    public static double creatureJump(double strength) { return Math.min(strength, MAX_CREATURE_JUMP); }

    /** How high a jump of this strength goes, in blocks, rising as the game does: 0.42 clears a block. */
    public static double jumpHeight(double strength, double gravity) {
        if (gravity <= 0) return 0; // it floats, so it never lands
        double y = 0;
        for (double v = strength; v > 0; v = (v - gravity) * 0.98) y += v;
        return y;
    }

    /** Blocks taken off a creature's fall before it can hurt: what its own jump climbs beyond a player's, so landing its own jump never does. */
    public static double fallForgiven(double strength, double gravity) {
        return Math.max(0, jumpHeight(strength, gravity) - jumpHeight(PLAYER_JUMP, GRAVITY));
    }

    /** How far anyone falls unhurt in the game before parts and potions. */
    public static final double SAFE_FALL = 3;

    /**
     * Blocks taken off a player's fall: as {@link #fallForgiven}, less what their safe fall already grew by (gliding, a jump potion), so
     * nothing counts twice.
     *
     * @param safeFall how far they fall unhurt as it is
     */
    public static double playerFallForgiven(double strength, double gravity, double safeFall) {
        return Math.max(0, fallForgiven(strength, gravity) - Math.max(0, safeFall - SAFE_FALL));
    }

    /** What each level of a jump potion adds to the step that auto-jump takes, in blocks, as the game has it. */
    private static final double POTION_STEP = 0.75;

    /**
     * The strength of a jump that the game makes by itself at a step ahead: as high as a player's, whatever the legs could do. At full
     * strength good legs threw the body over the step and down whatever lay behind it.
     *
     * @param strength the body's full jump, which this is never above
     * @param potion   levels of a jump potion: with one, auto-jump takes higher steps
     */
    public static double autoJump(double strength, int potion, double gravity) {
        double height = jumpHeight(PLAYER_JUMP, GRAVITY) + POTION_STEP * potion;
        if (jumpHeight(strength, gravity) <= height) return strength;
        double low = 0, high = strength;
        for (int i = 0; i < 30; i++) {
            double mid = (low + high) / 2;
            if (jumpHeight(mid, gravity) < height) low = mid; else high = mid;
        }
        return high;
    }

    /** The highest step that auto-jump leaves alone: the game's half block, or what the legs step up without a jump. */
    public static float walkedStep(float stepHeight) { return Math.max(0.5f, stepHeight); }

    // ---- your own body ---------------------------------------------------------------------------------

    /** How many hands a body has: one for each arm. A body with fewer than two has no off hand. */
    public static int hands(dev.primordia.core.genome.Genome g, dev.primordia.core.part.PartLookup parts) {
        int n = 0;
        for (var p : g.parts()) if (parts.get(p.partId()).filter(d -> d.slot().is(dev.primordia.core.part.PartSlot.ARM)).isPresent()) n += p.instances();
        return n;
    }

    /**
     * Mining speed multiplier for a creature body. Grasping parts (arms) use tools at full strength; without
     * them, held tools work at 70%. Strong jaws or claws dig better bare-handed.
     */
    public static double mineSpeed(boolean hasGraspers, boolean holdingTool, double attack) {
        return mineSpeed(hasGraspers, holdingTool, attack, false, false);
    }

    /** Bare-handed claws dig soft blocks (dirt, sand, gravel) about as fast as a stone shovel. */
    public static final double CLAW_DIG_SOFT = 4.0, CLAW_DIG_OTHER = 1.5;

    /**
     * @param dig       the body has the dig ability (claws)
     * @param softBlock the block is one a shovel is for
     */
    public static double mineSpeed(boolean hasGraspers, boolean holdingTool, double attack, boolean dig, boolean softBlock) {
        if (holdingTool) return hasGraspers ? 1.0 : 0.7;
        double jaws = 1.0 + Math.min(1.0, Math.max(0, attack - 2) * 0.15);
        if (dig) return Math.max(jaws, softBlock ? CLAW_DIG_SOFT : CLAW_DIG_OTHER);
        return jaws;
    }

    // ---- body ---------------------------------------------------------------------------------------------

    /** Legs this long (in blocks, after the body is scaled to its height) step up a full block, like a horse. */
    public static final double LONG_LEG = 0.85;

    /** Step height for a body: vanilla's 0.6, or a full block for long legs. Legless bodies keep 0.6. */
    public static double stepHeight(double worldLegReach) {
        return worldLegReach >= LONG_LEG ? 1.0 : 0.6;
    }

    // ---- co-op ------------------------------------------------------------------------------------------

    /** A companion that would die is knocked down for this long; feeding it in time revives it. */
    public static final int DOWNED_TICKS = 60 * 20;
    /** Share of max health a revived companion comes back with. */
    public static final double REVIVE_HEALTH = 0.5;
    /**
     * Forgiving downs (0.25): while a living, standing ally player is this close, a downed ally's revive clock stops,
     * so whoever is with them has time to find food or finish the fight.
     */
    public static final double DOWNED_HOLD_RANGE = 6;
    /** When the clock runs out with no threat this close, the downed ally gets up on its own instead of dying. */
    public static final double DOWNED_SAFE_RANGE = 16;
    /** Share of max health an ally that got up on its own comes back with. */
    public static final double SELF_RECOVER_HEALTH = 0.25;

    /** A downed player this close to a Nest they may use gets up after this long, whatever is hunting them. */
    public static final int DOWNED_NEST_RANGE = 16, DOWNED_NEST_TICKS = 10 * 20;

    /** Befriended creatures that can follow you at once. */
    public static final int MAX_PACK = 3;

    // ---- befriending ------------------------------------------------------------------------------------

    /** Ticks a wild creature takes over a meal before it will take another: spamming food does nothing. */
    public static final int BEFRIEND_FEED_COOLDOWN = 100;

    /**
     * Chance that feeding a wild creature befriends it. Food it loves (the diet matches exactly) works better,
     * and every failed try makes the next one more likely, so it never takes forever.
     */
    public static double befriendChance(boolean dietMatchesExactly, int failedTries) {
        return befriendChance(false, dietMatchesExactly, 6, failedTries);
    }

    /**
     * Chance that feeding a wild creature befriends it, so it takes some thought: its species' favourite food (shown
     * in its wish bubble) works far better, a specialist (herbivore or carnivore) is easier than an omnivore, and a
     * filling meal counts for more than a snack ({@code nutrition} is the food's hunger points: 6 is a steak or bread,
     * 1 a cookie). Every failed meal makes the next one a little more likely, and meals come at most one per
     * {@link #BEFRIEND_FEED_COOLDOWN}, so it still works in the end but not by spamming.
     */
    public static double befriendChance(boolean favourite, boolean specialist, int nutrition, int failedTries) {
        double base = favourite ? 0.45 : specialist ? 0.15 : 0.1;
        double value = Math.max(0.5, Math.min(1.5, nutrition / 6.0));
        return Math.min(1.0, base * value + 0.08 * Math.max(0, failedTries));
    }
}
